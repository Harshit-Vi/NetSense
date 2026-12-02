"""Weak coverage (dead zone) synthetic scenario."""

from __future__ import annotations

from simulator.scenarios.engine import generate_scenario_events


def generate(seed: int = 42, **overrides: object) -> list[dict]:
    """Generate synthetic events representing persistent weak coverage."""
    return generate_scenario_events("weak_coverage", seed=seed, overrides=overrides)
