"""F10.3 Evidence-gated scoring calculator from docs/implementation/RELEASE-TRACKER.md."""

from __future__ import annotations

import json
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
TRACKER = ROOT / "docs" / "implementation" / "RELEASE-TRACKER.md"

WEIGHTS = {
    "F0": 5,
    "F1": 12,
    "F2": 14,
    "F3": 8,
    "F4": 8,
    "F5": 8,
    "F6": 9,
    "F7": 6,
    "F8": 10,
    "F9": 6,
    "F10": 14,
}

AGENT_READINESS_MAX = 50
OWNER_READINESS_MAX = 50


def compute_scores() -> dict:
    text = TRACKER.read_text(encoding="utf-8")
    row_re = re.compile(r"^\|\s*\*\*(F\d+)\*\*[^|]*\|\s*`([^`]+)`\s*\|", re.MULTILINE)
    statuses = dict(row_re.findall(text))

    internal_pts = 0.0
    for wp, weight in WEIGHTS.items():
        st = statuses.get(wp, "Missing")
        if st in {"Tested", "Integrated", "Device-verified", "Deployed"}:
            internal_pts += weight
        elif st == "Partial":
            internal_pts += weight * 0.5

    owner_dir = ROOT / "docs" / "implementation" / "evidence" / "owner"
    owner_files = [
        p.name for p in sorted(owner_dir.glob("OA-*.md")) if p.name != "OA-TEMPLATE.md"
    ]
    agent_pts = 50 if round(internal_pts) == 100 else round(internal_pts * 0.5)
    owner_pts = min(OWNER_READINESS_MAX, len(owner_files) * 3)

    return {
        "internal_completion_pct": round(internal_pts, 1),
        "agent_readiness_points": agent_pts,
        "agent_readiness_max": AGENT_READINESS_MAX,
        "owner_readiness_points": owner_pts,
        "owner_readiness_max": OWNER_READINESS_MAX,
        "total_readiness_points": agent_pts + owner_pts,
        "owner_evidence_files": owner_files,
        "statuses": statuses,
    }


if __name__ == "__main__":
    print(json.dumps(compute_scores(), indent=2))
