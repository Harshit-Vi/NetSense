# NetSense Regression Matrix

| Component | Check | Command (Linux/macOS / Windows PowerShell) | Expected | Last Observed Result | Date |
| :--- | :--- | :--- | :--- | :--- | :--- |
| Python | Lint | `ruff check analytics/src analytics/tests analytics/scripts simulator` | 0 errors | `All checks passed!` | 2026-12-04 |
| Python | Unit, ML, privacy, contract & golden-path (`S1`–`S10`) | `pytest -c analytics/pyproject.toml analytics/tests` | All pass | `49 passed in 15.80s` | 2026-12-04 |
| Edge (`ingest-events`) | Schema & HTTP tests (directory run) | `cd supabase/functions/ingest-events && deno test --allow-env --allow-read --allow-net=127.0.0.1` | All pass | `7 passed, 0 failed (624ms)` (`http_test.ts`: 1, `validate_test.ts`: 6) | 2026-12-04 |
| Edge (`evidence-copilot`) | Rule-based, RAG retrieval (`40`), freshness, validators **a–h** & recorded eval (`60`) | `cd supabase/functions/evidence-copilot && deno test --allow-env --allow-read` | All pass | `16 passed, 0 failed (179ms)` (`copilot_test.ts`: 11, `rag_eval_test.ts`: 5) | 2026-12-04 |
| Dashboard | Typecheck, Vitest, build & bundle check | `npm --prefix dashboard run typecheck && npm --prefix dashboard test && npm --prefix dashboard run build` | 0 errors, 9/9 pass, no `service_role` | `tsc` clean, `9 passed` (`api.test.ts` 5, `App.test.tsx` 4), `DASHBOARD_FINAL_OK` | 2026-12-04 |
| Android | JVM unit tests (`CollectionLoop`, baseline, `Wp11RedTests`, contract parity) | `cd android && ./gradlew test --no-daemon` / `cd android; .\gradlew.bat test --no-daemon` | Build & tests pass | `BUILD SUCCESSFUL in 17s` (`testDebugUnitTest` & `testReleaseUnitTest`) | 2026-12-04 |
| PostgreSQL (Local) | RLS, behavior & contract fixture checks | `psql -f verify_deployment_privacy.sql`, `verify_privacy_behavior.sql`, `verify_contract_fixtures.sql` | Exit 0 | `NOT RUN` (Docker Desktop daemon stopped locally; wired in `db-migrations.yml` & `golden-path.yml`) | 2026-12-04 |
