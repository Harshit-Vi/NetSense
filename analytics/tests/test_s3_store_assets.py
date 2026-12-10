"""Tests for S3 store PNG asset generation and dimensions."""

from __future__ import annotations

import struct
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
if str(ROOT) not in sys.path:
    sys.path.insert(0, str(ROOT))

from scripts.brand import export_assets  # noqa: E402


def _png_dimensions(path: Path) -> tuple[int, int]:
    data = path.read_bytes()
    assert data[:8] == b"\x89PNG\r\n\x1a\n"
    w, h = struct.unpack(">II", data[16:24])
    return w, h


def test_export_assets_creates_512_icon_and_1024x500_feature_png() -> None:
    assert export_assets.main() == 0
    assert _png_dimensions(ROOT / "design" / "exported" / "icon-512.png") == (512, 512)
    assert _png_dimensions(ROOT / "design" / "exported" / "feature-1024x500.png") == (1024, 500)
    assert (ROOT / "design" / "exported" / "manifest.json").exists()
