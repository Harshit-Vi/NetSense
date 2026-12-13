"""Tests for S4 Play/Data-Safety drafts parity with AndroidManifest.xml."""

from __future__ import annotations

from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]


def test_play_pack_covers_manifest_permissions_and_fgs_type() -> None:
    manifest = (ROOT / "android" / "app" / "src" / "main" / "AndroidManifest.xml").read_text(
        encoding="utf-8"
    )
    play_pack = (ROOT / "docs" / "release" / "play-console-pack.md").read_text(encoding="utf-8")

    assert 'android:foregroundServiceType="location"' in manifest
    assert "foregroundServiceType" in play_pack or "location" in play_pack.lower()
    for perm in ("ACCESS_FINE_LOCATION", "READ_PHONE_STATE", "POST_NOTIFICATIONS"):
        assert perm in manifest
        assert perm in play_pack or perm.lower().replace("_", " ") in play_pack.lower()
