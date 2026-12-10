"""Tests for H0.3 resilient verify_all runner (never aborts on PermissionError/OSError)."""

from __future__ import annotations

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
