"""ML inference pipeline emitting canonical DiagnosticResult records."""

from __future__ import annotations

import hashlib
from datetime import UTC, datetime
from pathlib import Path

import joblib
import numpy as np

from rci.classification.rules import STRENGTH_CONFIDENCE_CAPS
from rci.classification.train import FEATURE_COLUMNS, features_to_array
from rci.config.loader import load_thresholds
from rci.evidence.pipeline import make_deterministic_diagnostic_id
from rci.evidence.stats import compute_evidence_strength
from rci.explainability.shap_explainer import explain_features_with_shap
from rci.features.engineering import extract_cell_features
from rci.preprocessing.aggregation import allowed_rollup_precisions, rollup_cells_for_privacy
from rci.preprocessing.cleaning import deduplicate_events, filter_cellular_events
from rci.preprocessing.validation import validate_events


def load_verified_model(model_path: Path, expected_sha256: str) -> dict:
    """Load a trusted local model bundle after verifying its SHA-256 digest."""
    if not model_path.exists():
        raise FileNotFoundError(f"Model artifact not found: {model_path}")
    actual_sha = hashlib.sha256(model_path.read_bytes()).hexdigest()
    if actual_sha.lower() != expected_sha256.strip().lower():
        raise ValueError("Model artifact SHA-256 mismatch; refusing to unpickle untrusted file")
    bundle = joblib.load(model_path)
    if list(bundle.get("feature_columns", [])) != list(FEATURE_COLUMNS):
        raise ValueError("Model artifact feature_columns do not match current FEATURE_COLUMNS")
    return dict(bundle)


def run_ml_diagnostic_pipeline(
    raw_events: list[dict],
    model: object,
    label_encoder: object,
    model_version: str = "root-cause-xgb-v1",
    generated_at: datetime | None = None,
    min_confidence: float = 0.50,
) -> list[dict]:
    """Run privacy aggregation, feature extraction, ML classification, and SHAP attribution."""
    thresholds = load_thresholds()
    privacy_cfg = thresholds["privacy"]
    evidence_cfg = thresholds["evidence"]
    features_cfg = thresholds["features"]

    valid_events, _ = validate_events(raw_events)
    deduped = deduplicate_events(valid_events)
    cellular = filter_cellular_events(deduped)

    groups = rollup_cells_for_privacy(
        cellular,
        min_sessions=int(privacy_cfg["min_distinct_sessions"]),
        min_observations=int(privacy_cfg["min_observations"]),
        precisions=allowed_rollup_precisions(privacy_cfg),
        window_minutes=int(privacy_cfg.get("window_minutes", 60)),
        max_obs_per_session=int(privacy_cfg.get("max_observations_per_session_per_window", 4)),
    )

    now_iso = (generated_at or datetime.now(UTC)).strftime("%Y-%m-%dT%H:%M:%SZ")
    results: list[dict] = []

    for group in groups:
        if not group.privacy_threshold_met:
            continue

        features = extract_cell_features(
            group.events,
            local_utc_offset_hours=float(features_cfg["local_utc_offset_hours"]),
        )
        strength = compute_evidence_strength(
            observation_count=group.observation_count,
            distinct_session_count=group.distinct_session_count,
            privacy_threshold_met=group.privacy_threshold_met,
            high_obs=int(evidence_cfg["high_confidence_observations"]),
            high_sessions=int(evidence_cfg["high_confidence_sessions"]),
        )

        X = features_to_array([features])
        proba = model.predict_proba(X)[0]  # type: ignore[attr-defined]
        pred_idx = int(np.argmax(proba))
        raw_conf = float(proba[pred_idx])
        capped_conf = round(min(raw_conf, STRENGTH_CONFIDENCE_CAPS.get(strength, 0.50)), 4)

        if raw_conf < min_confidence or strength == "low":
            pred_label = "unclassified_degradation"
        else:
            pred_label = str(label_encoder.inverse_transform([pred_idx])[0])  # type: ignore[attr-defined]

        shap_estimator = (
            model.calibrated_classifiers_[0].estimator
            if hasattr(model, "calibrated_classifiers_") and model.calibrated_classifiers_
            else model
        )
        supporting_evidence = explain_features_with_shap(
            model=shap_estimator,
            features=features,
            predicted_class_idx=pred_idx,
            top_k=3,
        )

        results.append(
            {
                "diagnostic_id": make_deterministic_diagnostic_id(
                    method="ml",
                    cell_id=group.coarse_cell_id,
                    network_type=group.network_type,
                    window_start=group.window_start,
                    model_version=model_version,
                ),
                "coarse_cell_id": group.coarse_cell_id,
                "analysis_window_start": group.window_start,
                "analysis_window_end": group.window_end,
                "classification": pred_label,
                "classification_method": "ml_model",
                "evidence_strength": strength,
                "prediction_confidence": capped_conf,
                "supporting_evidence": supporting_evidence,
                "alternative_explanations": [
                    "Model prediction requires independent field verification",
                    "Environmental or device-mix bias in crowdsourced samples",
                ],
                "observation_count": group.observation_count,
                "distinct_session_count": group.distinct_session_count,
                "privacy_threshold_met": True,
                "evidence_source": "observed_aggregate",
                "model_version": model_version,
                "requires_verification": True,
                "generated_at": now_iso,
            }
        )

    return results
