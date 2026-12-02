"""Configuration loader for version-controlled rules and thresholds."""

from __future__ import annotations

from pathlib import Path

import yaml

CONFIG_DIR = Path(__file__).resolve().parent


def load_yaml_config(filename: str) -> dict:
    """Load a YAML configuration file from rci.config."""
    path = CONFIG_DIR / filename
    return yaml.safe_load(path.read_text(encoding="utf-8"))


def load_thresholds() -> dict:
    """Load privacy, evidence, and feature thresholds."""
    return load_yaml_config("thresholds.yaml")


def load_rules() -> dict:
    """Load deterministic root-cause classification rules."""
    return load_yaml_config("rules.yaml")
