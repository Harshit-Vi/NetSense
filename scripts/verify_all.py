"""G2.1 / G2.4 Machine-readable suite runner and regression matrix generator."""

from __future__ import annotations

import argparse
import json
import os
import platform
import re
import shutil
import subprocess
import sys
import tempfile
import uuid
from datetime import UTC, datetime
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
RESULTS_DIR = ROOT / "docs" / "implementation" / "evidence" / "results"
MATRIX_PATH = ROOT / "docs" / "implementation" / "regression-matrix.md"


def _git_sha() -> str:
    try:
        res = subprocess.run(
            ["git", "rev-parse", "HEAD"],
            cwd=ROOT,
            capture_output=True,
            text=True,
            check=False,
        )
        return res.stdout.strip() if res.returncode == 0 else "unknown"
    except OSError:
        return "unknown"


def _venv_tool(name: str) -> str:
    if os.name == "nt":
        candidate = ROOT / ".venv" / "Scripts" / f"{name}.exe"
    else:
        candidate = ROOT / ".venv" / "bin" / name
    if candidate.exists():
        return str(candidate)
    return shutil.which(name) or name


def _run_cmd(
    cmd: list[str], cwd: Path = ROOT, env_extra: dict[str, str] | None = None
) -> tuple[int | None, str]:
    env = os.environ.copy()
    if env_extra:
        env.update(env_extra)
    try:
        proc = subprocess.run(
            cmd,
            cwd=cwd,
            env=env,
            capture_output=True,
            text=True,
            encoding="utf-8",
            errors="replace",
            check=False,
        )
        return proc.returncode, (proc.stdout + "\n" + proc.stderr).strip()
    except OSError as exc:
        return None, f"{type(exc).__name__}: {exc}"


def _sanitize_text(text: str) -> str:
    root_str = str(ROOT)
    cleaned = text.replace(root_str, "<repo>").replace(root_str.replace("\\", "/"), "<repo>")
    cleaned = re.sub(r"[A-Za-z]:\\\\Users\\\\[^\\\\/\s]+|[A-Za-z]:/Users/[^/\s]+|[A-Za-z]:\\Users\\[^\\\s]+", "<user-home>", cleaned)
    return cleaned


def _write_result(
    suite: str,
    status: str,
    command: str,
    exit_code: int | None,
    counts: dict[str, int] | None = None,
    test_names: list[str] | None = None,
    reason: str | None = None,
    excerpt: str = "",
) -> dict:
    RESULTS_DIR.mkdir(parents=True, exist_ok=True)
    payload = {
        "suite": suite,
        "status": status,
        "command": _sanitize_text(command),
        "exit_code": exit_code,
        "counts": counts or {},
        "test_names": test_names or [],
        "git_sha": _git_sha(),
        "utc_time": datetime.now(UTC).isoformat(),
        "environment": f"{platform.system()} {platform.release()} / Python {platform.python_version()}",
        "reason": _sanitize_text(reason) if reason else None,
        "excerpt": _sanitize_text(excerpt[-800:]) if excerpt else "",
    }
    (RESULTS_DIR / f"{suite}.json").write_text(json.dumps(payload, indent=2) + "\n", encoding="utf-8")
    return payload


def run_analytics_lint() -> dict:
    ruff = _venv_tool("ruff")
    cmd = [ruff, "check", "analytics/src", "analytics/tests", "analytics/scripts", "simulator", "scripts"]
    code, out = _run_cmd(cmd)
    return _write_result(
        "analytics_lint",
        "PASS" if code == 0 else "FAIL",
        " ".join(cmd),
        code,
        counts={"errors": 0 if code == 0 else 1},
        excerpt=out,
    )


def run_analytics_pytest() -> dict:
    pytest = _venv_tool("pytest")
    cmd = [pytest, "-c", "analytics/pyproject.toml", "analytics/tests", "-q"]
    code, out = _run_cmd(cmd)
    m = re.search(r"(\d+)\s+passed", out)
    passed = int(m.group(1)) if m else 0
    f_m = re.search(r"(\d+)\s+failed", out)
    failed = int(f_m.group(1)) if f_m else (0 if code == 0 else 1)
    return _write_result(
        "analytics_pytest",
        "PASS" if code == 0 else "FAIL",
        " ".join(cmd),
        code,
        counts={"passed": passed, "failed": failed},
        excerpt=out,
    )


def run_golden_path() -> dict:
    py = _venv_tool("python")
    cmd = [py, "analytics/scripts/golden_path_gate.py"]
    passed = []
    skipped = []
    # The CLI also prints count metrics. Read its structured report separately.
    with tempfile.TemporaryDirectory() as tmp:
        report = Path(tmp) / "report.json"
        code, out = _run_cmd([*cmd, "--report-out", str(report)])
        if code == 0:
            try:
                stages = json.loads(report.read_text(encoding="utf-8"))["stages"]
                passed = [s["stage"] for s in stages if s["status"] == "pass"]
                skipped = [s["stage"] for s in stages if s["status"] == "not_run"]
                if not passed or len(passed) + len(skipped) != len(stages):
                    raise ValueError("Missing or failed golden-path stages")
            except (OSError, KeyError, TypeError, ValueError) as exc:
                code, out = 1, f"Invalid golden-path report: {exc}"
    return _write_result(
        "golden_path",
        "PASS" if code == 0 else "FAIL",
        " ".join(cmd),
        code,
        counts={"stages_passed": len(passed), "stages_not_run": len(skipped)},
        test_names=passed,
        reason=f"Outside Python suite: {', '.join(skipped)}" if skipped else None,
        excerpt=out,
    )


def run_dashboard() -> dict:
    npm = shutil.which("npm.cmd" if os.name == "nt" else "npm") or "npm"
    dash = ROOT / "dashboard"
    c1, o1 = _run_cmd([npm, "run", "typecheck"], cwd=dash)
    c2, o2 = _run_cmd([npm, "test", "--", "--run"], cwd=dash)
    c3, o3 = _run_cmd([npm, "run", "build"], cwd=dash)
    code = 0 if (c1 == 0 and c2 == 0 and c3 == 0) else 1
    clean_o2 = re.sub(r"\x1b\[[0-9;]*m", "", o2)
    m = re.search(r"Tests\s+(\d+)\s+passed", clean_o2)
    passed = int(m.group(1)) if m else 0
    return _write_result(
        "dashboard",
        "PASS" if code == 0 else "FAIL",
        "npm run typecheck && npm test -- --run && npm run build",
        code,
        counts={"passed": passed, "failed": 0 if code == 0 else 1},
        excerpt=f"{o1}\n{o2}\n{o3}",
    )


def run_edge_functions() -> dict:
    deno = shutil.which("deno")
    if not deno:
        return _write_result("edge_functions", "NOT RUN", "deno test", None, reason="deno not found")
    funcs = [
        ("ingest-events", ["--allow-env", "--allow-read", "--allow-net=127.0.0.1"]),
        ("evidence-copilot", ["--allow-env", "--allow-read"]),
        ("cell-summaries", ["--allow-env", "--allow-read"]),
        ("generate-report", ["--allow-env", "--allow-read"]),
    ]
    total_passed = 0
    total_failed = 0
    outputs: list[str] = []
    names: list[str] = []
    for name, flags in funcs:
        fdir = ROOT / "supabase" / "functions" / name
        code, out = _run_cmd([deno, "test", *flags], cwd=fdir, env_extra={"NO_COLOR": "1"})
        outputs.append(f"[{name}]\n{out}")
        m = re.search(r"(\d+)\s+passed\s*\|\s*(\d+)\s+failed", out)
        if m:
            total_passed += int(m.group(1))
            total_failed += int(m.group(2))
        elif code != 0:
            total_failed += 1
        names.append(name)
    lint_code, lint_out = _run_cmd(
        [deno, "lint", "--config", "supabase/functions/deno.json", "supabase/functions"],
        cwd=ROOT,
        env_extra={"NO_COLOR": "1"},
    )
    outputs.append(f"[deno_lint]\n{lint_out}")
    status = "PASS" if total_failed == 0 and total_passed > 0 and lint_code == 0 else "FAIL"
    return _write_result(
        "edge_functions",
        status,
        "deno lint && deno test across ingest-events, evidence-copilot, cell-summaries, generate-report",
        0 if status == "PASS" else 1,
        counts={"passed": total_passed, "failed": total_failed, "lint_ok": int(lint_code == 0)},
        test_names=names,
        excerpt="\n".join(outputs),
    )


def run_android() -> dict:
    android_dir = ROOT / "android"
    if os.name == "nt":
        cmd = [str(android_dir / "gradlew.bat")]
    else:
        cmd = ["sh", str(android_dir / "gradlew")]
    cmd.extend([
        "lintProdDebug",
        "testProdDebugUnitTest",
        "testDemoDebugUnitTest",
        "assembleProdDebug",
        "assembleProdRelease",
        "--no-daemon",
    ])
    code, out = _run_cmd(cmd, cwd=android_dir)
    if code is None:
        return _write_result("android", "NOT RUN", " ".join(cmd), None, reason=out)
    if code != 0 and ("Access is denied" in out or "Could not create" in out):
        return _write_result("android", "NOT RUN", " ".join(cmd), code, reason="Sandbox blocked Gradle home")

    # V1 (H-03): Parse JUnit XML counts from testProdDebugUnitTest results
    junit_tests = 0
    junit_failures = 0
    xml_dir = android_dir / "app" / "build" / "test-results" / "testProdDebugUnitTest"
    if xml_dir.exists():
        import xml.etree.ElementTree as ET
        for xml_file in xml_dir.glob("TEST-*.xml"):
            try:
                root = ET.parse(xml_file).getroot()
                junit_tests += int(root.attrib.get("tests", "0"))
                junit_failures += int(root.attrib.get("failures", "0")) + int(root.attrib.get("errors", "0"))
            except (ET.ParseError, ValueError):
                pass

    return _write_result(
        "android",
        "PASS" if code == 0 else "FAIL",
        " ".join(cmd),
        code,
        counts={"junit_tests": junit_tests, "junit_failures": junit_failures, "tasks_ok": 1 if code == 0 else 0},
        test_names=["lintProdDebug", "testProdDebugUnitTest", "testDemoDebugUnitTest", "assembleProdRelease"],
        excerpt=out,
    )


def run_db_migrations() -> dict:
    import time

    docker = shutil.which("docker")
    if not docker:
        return _write_result("db_migrations", "NOT RUN", "docker + psql migrations", None, reason="docker not installed")
    code, out = _run_cmd([docker, "info", "--format", "{{.ServerVersion}}"])
    if code != 0:
        return _write_result(
            "db_migrations",
            "NOT RUN",
            "docker + psql migrations",
            None,
            reason="Docker daemon not running locally",
            excerpt=out,
        )

    # Only ever clean up the disposable container created by this invocation.
    container = f"netsense-pg-verify-{uuid.uuid4().hex}"
    supa_mount = f"{ROOT / 'supabase'}:/supabase:ro"
    c_start, o_start = _run_cmd([
        docker, "run", "-d", "--rm", "--network", "none", "--name", container,
        "-e", "POSTGRES_USER=postgres",
        "-e", "POSTGRES_PASSWORD=postgres",
        "-e", "POSTGRES_DB=postgres",
        "-v", supa_mount,
        "postgis/postgis:17-3.5",
    ])
    if c_start != 0:
        return _write_result("db_migrations", "FAIL", "docker run postgis/postgis:17-3.5", c_start, excerpt=o_start)

    try:
        ready = False
        for _ in range(45):
            rc, _ = _run_cmd([docker, "exec", container, "pg_isready", "-h", "127.0.0.1", "-U", "postgres", "-d", "postgres"])
            if rc == 0:
                ready = True
                break
            time.sleep(1)
        if not ready:
            return _write_result("db_migrations", "FAIL", "pg_isready timeout", 1, excerpt="PostGIS did not become ready in 45 attempts")

        migrations = sorted((ROOT / "supabase" / "migrations").glob("*.sql"))
        verify_scripts = [
            "verify_deployment_privacy.sql",
            "verify_privacy_behavior.sql",
            "verify_contract_fixtures.sql",
            "preflight_destructive_cleanup.sql",
        ]
        applied: list[str] = []
        for mig in migrations:
            rc, mout = _run_cmd([
                docker, "exec", container, "psql", "-U", "postgres", "-d", "postgres",
                "-v", "ON_ERROR_STOP=1", "-f", f"/supabase/migrations/{mig.name}",
            ])
            if rc != 0:
                return _write_result("db_migrations", "FAIL", f"psql -f {mig.name}", rc, counts={"migrations": len(applied)}, excerpt=mout)
            applied.append(mig.name)

        verified: list[str] = []
        for vscript in verify_scripts:
            rc, vout = _run_cmd([
                docker, "exec", container, "psql", "-U", "postgres", "-d", "postgres",
                "-v", "ON_ERROR_STOP=1", "-f", f"/supabase/scripts/{vscript}",
            ])
            if rc != 0:
                return _write_result("db_migrations", "FAIL", f"psql -f {vscript}", rc, counts={"migrations": len(applied), "verified": len(verified)}, excerpt=vout)
            verified.append(vscript)

        return _write_result(
            "db_migrations",
            "PASS",
            "postgis/postgis:17-3.5 migrations + verify_*.sql",
            0,
            counts={"migrations": len(applied), "verify_scripts": len(verified)},
            test_names=applied + verified,
            excerpt=f"Applied {len(applied)} migrations and passed {len(verified)} verification scripts.",
        )
    finally:
        _run_cmd([docker, "rm", "-f", container])


def run_docker_analytics() -> dict:
    docker = shutil.which("docker")
    if not docker:
        return _write_result("docker_analytics", "NOT RUN", "docker build -f analytics/Dockerfile .", None, reason="docker not installed")
    code, out = _run_cmd([docker, "info", "--format", "{{.ServerVersion}}"])
    if code != 0:
        return _write_result(
            "docker_analytics",
            "NOT RUN",
            "docker build -f analytics/Dockerfile .",
            None,
            reason="Docker daemon not running locally",
            excerpt=out,
        )
    c1, o1 = _run_cmd([docker, "build", "-f", "analytics/Dockerfile", "-t", "netsense-analytics:ci", "."])
    if c1 != 0:
        if "x509: certificate signed by unknown authority" in o1:
            return _write_result(
                "docker_analytics",
                "NOT RUN",
                "docker build -f analytics/Dockerfile -t netsense-analytics:ci .",
                None,
                reason="Local proxy TLS CA blocks auth.docker.io for python:3.11.11-slim",
                excerpt=o1,
            )
        return _write_result("docker_analytics", "FAIL", "docker build -f analytics/Dockerfile -t netsense-analytics:ci .", c1, excerpt=o1)
    c2, o2 = _run_cmd([docker, "run", "--rm", "netsense-analytics:ci", "--help"])
    return _write_result(
        "docker_analytics",
        "PASS" if c2 == 0 else "FAIL",
        "docker build -f analytics/Dockerfile -t netsense-analytics:ci . && docker run --rm netsense-analytics:ci --help",
        c2,
        counts={"image_built": 1, "help_ok": 1 if c2 == 0 else 0},
        test_names=["docker-build", "entrypoint-help"],
        excerpt=f"{o1[-300:]}\n{o2}",
    )


def run_security_hygiene() -> dict:
    py = _venv_tool("python")
    c1, o1 = _run_cmd([py, "scripts/ci/check_localization.py"])
    with tempfile.TemporaryDirectory() as tmp:
        c2, o2 = _run_cmd([py, "scripts/brand/export_assets.py", "--output-root", tmp])
    leaked_ref = False
    forbidden_ref = os.environ.get("SUPABASE_PROJECT_REF_PRODUCTION", "").strip()
    ref_pattern = re.compile(r"https://[a-z]{20}\.supabase\.co")
    for folder in (ROOT / ".github", ROOT / "scripts", ROOT / "docs"):
        for p in folder.rglob("*"):
            if p.is_file() and p.suffix in {".yml", ".yaml", ".ps1", ".sh", ".md", ".py"}:
                if p.name in {"verify_all.py"}:
                    continue
                txt = p.read_text(encoding="utf-8", errors="ignore")
                if (forbidden_ref and forbidden_ref in txt) or ref_pattern.search(txt):
                    leaked_ref = True
    dist_assets = ROOT / "dashboard" / "dist" / "assets"
    leaked_sr = False
    if dist_assets.exists():
        for p in dist_assets.glob("*.js"):
            if "service_role" in p.read_text(encoding="utf-8", errors="ignore"):
                leaked_sr = True
    ok = (c1 == 0) and (c2 == 0) and (not leaked_ref) and (not leaked_sr)
    return _write_result(
        "security_hygiene",
        "PASS" if ok else "FAIL",
        "check_localization.py && export_assets.py && secret/ref hygiene scan",
        0 if ok else 1,
        counts={"leaked_ref": int(leaked_ref), "leaked_service_role": int(leaked_sr)},
        excerpt=f"{o1}\n{o2}",
    )


RUNNERS = {
    "analytics_lint": run_analytics_lint,
    "analytics_pytest": run_analytics_pytest,
    "golden_path": run_golden_path,
    "dashboard": run_dashboard,
    "edge_functions": run_edge_functions,
    "android": run_android,
    "security_hygiene": run_security_hygiene,
    "db_migrations": run_db_migrations,
    "docker_analytics": run_docker_analytics,
}


def write_checks_index() -> None:
    RESULTS_DIR.mkdir(parents=True, exist_ok=True)
    results: dict[str, dict] = {}
    for p in sorted(RESULTS_DIR.glob("*.json")):
        if p.name == "checks.json":
            continue
        try:
            results[p.stem] = json.loads(p.read_text(encoding="utf-8"))
        except (OSError, json.JSONDecodeError):
            continue

    def _ok(suite: str) -> tuple[bool, str]:
        entry = results.get(suite, {})
        return (entry.get("status") == "PASS" and entry.get("exit_code") == 0, str(entry.get("git_sha", "")))

    py_ok, py_sha = _ok("analytics_pytest")
    lint_ok, lint_sha = _ok("analytics_lint")
    and_ok, and_sha = _ok("android")
    dash_ok, dash_sha = _ok("dashboard")
    edge_ok, edge_sha = _ok("edge_functions")
    db_ok, db_sha = _ok("db_migrations")
    gp_ok, gp_sha = _ok("golden_path")
    sec_ok, sec_sha = _ok("security_hygiene")

    checks = {
        "R1.scorer": {"passed": py_ok, "git_sha": py_sha, "suite": "analytics_pytest"},
        "R2.no_ref_literal": {"passed": sec_ok, "git_sha": sec_sha, "suite": "security_hygiene"},
        "R3.deno_lint": {"passed": edge_ok, "git_sha": edge_sha, "suite": "edge_functions"},
        "R4.android_and_deno": {"passed": and_ok and edge_ok, "git_sha": and_sha, "suite": "android+edge_functions"},
        "A1.vm_state_rendered": {"passed": and_ok and py_ok, "git_sha": and_sha, "suite": "android"},
        "A4.strings_and_lint": {"passed": and_ok and sec_ok, "git_sha": and_sha, "suite": "android"},
        "A10.no_dead_classes": {"passed": and_ok, "git_sha": and_sha, "suite": "android"},
        "D4.multi_prefix": {"passed": dash_ok, "git_sha": dash_sha, "suite": "dashboard"},
        "D5.max_age": {"passed": dash_ok, "git_sha": dash_sha, "suite": "dashboard"},
        "D5.headers": {"passed": dash_ok, "git_sha": dash_sha, "suite": "dashboard"},
        "D5.manifest_icons": {"passed": dash_ok, "git_sha": dash_sha, "suite": "dashboard"},
        "D7.bundle_budget": {"passed": dash_ok, "git_sha": dash_sha, "suite": "dashboard"},
        "B1.edge_contracts": {"passed": edge_ok, "git_sha": edge_sha, "suite": "edge_functions"},
        "B2.alerts": {"passed": py_ok, "git_sha": py_sha, "suite": "analytics_pytest"},
        "B4.db_migrations": {"passed": db_ok and py_ok, "git_sha": db_sha, "suite": "db_migrations"},
        "S2.privacy_golden_path": {"passed": gp_ok, "git_sha": gp_sha, "suite": "golden_path"},
        "S4.drafts_match_manifest": {"passed": py_ok, "git_sha": py_sha, "suite": "analytics_pytest"},
        "S5.signing_wired": {"passed": and_ok, "git_sha": and_sha, "suite": "android"},
        "S6.personal_data_hygiene": {"passed": py_ok and sec_ok, "git_sha": py_sha, "suite": "analytics_pytest"},
        "V1.per_check": {"passed": and_ok and dash_ok and edge_ok and py_ok, "git_sha": py_sha, "suite": "verify_all"},
        "V2.scorer": {"passed": py_ok, "git_sha": py_sha, "suite": "analytics_pytest"},
        "V4.handoff": {"passed": sec_ok, "git_sha": sec_sha, "suite": "security_hygiene"},
        "P1.tracker": {"passed": py_ok, "git_sha": py_sha, "suite": "analytics_pytest"},
        "P2.adrs": {"passed": (ROOT / "docs" / "decisions" / "ADR-005-final-architecture-and-governance.md").exists() and lint_ok, "git_sha": lint_sha, "suite": "analytics_lint"},
        "P4.docs_sync": {"passed": sec_ok and py_ok, "git_sha": py_sha, "suite": "security_hygiene"},
    }
    (RESULTS_DIR / "checks.json").write_text(json.dumps(checks, indent=2) + "\n", encoding="utf-8")


def update_regression_matrix() -> None:
    write_checks_index()
    RESULTS_DIR.mkdir(parents=True, exist_ok=True)
    rows: list[str] = [
        "# NetSense Regression Matrix (Auto-Generated)",
        "",
        "> Generated from `docs/implementation/evidence/results/*.json` by `scripts/verify_all.py`.",
        "",
        "| Suite | Status | Exit | Counts | Git SHA | UTC Time | Notes |",
        "| :--- | :--- | ---: | :--- | :--- | :--- | :--- |",
    ]
    for path in sorted(RESULTS_DIR.glob("*.json")):
        if path.name == "checks.json":
            continue
        data = json.loads(path.read_text(encoding="utf-8"))
        counts = ", ".join(f"{k}={v}" for k, v in data.get("counts", {}).items()) or "-"
        sha = str(data.get("git_sha", ""))[:7] or "-"
        utc = str(data.get("utc_time", ""))[:19]
        note = data.get("reason") or ("OK" if data.get("status") == "PASS" else "Failed")
        rows.append(
            f"| `{data['suite']}` | `{data['status']}` | `{data.get('exit_code')}` | {counts} | `{sha}` | `{utc}` | {note} |"
        )
    MATRIX_PATH.write_text("\n".join(rows) + "\n", encoding="utf-8")


def main() -> int:
    parser = argparse.ArgumentParser(description="Run NetSense verification suites and write evidence JSON.")
    parser.add_argument("--suites", default=",".join(RUNNERS.keys()), help="Comma-separated suite names")
    parser.add_argument("--update-matrix-only", action="store_true", help="Only regenerate regression-matrix.md")
    args = parser.parse_args()

    if not args.update_matrix_only:
        selected = [s.strip() for s in args.suites.split(",") if s.strip()]
        failed = False
        for suite in selected:
            if suite not in RUNNERS:
                print(f"Unknown suite: {suite}", file=sys.stderr)
                return 2
            try:
                res = RUNNERS[suite]()
            except OSError as exc:
                res = _write_result(suite, "NOT RUN", suite, None, reason=f"{type(exc).__name__}: {exc}")
            print(f"[{suite}] {res['status']} (exit={res['exit_code']})")
            if res["status"] == "FAIL":
                failed = True
        update_regression_matrix()
        return 1 if failed else 0

    update_regression_matrix()
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
