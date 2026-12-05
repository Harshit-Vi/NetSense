"""Telemetry schema validation utilities."""

from __future__ import annotations

import json
import os
from importlib import resources
from pathlib import Path

import jsonschema


def load_telemetry_schema(schema_path: Path | None = None) -> dict:
    """Load canonical telemetry JSON schema from path, RCI_SCHEMA_PATH, or package data."""
    if schema_path is not None:
        return json.loads(schema_path.read_text(encoding="utf-8"))
    env_path = os.environ.get("RCI_SCHEMA_PATH")
    if env_path:
        return json.loads(Path(env_path).read_text(encoding="utf-8"))
    text = (
        resources.files("rci.schemas")
        .joinpath("telemetry_event.schema.json")
        .read_text(encoding="utf-8")
    )
    return json.loads(text)


def validate_event(
    event: dict,
    schema_path: Path | None = None,
    *,
    validator: jsonschema.Draft202012Validator | None = None,
) -> tuple[bool, str | None]:
    """Validate a single telemetry event against telemetry_event.schema.json."""
    if not isinstance(event, dict):
        return False, "event must be a dict"
    active_validator = validator or jsonschema.Draft202012Validator(
        load_telemetry_schema(schema_path)
    )
    errors = sorted(active_validator.iter_errors(event), key=lambda err: list(err.path))
    if errors:
        return False, errors[0].message
    return True, None


def validate_events(
    events: list[dict],
    schema_path: Path | None = None,
) -> tuple[list[dict], list[tuple[int, str]]]:
    """Validate events against telemetry_event.schema.json, returning (valid, rejected)."""
    validator = jsonschema.Draft202012Validator(load_telemetry_schema(schema_path))
    valid: list[dict] = []
    rejected: list[tuple[int, str]] = []
    for idx, event in enumerate(events):
        is_valid, error = validate_event(event, validator=validator)
        if is_valid:
            valid.append(event)
        else:
            rejected.append((idx, error or "schema validation failed"))
    return valid, rejected
