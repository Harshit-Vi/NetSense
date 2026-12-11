# NetSense Regression Matrix (Auto-Generated)

> Generated from `docs/implementation/evidence/results/*.json` by `scripts/verify_all.py`.

| Suite | Status | Exit | Counts | Git SHA | UTC Time | Notes |
| :--- | :--- | ---: | :--- | :--- | :--- | :--- |
| `analytics_lint` | `PASS` | `0` | errors=0 | `b0831ff` | `2026-12-11T09:10:26` | OK |
| `analytics_pytest` | `PASS` | `0` | passed=81, failed=0 | `b0831ff` | `2026-12-11T09:10:45` | OK |
| `android` | `PASS` | `0` | junit_tests=46, junit_failures=0, tasks_ok=1 | `b0831ff` | `2026-12-11T09:11:29` | OK |
| `dashboard` | `PASS` | `0` | passed=14, failed=0 | `b0831ff` | `2026-12-11T09:11:01` | OK |
| `db_migrations` | `PASS` | `0` | migrations=11, verify_scripts=4 | `b0831ff` | `2026-12-11T09:11:40` | OK |
| `docker_analytics` | `NOT RUN` | `None` | - | `b0831ff` | `2026-12-11T09:11:42` | Local proxy TLS CA blocks auth.docker.io for python:3.11.11-slim |
| `edge_functions` | `PASS` | `0` | passed=29, failed=0 | `b0831ff` | `2026-12-11T09:11:05` | OK |
| `golden_path` | `PASS` | `0` | stages_passed=14 | `b0831ff` | `2026-12-11T09:10:47` | OK |
| `security_hygiene` | `PASS` | `0` | leaked_ref=0, leaked_service_role=0 | `b0831ff` | `2026-12-11T09:11:30` | OK |
