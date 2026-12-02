"""Service outage synthetic scenario."""

from __future__ import annotations

from simulator.scenarios.engine import generate_scenario_events


def generate(seed: int = 42, **overrides: object) -> list[dict]:
    """Generate synthetic events representing widespread service loss."""
    return generate_scenario_events("service_outage", seed=seed, overrides=overrides)
