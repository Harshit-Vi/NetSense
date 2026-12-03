# NetSense Regression Matrix

| Component | Check | Command (Linux/macOS / Windows PowerShell) | Expected | Last Observed Result | Date |
| :--- | :--- | :--- | :--- | :--- | :--- |
| Python | Lint | `ruff check analytics/src analytics/tests simulator` / `.venv\Scripts\ruff.exe check analytics/src analytics/tests simulator` | 0 errors | `All checks passed!` | 2026-12-04 |
| Python | Unit, packaging & E2E scenarios | `pytest -c analytics/pyproject.toml analytics/tests` / `.venv\Scripts\pytest.exe -c analytics/pyproject.toml analytics/tests` | All pass | `36 passed in 12.39s` | 2026-12-04 |
| Edge (`ingest-events`) | Schema & HTTP tests | `deno test --config supabase/functions/ingest-events/deno.json --allow-env --allow-read --allow-net=127.0.0.1 supabase/functions/ingest-events/` | All pass | `7 passed, 0 failed (736ms)` | 2026-12-04 |
| Edge (`evidence-copilot`) | Grounding, refusal, injection & golden fixture | `deno test --config supabase/functions/evidence-copilot/deno.json --allow-env --allow-read supabase/functions/evidence-copilot/` | All pass | `6 passed, 0 failed (31ms)` | 2026-12-04 |
| Dashboard | Typecheck, Vitest, build & bundle check | `npm --prefix dashboard run typecheck && npm --prefix dashboard test && npm --prefix dashboard run build` | 0 errors, 8/8 pass, no `service_role` in `dist/` | `tsc` clean, 8/8 Vitest pass, Vite built (`DASHBOARD_VERIFIED_OK`) | 2026-12-04 |
| Android | JVM unit tests | `cd android && ./gradlew test --no-daemon` / `cd android; .\gradlew.bat test --no-daemon` | Build & tests pass | `BUILD SUCCESSFUL in 17s` (`testDebugUnitTest` & `testReleaseUnitTest`) | 2026-12-04 |
| PostgreSQL (Local) | RLS, constraints & purge check | `docker exec -i infra-postgres-1 psql -U postgres -d postgres -v ON_ERROR_STOP=1 < supabase/scripts/verify_deployment_privacy.sql` | Exit 0 (`DO` assertion block passes) | Exit 0 (`DO`) | 2026-12-04 |
