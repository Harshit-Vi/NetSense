"""G2.2 Evidence-gated scoring calculator from docs/implementation/RELEASE-TRACKER.md."""

from __future__ import annotations

import json
import re
import subprocess
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
TRACKER = ROOT / "docs" / "implementation" / "RELEASE-TRACKER.md"
RESULTS_DIR = ROOT / "docs" / "implementation" / "evidence" / "results"
OWNER_DIR = ROOT / "docs" / "implementation" / "evidence" / "owner"

H_WEIGHTS: dict[str, int] = {
    "H": 10,
    "H0": 8,
    "A": 22,
    "D": 16,
    "B": 12,
    "S": 12,
    "V": 14,
    "P": 14,
}

G_WEIGHTS: dict[str, int] = {
    "G0": 10,
    "G1": 6,
    "G2": 8,
    "G3": 16,
    "G4": 14,
    "G5": 8,
    "G6": 8,
    "G7": 8,
    "G8": 10,
    "G9": 12,
}

WEIGHTS: dict[str, int] = G_WEIGHTS

AGENT_READINESS_MAX = 50
OWNER_READINESS_MAX = 50

REQUIRED_OWNER_FIELDS = (
    "Date",
    "Commit SHA",
    "Environment",
    "Procedure",
    "Raw Output",
    "Cross-Reference IDs",
    "Result",
)

OWNER_CATEGORIES: dict[str, tuple[set[str], int]] = {
    "Verification and CI": ({"OA-12", "OA-18", "OA-19"}, 5),
    "Security and privacy": ({"OA-10", "OA-13", "OA-20"}, 5),
    "Backend on staging": ({"OA-01", "OA-02", "OA-03", "OA-04", "OA-21"}, 10),
    "Operations": ({"OA-05", "OA-14"}, 6),
    "Android release build and signing": ({"OA-08"}, 6),
    "Device and field validation": ({"OA-06", "OA-07", "OA-16"}, 8),
    "Store and compliance": ({"OA-09", "OA-15", "OA-17"}, 6),
    "Localization and accessibility": ({"OA-11"}, 4),
}


def current_git_sha(repo_root: Path = ROOT) -> str:
    res = subprocess.run(
        ["git", "rev-parse", "HEAD"],
        cwd=repo_root,
        capture_output=True,
        text=True,
        check=False,
    )
    return res.stdout.strip() if res.returncode == 0 else ""


def _evidence_valid(evidence_rel: str, repo_root: Path, head_sha: str) -> tuple[bool, str]:
    norm = evidence_rel.strip().replace("\\", "/")
    ev_path = repo_root / norm
    if not ev_path.exists() or not ev_path.is_file():
        return False, "missing_evidence"
    if ev_path.stat().st_size == 0:
        return False, "empty_evidence"

    # V2 (H-04): Only machine-generated result JSON files or validated OA-*.md owner files count.
    if norm.startswith("docs/implementation/evidence/results/") and ev_path.suffix == ".json":
        try:
            data = json.loads(ev_path.read_text(encoding="utf-8"))
        except (OSError, json.JSONDecodeError):
            return False, "invalid_json"
        if data.get("status") != "PASS" or data.get("exit_code") != 0:
            return False, "suite_not_pass"
        if head_sha and data.get("git_sha") != head_sha:
            return False, "stale_sha"
        return True, "ok"

    if norm.startswith("docs/implementation/evidence/owner/") and ev_path.name.startswith("OA-"):
        ok, _ = validate_owner_evidence(ev_path)
        return (True, "ok") if ok else (False, "invalid_owner_evidence")

    return False, "plain_file_not_accepted_as_evidence"


def validate_owner_evidence(path: Path) -> tuple[bool, str | None]:
    if path.name == "OA-TEMPLATE.md":
        return False, None
    text = path.read_text(encoding="utf-8").strip()
    if not text:
        return False, None
    m_id = re.match(r"^(OA-\d{2})\b", path.name)
    if not m_id:
        return False, None
    oa_id = m_id.group(1)

    for field in REQUIRED_OWNER_FIELDS:
        if not re.search(rf"(?im)^\s*(?:#+\s*|[-*]\s*)?\**{re.escape(field)}\b", text):
            return False, None

    if not re.search(r"(?im)Result\**:?\s*PASS\b", text):
        return False, None

    # Ensure Raw Output has non-empty content (not just a header or placeholder).
    raw_match = re.search(r"(?is)Raw Output\**[:\s]*(.+?)(?:\n#|\n\*\*|$)", text)
    if not raw_match or len(raw_match.group(1).strip()) < 10:
        return False, None

    return True, oa_id


def compute_scores(repo_root: Path = ROOT, head_sha: str | None = None) -> dict:
    tracker_path = repo_root / "docs" / "implementation" / "RELEASE-TRACKER.md"
    owner_dir = repo_root / "docs" / "implementation" / "evidence" / "owner"
    sha = head_sha if head_sha is not None else current_git_sha(repo_root)

    text = tracker_path.read_text(encoding="utf-8")
    section_re = re.compile(r"^###\s+([A-Z]\d*)\b.*$", re.MULTILINE)
    matches = list(section_re.finditer(text))
    found_keys = {m.group(1) for m in matches}
    active_weights = H_WEIGHTS if (found_keys & set(H_WEIGHTS)) else G_WEIGHTS

    wp_breakdown: dict[str, dict] = {}
    internal_pts = 0.0

    for idx, match in enumerate(matches):
        wp = match.group(1)
        if wp not in active_weights:
            continue
        start = match.end()
        end = matches[idx + 1].start() if idx + 1 < len(matches) else len(text)
        block = text[start:end]

        criteria = re.findall(
            r"^\s*-\s*\[([ xX])\]\s*([A-Za-z0-9._-]+)\s*\|\s*evidence:\s*(.+?)\s*$",
            block,
            re.MULTILINE,
        )
        total = len(criteria)
        verified = 0
        reasons: dict[str, str] = {}
        for checked, cid, ev_rel in criteria:
            if checked.lower() != "x":
                reasons[cid] = "unchecked"
                continue
            ok, reason = _evidence_valid(ev_rel, repo_root, sha)
            if ok:
                verified += 1
            else:
                reasons[cid] = reason

        weight = active_weights[wp]
        earned = (weight * (verified / total)) if total > 0 else 0.0
        internal_pts += earned
        wp_breakdown[wp] = {
            "weight": weight,
            "verified": verified,
            "total": total,
            "earned": round(earned, 2),
            "unverified_reasons": reasons,
        }

    valid_owner_ids: set[str] = set()
    valid_owner_files: list[str] = []
    if owner_dir.exists():
        for p in sorted(owner_dir.glob("OA-*.md")):
            ok, oa_id = validate_owner_evidence(p)
            if ok and oa_id:
                valid_owner_ids.add(oa_id)
                valid_owner_files.append(p.name)

    owner_pts = 0
    for ids, cap in OWNER_CATEGORIES.values():
        matched = len(valid_owner_ids & ids)
        if matched > 0:
            earned_cat = round(cap * (matched / len(ids)))
            owner_pts += min(cap, earned_cat)
    owner_pts = min(OWNER_READINESS_MAX, owner_pts)

    agent_pts = round(internal_pts * 0.5)
    return {
        "internal_completion_pct": round(internal_pts, 1),
        "agent_readiness_points": agent_pts,
        "agent_readiness_max": AGENT_READINESS_MAX,
        "owner_readiness_points": owner_pts,
        "owner_readiness_max": OWNER_READINESS_MAX,
        "total_readiness_points": agent_pts + owner_pts,
        "head_sha": sha,
        "valid_owner_evidence_files": valid_owner_files,
        "work_packages": wp_breakdown,
    }


if __name__ == "__main__":
    print(json.dumps(compute_scores(), indent=2))
