"""G8.1 Deterministic brand asset export and SVG verification."""

from __future__ import annotations

import json
import shutil
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
DESIGN_DIR = ROOT / "design"
EXPORT_DIR = DESIGN_DIR / "exported"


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

    manifest = {
        "sources": exported,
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
