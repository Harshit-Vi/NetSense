"""End-to-end Phase 2 deterministic diagnostic pipeline."""

from __future__ import annotations

from datetime import datetime, timedelta, timezone

from rci.classification.rules import classify_features
from rci.config.loader import load_rules, load_thresholds
from rci.evidence.stats import compute_evidence_strength
from rci.features.engineering import extract_cell_features
from rci.preprocessing.aggregation import rollup_cells_for_privacy
from rci.preprocessing.cleaning import deduplicate_events, filter_cellular_events
from rci.preprocessing.validation import validate_events


def _window_bounds(events: list[dict]) -> tuple[str, str]:
    buckets = sorted(e["event_time_bucket"] for e in events)
    start = buckets[0]
    end_dt = datetime.fromisoformat(buckets[-1].replace("Z", "+00:00")) + timedelta(minutes=15)
    return start, end_dt.strftime("%Y-%m-%dT%H:%M:%SZ")


def run_diagnostic_pipeline(
    raw_events: list[dict],
    generated_at: datetime | None = None,
) -> list[dict]:
    """Validate, clean, privacy-aggregate, extract features, and classify cells."""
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
        precisions=tuple(int(p) for p in privacy_cfg["geohash_rollup_precisions"]),
    )

    now_iso = (generated_at or datetime.now(timezone.utc)).strftime("%Y-%m-%dT%H:%M:%SZ")
    results: list[dict] = []

    for idx, group in enumerate(groups, start=1):
        features = extract_cell_features(
            group.events,
            local_utc_offset_hours=float(features_cfg["local_utc_offset_hours"]),
        )
        decision = classify_features(features, rules_config=rules_cfg)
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
                "diagnostic_id": f"diag_{group.coarse_cell_id}_{group.network_type}_{idx:03d}",
                "coarse_cell_id": group.coarse_cell_id,
                "analysis_window_start": win_start,
                "analysis_window_end": win_end,
                "classification": decision["classification"],
                "classification_method": "rules",
                "evidence_strength": strength,
                "prediction_confidence": decision["prediction_confidence"],
                "supporting_evidence": decision["supporting_evidence"],
                "alternative_explanations": decision["alternative_explanations"],
                "observation_count": group.observation_count,
                "distinct_session_count": group.distinct_session_count,
                "privacy_threshold_met": group.privacy_threshold_met,
                "evidence_source": "observed_aggregate",
                "model_version": decision["model_version"],
                "requires_verification": decision["requires_verification"],
                "generated_at": now_iso,
            }
        )

    return results
