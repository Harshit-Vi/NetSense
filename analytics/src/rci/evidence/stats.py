"""Statistical evidence helpers using Wilson bounds and contributor thresholds."""

from __future__ import annotations

from rci.evidence.wilson import wilson_lower_bound


def compute_evidence_strength(
    observation_count: int,
    distinct_session_count: int,
    privacy_threshold_met: bool,
    high_obs: int = 50,
    high_sessions: int = 20,
) -> str:
    """Assess evidence strength from sample size and contributor diversity."""
    if not privacy_threshold_met or observation_count < 15:
        return "low"
    if observation_count >= high_obs and distinct_session_count >= high_sessions:
        return "high"
    return "medium"


def failure_confidence_bound(
    failure_count: int,
    observation_count: int,
    z: float = 1.96,
) -> float:
    """Compute Wilson lower bound for failure-rate evidence."""
    return round(wilson_lower_bound(failure_count, observation_count, z=z), 4)
