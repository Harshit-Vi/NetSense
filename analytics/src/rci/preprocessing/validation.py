"""Telemetry schema validation utilities."""

from __future__ import annotations

import json
from pathlib import Path

import jsonschema

DEFAULT_SCHEMA_PATH = (
    Path(__file__).resolve().parents[4] / "schemas" / "telemetry_event.schema.json"
)


def load_telemetry_schema(schema_path: Path = DEFAULT_SCHEMA_PATH) -> dict:
    """Load canonical telemetry JSON schema."""
    return json.loads(schema_path.read_text(encoding="utf-8"))


def validate_events(
    events: list[dict],
    schema_path: Path = DEFAULT_SCHEMA_PATH,
) -> tuple[list[dict], list[tuple[int, str]]]:
    """Validate events against telemetry_event.schema.json, returning (valid, rejected)."""
    validator = jsonschema.Draft202012Validator(load_telemetry_schema(schema_path))
    valid: list[dict] = []
    rejected: list[tuple[int, str]] = []
    for idx, event in enumerate(events):
        errors = list(validator.iter_errors(event))
        if errors:
            rejected.append((idx, errors[0].message))
        else:
            valid.append(event)
    return valid, rejected
