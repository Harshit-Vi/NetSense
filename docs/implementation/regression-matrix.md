# NetSense Regression Matrix

| Component | Check | Command | Expected | Last Observed Result | Date |
| :--- | :--- | :--- | :--- | :--- | :--- |
| Python | Lint | `.venv\Scripts\ruff.exe check analytics/src analytics/tests simulator` | 0 errors | `All checks passed!` | 2026-12-03 |
| Python | Unit & E2E scenarios | `.venv\Scripts\pytest.exe -c analytics/pyproject.toml analytics/tests` | All pass | `23 passed` (incl. `test_end_to_end.py`) | 2026-12-04 |
| Edge (`ingest-events`) | Schema & HTTP tests | `deno test --config supabase/functions/ingest-events/deno.json --allow-read supabase/functions/ingest-events/` | All pass | `7 passed, 0 failed` | 2026-12-03 |
| Edge (`evidence-copilot`) | Grounding, refusal & injection tests | `deno test --config supabase/functions/evidence-copilot/deno.json --allow-read supabase/functions/evidence-copilot/` | All pass | `6 passed, 0 failed` | 2026-12-04 |
| Dashboard | Typecheck, Vitest & build | `npm --prefix dashboard run typecheck && npm --prefix dashboard test && npm --prefix dashboard run build` | 0 errors, 4/4 pass | `tsc` clean, 4/4 Vitest pass, Vite built | 2026-12-04 |
| Android | JVM unit tests | `cd android; .\gradlew.bat test --no-daemon` | Build & tests pass | `BUILD SUCCESSFUL in 23s` | 2026-12-03 |
| PostgreSQL (Local) | RLS & purge check | `Get-Content -Raw supabase/scripts/verify_deployment_privacy.sql \| docker exec -i infra-postgres-1 psql -U postgres -d postgres -v ON_ERROR_STOP=1` | RLS `t` on 3 tables, 0 `anon` grants on `telemetry_events` | Passed (`pg_cron_installed = f` on local image) | 2026-12-03 |
| Analytics Sync | Live Supabase dry-run | `.venv\Scripts\python.exe -m rci.reporting.diagnostics --dry-run` | Connects & summarizes | `input_events: 0` (`200 OK`) | 2026-12-03 |
