"""Healthy network synthetic scenario."""

from __future__ import annotations

from simulator.scenarios.engine import generate_scenario_events


def generate(seed: int = 42, **overrides: object) -> list[dict]:
    """Generate synthetic events representing healthy mobile coverage."""
    return generate_scenario_events("healthy_network", seed=seed, overrides=overrides)
