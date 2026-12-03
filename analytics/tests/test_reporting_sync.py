import json
import sys
from pathlib import Path

import jsonschema

from rci.reporting.diagnostics import geohash_to_wkt_polygon, sync_diagnostics

REPO_ROOT = Path(__file__).resolve().parents[2]
DIAGNOSTIC_SCHEMA_PATH = REPO_ROOT / "schemas" / "diagnostic_result.schema.json"


class _FakeClient:
    def __init__(self) -> None:
        self.stats: list[dict] = []
        self.diagnostics: list[dict] = []

    def upsert_public_cell_stats(self, rows: list[dict]) -> int:
        self.stats.extend(rows)
        return len(rows)

    def upsert_diagnostics(self, rows: list[dict]) -> int:
        self.diagnostics.extend(rows)
        return len(rows)


def test_sync_diagnostics_persists_threshold_gated_stats_and_valid_diagnostics() -> None:
    if str(REPO_ROOT) not in sys.path:
        sys.path.insert(0, str(REPO_ROOT))
    from simulator.scenarios import weak_coverage

    events = weak_coverage.generate(seed=42)
    fake = _FakeClient()
    summary = sync_diagnostics(events, client=fake, dry_run=False)  # type: ignore[arg-type]

    assert summary["public_cell_stats_count"] >= 1
    assert summary["diagnostics_count"] == summary["public_cell_stats_count"]
    assert summary["persisted_stats"] == summary["public_cell_stats_count"]
    assert summary["persisted_diagnostics"] == summary["diagnostics_count"]
    assert fake.stats[0]["distinct_session_count"] >= 10
    assert fake.stats[0]["cell_geom"].startswith("SRID=4326;POLYGON((")

    schema = json.loads(DIAGNOSTIC_SCHEMA_PATH.read_text(encoding="utf-8"))
    jsonschema.Draft202012Validator(schema).validate(fake.diagnostics[0])


def test_geohash_wkt_polygon_closes_ring() -> None:
    wkt = geohash_to_wkt_polygon("tv2nz4y")
    assert wkt.startswith("SRID=4326;POLYGON((")
    assert wkt.endswith("))")
