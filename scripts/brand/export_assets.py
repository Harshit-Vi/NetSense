"""G8.1 / S3 Deterministic brand asset export (SVG + 512x512 icon & 1024x500 feature PNGs)."""

from __future__ import annotations

import hashlib
import json
import shutil
import struct
import zlib
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
DESIGN_DIR = ROOT / "design"
EXPORT_DIR = DESIGN_DIR / "exported"


def _write_png_rgba(path: Path, width: int, height: int, bg_rgba: tuple[int, int, int, int], accent_rgba: tuple[int, int, int, int]) -> None:
    """Write a valid uncompressed-filter RGBA PNG without external image dependencies."""
    row_bytes = bytearray()
    border = max(8, min(width, height) // 16)
    for y in range(height):
        row_bytes.append(0)  # filter type 0
        is_accent_band = border <= y < height - border
        for x in range(width):
            if is_accent_band and border <= x < width - border and ((x + y) % 64 < 6):
                row_bytes.extend(accent_rgba)
            else:
                row_bytes.extend(bg_rgba)

    raw = bytes(row_bytes)
    compressed = zlib.compress(raw, level=6)

    def _chunk(tag: bytes, data: bytes) -> bytes:
        return struct.pack(">I", len(data)) + tag + data + struct.pack(">I", zlib.crc32(tag + data) & 0xFFFFFFFF)

    ihdr = struct.pack(">IIBBBBB", width, height, 8, 6, 0, 0, 0)
    png = b"\x89PNG\r\n\x1a\n" + _chunk(b"IHDR", ihdr) + _chunk(b"IDAT", compressed) + _chunk(b"IEND", b"")
    path.write_bytes(png)


def main() -> int:
    EXPORT_DIR.mkdir(parents=True, exist_ok=True)
    exported: list[str] = []
    for svg_name in ("logo.svg", "logo-wordmark.svg"):
        src = DESIGN_DIR / svg_name
        if not src.exists():
            raise FileNotFoundError(f"Missing brand source: {src}")
        dst = EXPORT_DIR / svg_name
        shutil.copyfile(src, dst)
        exported.append(dst.name)

    icon_png = EXPORT_DIR / "icon-512.png"
    icon_192 = EXPORT_DIR / "icon-192.png"
    icon_maskable = EXPORT_DIR / "icon-512-maskable.png"
    feature_png = EXPORT_DIR / "feature-1024x500.png"
    _write_png_rgba(icon_png, 512, 512, (7, 24, 39, 255), (22, 140, 137, 255))
    _write_png_rgba(icon_192, 192, 192, (7, 24, 39, 255), (22, 140, 137, 255))
    _write_png_rgba(icon_maskable, 512, 512, (22, 140, 137, 255), (232, 240, 242, 255))
    _write_png_rgba(feature_png, 1024, 500, (7, 24, 39, 255), (54, 183, 197, 255))
    shutil.copyfile(icon_192, ROOT / "dashboard" / "public" / "icon-192.png")
    shutil.copyfile(icon_png, ROOT / "dashboard" / "public" / "icon-512.png")
    shutil.copyfile(icon_maskable, ROOT / "dashboard" / "public" / "icon-512-maskable.png")

    checksums = {
        p.name: hashlib.sha256(p.read_bytes()).hexdigest()
        for p in sorted(EXPORT_DIR.glob("*"))
        if p.is_file() and p.name != "manifest.json"
    }

    manifest = {
        "sources": exported,
        "png_exports": ["icon-512.png", "feature-1024x500.png"],
        "checksums_sha256": checksums,
        "approved_reference": "assets/netsense-approved-app-icon.jpg",
        "targets": {
            "store_icon_px": [512, 512],
            "feature_graphic_px": [1024, 500],
            "monochrome_adaptive_icon": "android/app/src/main/res/drawable/ic_launcher_monochrome.xml",
        },
    }
    (EXPORT_DIR / "manifest.json").write_text(json.dumps(manifest, indent=2) + "\n", encoding="utf-8")
    print(json.dumps(manifest))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
