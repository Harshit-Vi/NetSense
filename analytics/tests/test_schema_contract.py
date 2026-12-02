import json
from pathlib import Path

import jsonschema

REPO_ROOT = Path(__file__).resolve().parents[2]
SCHEMA_PATH = REPO_ROOT / "schemas" / "telemetry_event.schema.json"
DIAGNOSTIC_SCHEMA_PATH = REPO_ROOT / "schemas" / "diagnostic_result.schema.json"
EXAMPLES_DIR = REPO_ROOT / "schemas" / "examples"


def _load_schema(path: Path = SCHEMA_PATH) -> dict:
    return json.loads(path.read_text(encoding="utf-8"))


def test_valid_telemetry_fixtures_pass_schema() -> None:
    schema = _load_schema()
    validator = jsonschema.Draft202012Validator(schema)
    valid_files = [
        p for p in sorted(EXAMPLES_DIR.glob("valid_*.json"))
        if p.name != "valid_diagnostic_result.json"
    ]
    assert valid_files, "Expected at least one valid_*.json telemetry fixture in schemas/examples"

    for fixture in valid_files:
        payload = json.loads(fixture.read_text(encoding="utf-8"))
        errors = list(validator.iter_errors(payload))
        assert not errors, f"{fixture.name} failed validation: {[e.message for e in errors]}"


def test_valid_diagnostic_fixture_passes_schema() -> None:
    schema = _load_schema(DIAGNOSTIC_SCHEMA_PATH)
    validator = jsonschema.Draft202012Validator(schema)
    fixture = EXAMPLES_DIR / "valid_diagnostic_result.json"
    payload = json.loads(fixture.read_text(encoding="utf-8"))
    errors = list(validator.iter_errors(payload))
    assert not errors, f"{fixture.name} failed validation: {[e.message for e in errors]}"


def test_invalid_telemetry_fixtures_fail_schema() -> None:
    schema = _load_schema()
    validator = jsonschema.Draft202012Validator(schema)
    invalid_files = sorted(EXAMPLES_DIR.glob("invalid_*.json"))
    assert invalid_files, "Expected at least one invalid_*.json fixture in schemas/examples"

    for fixture in invalid_files:
        payload = json.loads(fixture.read_text(encoding="utf-8"))
        errors = list(validator.iter_errors(payload))
        assert errors, f"{fixture.name} unexpectedly passed schema validation"


def test_wifi_event_rejects_cellular_radio_fields() -> None:
    schema = _load_schema()
    validator = jsonschema.Draft202012Validator(schema)
    wifi_with_rsrp = {
        "event_id": "6f7a8b9c-6666-4777-8888-999900001111",
        "event_time_bucket": "2026-10-03T10:00:00Z",
        "coarse_cell_id": "tv2nz4y",
        "event_type": "signal_sample",
        "network_type": "wifi",
        "rsrp": -95,
    }
    errors = list(validator.iter_errors(wifi_with_rsrp))
    assert errors, "wifi event with non-null rsrp must be rejected"
