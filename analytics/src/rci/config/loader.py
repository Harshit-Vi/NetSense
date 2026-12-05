"""Configuration loader for version-controlled rules and thresholds."""

from __future__ import annotations

from importlib import resources

import yaml


def load_yaml_config(filename: str) -> dict:
    """Load a YAML configuration file packaged inside rci.config."""
    text = resources.files("rci.config").joinpath(filename).read_text(encoding="utf-8")
    return yaml.safe_load(text)


def load_thresholds() -> dict:
    """Load privacy, evidence, and feature thresholds."""
    return load_yaml_config("thresholds.yaml")


def load_rules() -> dict:
    """Load deterministic root-cause classification rules."""
    return load_yaml_config("rules.yaml")


def load_connectivity_rules() -> dict:
    """Load versioned connectivity-level classification rules (Appendix B defaults)."""
    return load_yaml_config("connectivity_rules.yaml")
