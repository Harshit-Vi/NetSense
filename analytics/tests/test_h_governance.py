"""Tests for H1-H3 and B1 governance, toolchain parity, and output sanitization."""

from __future__ import annotations

import re
from pathlib import Path

import yaml

ROOT = Path(__file__).resolve().parents[2]


def test_android_gradle_matches_readme_matrix() -> None:
    wrapper = (ROOT / "android" / "gradle" / "wrapper" / "gradle-wrapper.properties").read_text(
        encoding="utf-8"
    )
    root_build = (ROOT / "android" / "build.gradle.kts").read_text(encoding="utf-8")
    app_build = (ROOT / "android" / "app" / "build.gradle.kts").read_text(encoding="utf-8")
    readme = (ROOT / "android" / "README.md").read_text(encoding="utf-8")

    assert "gradle-8.7-bin.zip" in wrapper
    assert 'id("com.android.application") version "8.5.2"' in root_build
    assert 'id("org.jetbrains.kotlin.android") version "1.9.25"' in root_build
    assert 'id("com.google.devtools.ksp") version "1.9.25-1.0.20"' in root_build
    assert "androidx.room:room-runtime:2.6.1" in app_build
    assert "androidx.navigation:navigation-compose:2.8.1" in app_build
    assert "androidx.work:work-runtime-ktx:2.9.1" in app_build
    assert "kotlinx-serialization-json:1.6.3" in app_build
    assert "androidx.appcompat:appcompat:1.7.0" in app_build
    assert "8.5.2" in readme and "8.7" in readme and "2.6.1" in readme


def test_dashboard_ci_uses_node_22_or_higher() -> None:
    for wf_name in ("dashboard-ci.yml", "golden-path.yml"):
        text = (ROOT / ".github" / "workflows" / wf_name).read_text(encoding="utf-8")
        versions = [int(m) for m in re.findall(r"node-version:\s*['\"]?(\d+)['\"]?", text)]
        assert versions and all(v >= 22 for v in versions), f"{wf_name} must use Node >= 22"


def test_required_workflows_have_unique_job_ids_and_no_pr_paths() -> None:
    required = [
        "analytics-ci.yml",
        "dashboard-ci.yml",
        "edge-functions-ci.yml",
        "android-ci.yml",
        "db-migrations.yml",
        "golden-path.yml",
        "security-scan.yml",
    ]
    seen_jobs: set[str] = set()
    for wf_name in required:
        wf_path = ROOT / ".github" / "workflows" / wf_name
        data = yaml.safe_load(wf_path.read_text(encoding="utf-8"))
        on_block = data.get("on", data.get(True, {}))
        if isinstance(on_block, dict) and "pull_request" in on_block:
            pr_val = on_block["pull_request"]
            assert not (isinstance(pr_val, dict) and "paths" in pr_val), (
                f"{wf_name} must not filter pull_request with paths:"
            )
        for job_id in data["jobs"]:
            assert job_id not in seen_jobs, f"Duplicate job id {job_id} in {wf_name}"
            seen_jobs.add(job_id)


def test_evidence_results_contain_no_personal_windows_paths() -> None:
    evidence_dir = ROOT / "docs" / "implementation" / "evidence"
    for p in evidence_dir.rglob("*"):
        if not p.is_file():
            continue
        raw = p.read_text(encoding="utf-8", errors="ignore")
        assert not re.search(r"[A-Za-z]:[/\\]Users[/\\]", raw), f"Personal path leaked in {p.name}"


def test_android_viewmodels_instantiated_and_main_activity_concise() -> None:
    src_root = ROOT / "android" / "app" / "src" / "main" / "java" / "com" / "netsense" / "rci"
    main_act = (src_root / "MainActivity.kt").read_text(encoding="utf-8")
    assert len(main_act.splitlines()) <= 150, "MainActivity.kt must be <= 150 lines"
    all_kt = "\n".join(p.read_text(encoding="utf-8") for p in src_root.rglob("*.kt"))
    for vm in (
        "MonitorViewModel",
        "MapViewModel",
        "InsightsViewModel",
        "SettingsViewModel",
        "InspectorViewModel",
    ):
        assert f"vmProvider[{vm}::class.java]" in main_act or f"{vm}::class.java" in all_kt, (
            f"{vm} must be instantiated via ViewModelProvider"
        )
    assert "val _mapState" not in main_act and "val _queued" not in main_act, (
        "MainActivity must not observe ViewModel state into unused variables"
    )
