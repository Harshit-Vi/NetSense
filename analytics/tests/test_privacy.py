import json
import re
import sys
from pathlib import Path

import jsonschema

REPO_ROOT = Path(__file__).resolve().parents[2]
SCHEMA_PATH = REPO_ROOT / "schemas" / "telemetry_event.schema.json"
INGEST_DIR = REPO_ROOT / "supabase" / "functions" / "ingest-events"

FORBIDDEN_KEYS = {
    "latitude",
    "longitude",
    "lat",
    "lng",
    "lon",
    "imei",
    "imsi",
    "android_id",
    "mac_address",
    "serial",
    "ip_address",
}


def test_simulator_sample_enforces_privacy_invariants() -> None:
    sys.path.insert(0, str(REPO_ROOT / "simulator"))
    from generate import generate_sample_event  # type: ignore[import-not-found]

    event = generate_sample_event()
    assert not (FORBIDDEN_KEYS & set(event.keys()))
    assert re.fullmatch(r"^[0-9b-hjkmnp-z]{7}$", event["coarse_cell_id"])
    assert re.fullmatch(r"^\d{4}-\d{2}-\d{2}T\d{2}:(00|15|30|45):00Z$", event["event_time_bucket"])

    schema = json.loads(SCHEMA_PATH.read_text(encoding="utf-8"))
    jsonschema.Draft202012Validator(schema).validate(event)


def test_ingest_edge_function_has_no_ip_or_payload_logging() -> None:
    forbidden_patterns = re.compile(
        r"(x-forwarded-for|x-real-ip|cf-connecting-ip|user-agent|console\.log)",
        re.I,
    )
    for filename in ("index.ts", "validate.ts"):
        content = (INGEST_DIR / filename).read_text(encoding="utf-8")
        assert not forbidden_patterns.search(content), (
            f"Privacy audit failed: forbidden logging/header pattern in {filename}"
        )
    index_src = (INGEST_DIR / "index.ts").read_text(encoding="utf-8")
    if "console.info(" in index_src:
        assert "console.info(JSON.stringify({ event, ...counts }))" in index_src
