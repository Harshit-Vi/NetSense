"""ML inference pipeline emitting canonical DiagnosticResult records."""

from __future__ import annotations

from datetime import UTC, datetime

import numpy as np

from rci.classification.train import features_to_array
from rci.config.loader import load_thresholds
from rci.evidence.pipeline import _window_bounds
from rci.evidence.stats import compute_evidence_strength
from rci.explainability.shap_explainer import explain_features_with_shap
from rci.features.engineering import extract_cell_features
from rci.preprocessing.aggregation import rollup_cells_for_privacy
from rci.preprocessing.cleaning import deduplicate_events, filter_cellular_events
from rci.preprocessing.validation import validate_events


def run_ml_diagnostic_pipeline(
    raw_events: list[dict],
    model: object,
    label_encoder: object,
    model_version: str = "root-cause-xgb-v1",
    generated_at: datetime | None = None,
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
        precisions=tuple(int(p) for p in privacy_cfg["geohash_rollup_precisions"]),
    )

    now_iso = (generated_at or datetime.now(UTC)).strftime("%Y-%m-%dT%H:%M:%SZ")
    results: list[dict] = []

    for idx, group in enumerate(groups, start=1):
        features = extract_cell_features(
            group.events,
            local_utc_offset_hours=float(features_cfg["local_utc_offset_hours"]),
        )
        X = features_to_array([features])
        proba = model.predict_proba(X)[0]  # type: ignore[attr-defined]
        pred_idx = int(np.argmax(proba))
        pred_label = str(label_encoder.inverse_transform([pred_idx])[0])  # type: ignore[attr-defined]
        confidence = round(float(proba[pred_idx]), 4)

        supporting_evidence = explain_features_with_shap(
            model=model,
            features=features,
            predicted_class_idx=pred_idx,
            top_k=3,
        )
        strength = compute_evidence_strength(
            observation_count=group.observation_count,
            distinct_session_count=group.distinct_session_count,
            privacy_threshold_met=group.privacy_threshold_met,
            high_obs=int(evidence_cfg["high_confidence_observations"]),
            high_sessions=int(evidence_cfg["high_confidence_sessions"]),
        )
        win_start, win_end = _window_bounds(group.events)

        results.append(
            {
                "diagnostic_id": f"diag_ml_{group.coarse_cell_id}_{group.network_type}_{idx:03d}",
                "coarse_cell_id": group.coarse_cell_id,
                "analysis_window_start": win_start,
                "analysis_window_end": win_end,
                "classification": pred_label,
                "classification_method": "ml_model",
                "evidence_strength": strength,
                "prediction_confidence": confidence,
                "supporting_evidence": supporting_evidence,
                "alternative_explanations": [
                    "Model prediction requires independent field verification",
                    "Environmental or device-mix bias in crowdsourced samples",
                ],
                "observation_count": group.observation_count,
                "distinct_session_count": group.distinct_session_count,
                "privacy_threshold_met": group.privacy_threshold_met,
                "evidence_source": "observed_aggregate",
                "model_version": model_version,
                "requires_verification": True,
                "generated_at": now_iso,
            }
        )

    return results
