from __future__ import annotations

import hashlib
import json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]


def test_contract_lock_hashes_match_all_canonical_schemas() -> None:
    lock_path = ROOT / "schemas" / "contract.lock.json"
    lock = json.loads(lock_path.read_text(encoding="utf-8"))
    expected_schemas = {
        "schemas/telemetry_event.schema.json",
        "schemas/diagnostic_result.schema.json",
        "schemas/connectivity_cell.schema.json",
        "schemas/community_report.schema.json",
    }
    assert expected_schemas.issubset(set(lock.keys()))
    for rel in expected_schemas:
        digest = hashlib.sha256((ROOT / rel).read_bytes()).hexdigest()
        assert lock[rel] == digest, f"Lockfile mismatch for {rel}"


def test_android_prod_source_set_has_no_demo_fixtures() -> None:
    prod_dir = ROOT / "android" / "app" / "src" / "prod"
    assert prod_dir.exists()
    for file_path in prod_dir.rglob("*.kt"):
        text = file_path.read_text(encoding="utf-8")
        assert "DEMO DATA" not in text, f"Demo fixture string found in prod source: {file_path}"
        assert "tu9k29q" not in text, f"Synthetic demo cell ID found in prod source: {file_path}"


def test_android_localization_resources_present() -> None:
    en_strings = ROOT / "android" / "app" / "src" / "main" / "res" / "values" / "strings.xml"
    hi_strings = ROOT / "android" / "app" / "src" / "main" / "res" / "values-hi" / "strings.xml"
    assert en_strings.exists() and en_strings.stat().st_size > 0
    assert hi_strings.exists() and hi_strings.stat().st_size > 0


def test_design_tokens_match_android_and_dashboard() -> None:
    tokens = json.loads((ROOT / "design" / "tokens.json").read_text(encoding="utf-8"))
    colors_xml = (
        ROOT / "android" / "app" / "src" / "main" / "res" / "values" / "colors.xml"
    ).read_text(encoding="utf-8").lower()
    index_css = (ROOT / "dashboard" / "src" / "index.css").read_text(encoding="utf-8").lower()

    expected_pairs = [
        tokens["colors"]["primary"],
        tokens["colors"]["midnightNavy"],
        tokens["colors"]["deepSlate"],
        tokens["colors"]["signalCyan"],
        tokens["colors"]["forestGreen"],
        tokens["colors"]["surface"],
        tokens["colors"]["levels"]["strong"],
        tokens["colors"]["levels"]["moderate"],
        tokens["colors"]["levels"]["weak"],
        tokens["colors"]["levels"]["unknown"],
    ]
    for hex_color in expected_pairs:
        c = hex_color.lower()
        assert c in colors_xml, f"Design token {c} missing from Android colors.xml"
        assert c in index_css, f"Design token {c} missing from dashboard index.css"
    assert (ROOT / "assets" / "netsense-approved-app-icon.jpg").exists()


def test_android_network_security_config_disables_cleartext() -> None:
    nsc = (
        ROOT / "android" / "app" / "src" / "main" / "res" / "xml" / "network_security_config.xml"
    ).read_text(encoding="utf-8")
    manifest = (ROOT / "android" / "app" / "src" / "main" / "AndroidManifest.xml").read_text(
        encoding="utf-8"
    )
    assert 'cleartextTrafficPermitted="false"' in nsc
    assert 'android:networkSecurityConfig="@xml/network_security_config"' in manifest
