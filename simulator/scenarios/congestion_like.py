"""Congestion-like degradation synthetic scenario."""

from __future__ import annotations

from simulator.scenarios.engine import generate_scenario_events


def generate(seed: int = 42, **overrides: object) -> list[dict]:
    """Generate synthetic events representing adequate signal with degraded performance."""
    return generate_scenario_events("congestion_like", seed=seed, overrides=overrides)
