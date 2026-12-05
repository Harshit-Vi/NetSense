"""Phase P4 (API-01, API-05) cross-language connectivity_cell.schema.json contract tests."""

from __future__ import annotations

import json
from datetime import UTC, datetime
from pathlib import Path

import jsonschema
import pytest

from rci.evidence.connectivity_levels import classify_cell_connectivity_level

REPO_ROOT = Path(__file__).resolve().parents[2]
SCHEMA_PATH = REPO_ROOT / "schemas" / "connectivity_cell.schema.json"
EXAMPLES_DIR = REPO_ROOT / "schemas" / "examples" / "connectivity_cell"


def test_connectivity_cell_schema_validates_examples_and_python_output() -> None:
    schema = json.loads(SCHEMA_PATH.read_text(encoding="utf-8"))
    validator = jsonschema.Draft202012Validator(schema)

    valid_ex = json.loads(
        (EXAMPLES_DIR / "valid_connectivity_cell.json").read_text(encoding="utf-8")
    )
    validator.validate(valid_ex)

    invalid_ex = json.loads(
        (EXAMPLES_DIR / "invalid_connectivity_cell_unknown_field.json").read_text(encoding="utf-8")
    )
    with pytest.raises(jsonschema.ValidationError):
        validator.validate(invalid_ex)

    now = datetime(2026, 10, 5, 12, 0, tzinfo=UTC)
    level_rec = classify_cell_connectivity_level(
        [
            {
                "coarse_cell_id": "tv2nz4y",
                "geohash_precision": 7,
                "window_start": f"2026-10-01T0{i}:00:00Z",
                "window_end": f"2026-10-01T0{i + 1}:00:00Z",
                "network_type": "4g",
                "observation_count": 20,
                "distinct_session_count": 12,
                "rsrp_median": -84.0,
                "sinr_median": 14.0,
                "signal_failure_ratio": 0.02,
            }
            for i in range(3)
        ],
        cell_id="tv2nz4y",
        precision=7,
        network_type="4g",
        now_dt=now,
    )
    dto = {
        "contract_version": "1.0",
        **{k: v for k, v in level_rec.items() if k != "explanation"},
    }
    validator.validate(dto)
