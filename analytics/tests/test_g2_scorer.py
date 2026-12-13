"""Tests for G2 evidence-gated scorer (anti-exploit & SHA integrity)."""

from __future__ import annotations

import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
if str(ROOT) not in sys.path:
    sys.path.insert(0, str(ROOT))

from scripts.score import compute_scores  # noqa: E402


def _setup_repo(tmp_path: Path, tracker_body: str) -> Path:
    tracker = tmp_path / "docs" / "implementation" / "RELEASE-TRACKER.md"
    tracker.parent.mkdir(parents=True, exist_ok=True)
    tracker.write_text(tracker_body, encoding="utf-8")
    (tmp_path / "docs" / "implementation" / "evidence" / "owner").mkdir(parents=True, exist_ok=True)
    results_dir = tmp_path / "docs" / "implementation" / "evidence" / "results"
    results_dir.mkdir(parents=True, exist_ok=True)
    return tmp_path


def test_empty_owner_files_score_zero(tmp_path: Path) -> None:
    repo = _setup_repo(tmp_path, "### G0\n- [ ] G0.1 | evidence: docs/missing.md\n")
    owner_dir = repo / "docs" / "implementation" / "evidence" / "owner"
    for i in range(1, 18):
        (owner_dir / f"OA-{i:02d}-empty.md").write_text("", encoding="utf-8")

    scores = compute_scores(repo_root=repo, head_sha="abc123")
    assert scores["owner_readiness_points"] == 0
    assert scores["valid_owner_evidence_files"] == []


def test_stale_sha_and_failing_result_score_zero(tmp_path: Path) -> None:
    tracker = (
        "### G0\n"
        "- [x] G0.1 | evidence: docs/implementation/evidence/results/stale.json\n"
        "- [x] G0.2 | evidence: docs/implementation/evidence/results/fail.json\n"
        "- [x] G0.3 | evidence: docs/implementation/evidence/results/good.json\n"
    )
    repo = _setup_repo(tmp_path, tracker)
    res_dir = repo / "docs" / "implementation" / "evidence" / "results"
    (res_dir / "stale.json").write_text(
        json.dumps({"status": "PASS", "exit_code": 0, "git_sha": "old_sha"}), encoding="utf-8"
    )
    (res_dir / "fail.json").write_text(
        json.dumps({"status": "FAIL", "exit_code": 1, "git_sha": "cur_sha"}), encoding="utf-8"
    )
    (res_dir / "good.json").write_text(
        json.dumps({"status": "PASS", "exit_code": 0, "git_sha": "cur_sha"}), encoding="utf-8"
    )

    scores = compute_scores(repo_root=repo, head_sha="cur_sha")
    assert scores["work_packages"]["G0"]["verified"] == 1
    assert scores["work_packages"]["G0"]["total"] == 3
    assert scores["work_packages"]["G0"]["unverified_reasons"]["G0.1"] == "stale_sha"
    assert scores["work_packages"]["G0"]["unverified_reasons"]["G0.2"] == "suite_not_pass"


def test_label_only_status_without_evidence_scores_zero(tmp_path: Path) -> None:
    tracker = "| **G0** | `Integrated` | done |\n"
    repo = _setup_repo(tmp_path, tracker)
    scores = compute_scores(repo_root=repo, head_sha="cur_sha")
    assert scores["internal_completion_pct"] == 0.0
    assert scores["agent_readiness_points"] == 0


def test_plain_readme_file_as_evidence_scores_zero(tmp_path: Path) -> None:
    (tmp_path / "README.md").write_text("# NetSense\n", encoding="utf-8")
    tracker = "### G0\n- [x] G0.1 | evidence: README.md\n"
    repo = _setup_repo(tmp_path, tracker)
    scores = compute_scores(repo_root=repo, head_sha="cur_sha")
    assert scores["work_packages"]["G0"]["verified"] == 0
    assert scores["work_packages"]["G0"]["unverified_reasons"]["G0.1"] == (
        "plain_file_not_accepted_as_evidence"
    )


def test_r1_criterion_specific_checks_gate_and_reject_generic_suite_file(tmp_path: Path) -> None:
    tracker = (
        "### R\n- [x] R1 | checks: R1.scorer\n"
        "### D\n"
        "- [x] D1 | evidence: docs/implementation/evidence/results/dashboard.json\n"
        "- [x] D2 | checks: D2.keyboard, D2.axe\n"
        "- [x] D3 | checks: D3.no_literals\n"
    )
    repo = _setup_repo(tmp_path, tracker)
    res_dir = repo / "docs" / "implementation" / "evidence" / "results"
    (res_dir / "dashboard.json").write_text(
        json.dumps({"status": "PASS", "exit_code": 0, "git_sha": "cur_sha"}), encoding="utf-8"
    )
    (res_dir / "checks.json").write_text(
        json.dumps(
            {
                "R1.scorer": {"passed": True, "git_sha": "cur_sha"},
                "D2.keyboard": {"passed": True, "git_sha": "cur_sha"},
                # D2.axe omitted -> D2 must fail
                "D3.no_literals": {"passed": True, "git_sha": "old_sha"},
            }
        ),
        encoding="utf-8",
    )
    scores = compute_scores(repo_root=repo, head_sha="cur_sha")
    assert scores["work_packages"]["R"]["verified"] == 1
    assert scores["work_packages"]["D"]["verified"] == 0
    assert scores["work_packages"]["D"]["unverified_reasons"]["D1"] == "missing_named_checks"
    assert scores["work_packages"]["D"]["unverified_reasons"]["D2"] == "missing_check:D2.axe"
    assert scores["work_packages"]["D"]["unverified_reasons"]["D3"] == "stale_sha:D3.no_literals"
