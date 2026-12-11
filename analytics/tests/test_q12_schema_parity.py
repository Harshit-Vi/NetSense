"""Tests for Q-12: packaged telemetry schema must stay byte-identical to canonical schema."""

from __future__ import annotations

from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]


def test_packaged_telemetry_schema_matches_canonical_schema() -> None:
    canonical = (ROOT / "schemas" / "telemetry_event.schema.json").read_bytes()
    packaged = (
        ROOT / "analytics" / "src" / "rci" / "schemas" / "telemetry_event.schema.json"
    ).read_bytes()
    assert packaged == canonical, (
        "analytics/src/rci/schemas/telemetry_event.schema.json drifted "
        "from schemas/telemetry_event.schema.json"
    )
