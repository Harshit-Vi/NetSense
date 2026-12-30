"""Tests for H0.3 resilient verify_all runner (never aborts on PermissionError/OSError)."""

from __future__ import annotations

import json
import sys
from pathlib import Path
from unittest.mock import patch

ROOT = Path(__file__).resolve().parents[2]
if str(ROOT) not in sys.path:
    sys.path.insert(0, str(ROOT))

from scripts import verify_all  # noqa: E402


def test_run_cmd_handles_permission_error_without_aborting(tmp_path: Path) -> None:
    with patch.object(verify_all, "RESULTS_DIR", tmp_path / "results"):
        with patch("scripts.verify_all.subprocess.run", side_effect=PermissionError("chmod -x")):
            res = verify_all.run_android()
            assert res["status"] == "NOT RUN"
            assert res["exit_code"] is None
            assert "PermissionError" in (res["reason"] or "")
            assert (tmp_path / "results" / "android.json").exists()


def test_golden_path_index_excludes_unexecuted_checks(tmp_path: Path) -> None:
    def fake_gate(cmd: list[str]) -> tuple[int, str]:
        stages = [
            {"stage": "S1-SIMULATOR", "status": "pass"},
            {"stage": "S4-DB", "status": "not_run"},
        ]
        Path(cmd[-1]).write_text(json.dumps({"stages": stages}), encoding="utf-8")
        return 0, "metrics"

    with patch.object(verify_all, "RESULTS_DIR", tmp_path):
        with patch.object(verify_all, "_run_cmd", side_effect=fake_gate):
            result = verify_all.run_golden_path()
        assert result["status"] == "PASS"
        assert result["counts"] == {"stages_passed": 1, "stages_not_run": 1}
        assert result["test_names"] == ["S1-SIMULATOR"]
        with patch.object(verify_all, "_run_cmd", return_value=(0, "")):
            assert verify_all.run_golden_path()["status"] == "FAIL"


def test_db_start_failure_never_removes_existing_container(tmp_path: Path) -> None:
    with patch.object(verify_all, "RESULTS_DIR", tmp_path):
        with patch.object(verify_all.shutil, "which", return_value="docker"):
            with patch.object(verify_all, "_run_cmd", side_effect=[(0, "ok"), (1, "busy")]) as run:
                assert verify_all.run_db_migrations()["status"] == "FAIL"
    commands = [call.args[0] for call in run.call_args_list]
    assert [cmd[1] for cmd in commands] == ["info", "run"]
    assert commands[1][commands[1].index("--network") + 1] == "none"
