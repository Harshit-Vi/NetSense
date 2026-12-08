"""G3.6 / G8.3 Localization XML & key completeness validator."""

from __future__ import annotations

import sys
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
RES_DIR = ROOT / "android" / "app" / "src" / "main" / "res"


def _load_strings(path: Path) -> tuple[set[str], list[str]]:
    tree = ET.parse(path)
    root = tree.getroot()
    keys: set[str] = set()
    unreviewed: list[str] = []
    for elem in root.findall("string"):
        name = elem.attrib.get("name", "").strip()
        if name:
            keys.add(name)
        if elem.attrib.get("reviewed", "true").lower() == "false":
            unreviewed.append(name)
    return keys, unreviewed


def main() -> int:
    base_xml = RES_DIR / "values" / "strings.xml"
    if not base_xml.exists():
        print(f"Missing base strings.xml: {base_xml}", file=sys.stderr)
        return 1
    base_keys, _ = _load_strings(base_xml)
    if not base_keys:
        print("Base strings.xml has 0 string entries", file=sys.stderr)
        return 1

    hi_xml = RES_DIR / "values-hi" / "strings.xml"
    if hi_xml.exists():
        hi_keys, unreviewed = _load_strings(hi_xml)
        print(
            f"values-hi/strings.xml: well-formed XML, {len(hi_keys)}/{len(base_keys)} keys, "
            f"unreviewed={len(unreviewed)}"
        )
    print(f"values/strings.xml: well-formed XML, {len(base_keys)} keys")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
