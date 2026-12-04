"""End-to-end deterministic diagnostic pipeline with strict k-threshold gating."""

from __future__ import annotations

import logging
from datetime import UTC, datetime

from rci.classification.rules import classify_features
from rci.config.loader import load_rules, load_thresholds
from rci.evidence.stats import compute_evidence_strength
from rci.features.engineering import extract_cell_features
from rci.preprocessing.aggregation import allowed_rollup_precisions, rollup_cells_for_privacy
from rci.preprocessing.cleaning import deduplicate_events, filter_cellular_events
from rci.preprocessing.validation import validate_events

LOGGER = logging.getLogger(__name__)


def make_deterministic_diagnostic_id(
    method: str,
    cell_id: str,
    network_type: str,
    window_start: str,
    model_version: str,
) -> str:
    """Create a stable, content-derived diagnostic_id without enumeration indices."""
    compact_start = window_start.replace("-", "").replace(":", "")
    return f"diag_{method}_{cell_id}_{network_type}_{compact_start}_{model_version}"


def run_diagnostic_pipeline(
    raw_events: list[dict],
    generated_at: datetime | None = None,
) -> list[dict]:
    """Validate, clean, privacy-aggregate, extract features, and classify eligible cells."""
    thresholds = load_thresholds()
    rules_cfg = load_rules()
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
    suppressed_count = 0

    for group in groups:
        if not group.privacy_threshold_met:
            suppressed_count += 1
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
        decision = classify_features(
            features,
            rules_config=rules_cfg,
            evidence_strength=strength,
            min_observations=int(privacy_cfg["min_observations"]),
        )
        model_version = str(decision["model_version"])

        results.append(
            {
                "diagnostic_id": make_deterministic_diagnostic_id(
                    method="rules",
                    cell_id=group.coarse_cell_id,
                    network_type=group.network_type,
                    window_start=group.window_start,
                    model_version=model_version,
                ),
                "coarse_cell_id": group.coarse_cell_id,
                "analysis_window_start": group.window_start,
                "analysis_window_end": group.window_end,
                "classification": decision["classification"],
                "classification_method": "rules",
                "evidence_strength": strength,
                "prediction_confidence": decision["prediction_confidence"],
                "supporting_evidence": decision["supporting_evidence"],
                "alternative_explanations": decision["alternative_explanations"],
                "observation_count": group.observation_count,
                "distinct_session_count": group.distinct_session_count,
                "privacy_threshold_met": True,
                "evidence_source": "observed_aggregate",
                "model_version": model_version,
                "requires_verification": decision["requires_verification"],
                "generated_at": now_iso,
            }
        )

    if suppressed_count > 0:
        LOGGER.info("Suppressed %d below-threshold cell window(s)", suppressed_count)

    return results
