"""Handover instability synthetic scenario."""

from __future__ import annotations

from simulator.scenarios.engine import generate_scenario_events


def generate(seed: int = 42, **overrides: object) -> list[dict]:
    """Generate synthetic events representing repeated cellular network transitions."""
    return generate_scenario_events("handover_instability", seed=seed, overrides=overrides)
