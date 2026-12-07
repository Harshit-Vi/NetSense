# NetSense Regression Matrix

> Last updated: 2026-12-07 | Commands shown for Bash (Linux/macOS) and Windows PowerShell.

| Component | Check | Bash / PowerShell Command | Last Observed Result | Date |
| :--- | :--- | :--- | :--- | :--- |
| Python | Lint (`ruff`) | `ruff check analytics/src analytics/tests analytics/scripts simulator` / `.venv\Scripts\ruff.exe check analytics/src analytics/tests analytics/scripts simulator` | `All checks passed!` | 2026-12-07 |
| Python | Full analytics suite (`pytest`) | `pytest -c analytics/pyproject.toml analytics/tests -q` / `.venv\Scripts\pytest.exe -c analytics/pyproject.toml analytics/tests -q` | `61 passed` | 2026-12-07 |
| Golden Path | End-to-end fixture gate (`S1`–`S13`) | `python analytics/scripts/golden_path_gate.py` / `.venv\Scripts\python.exe analytics/scripts/golden_path_gate.py` | Exit `0` (`S3`,`S4`,`S7`,`S8` double-backed) | 2026-12-07 |
| Edge Functions | All 4 functions (`NO_COLOR=1`) | `for d in ingest-events evidence-copilot cell-summaries generate-report; do (cd supabase/functions/$d && NO_COLOR=1 deno test --allow-env --allow-read --allow-net=127.0.0.1); done` | `ingest-events`: `7 passed`; `evidence-copilot`: `16 passed`; `cell-summaries`: `3 passed`; `generate-report`: `2 passed` | 2026-12-07 |
| Dashboard | Typecheck, Vitest & Vite build | `npm --prefix dashboard run typecheck && npm --prefix dashboard test -- --run && npm --prefix dashboard run build` | `tsc` clean, `12 passed`, `vite build` clean | 2026-12-07 |
| Android | Unit tests & `prodRelease` R8 | `cd android && ./gradlew testProdDebugUnitTest testDemoDebugUnitTest assembleProdDebug assembleProdRelease --no-daemon` / `cd android; .\gradlew.bat testProdDebugUnitTest testDemoDebugUnitTest assembleProdDebug assembleProdRelease --no-daemon` | `BUILD SUCCESSFUL` | 2026-12-07 |
| Local PostGIS | Migrations & 4 verify SQL scripts | `for s in verify_deployment_privacy verify_privacy_behavior verify_contract_fixtures; do psql -v ON_ERROR_STOP=1 -f supabase/scripts/$s.sql; done` | `NOT RUN` (local Docker proxy TLS CA blocks `python:3.11.11-slim`; `supabase db push` local stack applied 10 migrations) | 2026-12-07 |
