"""WP17.B contract lock, 10-category fixture parity, and SQL enum parity tests."""

from __future__ import annotations

import hashlib
import json
from pathlib import Path

from rci.preprocessing.cleaning import deduplicate_events
from rci.preprocessing.validation import validate_events

REPO_ROOT = Path(__file__).resolve().parents[2]
EXAMPLES_DIR = REPO_ROOT / "schemas" / "examples"


def test_schema_contract_lock_matches_sha256() -> None:
    lock = json.loads((REPO_ROOT / "schemas" / "contract.lock.json").read_text(encoding="utf-8"))
    for rel_path, expected_sha in lock.items():
        actual_sha = hashlib.sha256((REPO_ROOT / rel_path).read_bytes()).hexdigest()
        assert actual_sha == expected_sha, (
            f"Schema {rel_path} changed without updating schemas/contract.lock.json "
            "and downstream consumers (migration, fixtures, tests)"
        )


def test_all_ten_shared_fixture_categories() -> None:
    valid_files = [
        "valid_minimum_event.json",
        "valid_signal_sample.json",
        "valid_missing_optional.json",
        "valid_network_loss.json",
        "valid_performance_sample.json",
    ]
    for name in valid_files:
        payload = json.loads((EXAMPLES_DIR / name).read_text(encoding="utf-8"))
        valid, rejected = validate_events([payload])
        assert len(valid) == 1 and len(rejected) == 0, (
            f"Expected {name} to be valid, got: {rejected}"
        )

    invalid_files = [
        "invalid_exact_timestamp.json",
        "invalid_coarse_cell_id.json",
        "invalid_event_type.json",
        "invalid_network_type.json",
        "invalid_rsrp_out_of_range.json",
        "invalid_missing_required.json",
        "invalid_raw_coordinates.json",
        "invalid_unknown_field.json",
    ]
    for name in invalid_files:
        payload = json.loads((EXAMPLES_DIR / name).read_text(encoding="utf-8"))
        valid, rejected = validate_events([payload])
        assert len(valid) == 0 and len(rejected) == 1, f"Expected {name} to be rejected"

    malformed = (EXAMPLES_DIR / "invalid_malformed_json.txt").read_text(encoding="utf-8")
    try:
        json.loads(malformed)
        raise AssertionError("Expected malformed JSON to fail parsing")
    except json.JSONDecodeError:
        pass

    dup_batch = json.loads(
        (EXAMPLES_DIR / "batch_duplicate_event_id.json").read_text(encoding="utf-8")
    )
    valid, rejected = validate_events(dup_batch["events"])
    assert len(rejected) == 0
    assert len(deduplicate_events(valid)) == 1


def test_sql_migration_enums_match_telemetry_schema() -> None:
    schema = json.loads(
        (REPO_ROOT / "schemas" / "telemetry_event.schema.json").read_text(encoding="utf-8")
    )
    sql = (
        REPO_ROOT
        / "supabase"
        / "migrations"
        / "20261001000000_telemetry_events_and_public_cell_stats.sql"
    ).read_text(encoding="utf-8")

    for ev_type in schema["properties"]["event_type"]["enum"]:
        assert f"'{ev_type}'" in sql
    for net_type in schema["properties"]["network_type"]["enum"]:
        assert f"'{net_type}'" in sql


def test_golden_path_reports_only_exercised_stages() -> None:
    import sys

    scripts_dir = REPO_ROOT / "analytics" / "scripts"
    if str(scripts_dir) not in sys.path:
        sys.path.insert(0, str(scripts_dir))
    from golden_path_gate import run_golden_path

    report = run_golden_path(db_url="postgresql://127.0.0.1:5432/postgres")
    stage_names = [s["stage"] for s in report["stages"]]
    assert stage_names == [
        "S1-SIMULATOR",
        "S2-SCHEMA",
        "S3-INGEST",
        "S4-DB",
        "S5-ANALYTICS",
        "S6-PUBLISH",
        "S7-RETRIEVAL",
        "S8-ANSWER",
        "S9-DASHBOARD",
        "S10-FAILURE",
        "S11-CONNECTIVITY-LEVELS",
        "S12-HISTORY-MERGE-SAFETY",
        "S13-REPORT-CONTRACT",
        "S14-LEVEL-LIFECYCLE",
    ]
    assert report["input"] == "synthetic"
    separate = {"S3-INGEST", "S4-DB", "S7-RETRIEVAL", "S8-ANSWER", "S9-DASHBOARD"}
    for stage in report["stages"]:
        assert stage["status"] == ("not_run" if stage["stage"] in separate else "pass")
    assert report["stages"][5]["mode"] == "memory"
