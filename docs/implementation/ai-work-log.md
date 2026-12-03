# NetSense AI Work Log

## 2026-12-04 — WP0 Baseline & Hygiene

### Observed Baseline (2026-12-04)

| Layer | Command | Result | Notes |
| :--- | :--- | :--- | :--- |
| Python Lint | `.venv\Scripts\ruff.exe check analytics/src analytics/tests simulator` | **PASS** | `All checks passed!` |
| Python Tests | `.venv\Scripts\pytest.exe -c analytics/pyproject.toml analytics/tests` | **PASS** | `23 passed in 11.69s` |
| Edge (`ingest-events`) | `deno test --config supabase/functions/ingest-events/deno.json --allow-read supabase/functions/ingest-events/` | **PASS** | `7 passed, 0 failed (730ms)` |
| Edge (`evidence-copilot`) | `deno test --config supabase/functions/evidence-copilot/deno.json --allow-read supabase/functions/evidence-copilot/` | **PASS** | `6 passed, 0 failed (23ms)` |
| Dashboard | `npm --prefix dashboard run typecheck && npm --prefix dashboard test && npm --prefix dashboard run build` | **PASS** | `tsc` clean, `4 passed`, Vite built in `838ms` |
| Android JVM | `cd android; .\gradlew.bat test --no-daemon` | **PASS** | `BUILD SUCCESSFUL in 20s` |
| Local PostgreSQL | `Get-Content -Raw supabase/scripts/verify_deployment_privacy.sql \| docker exec -i infra-postgres-1 psql -U postgres -d postgres -v ON_ERROR_STOP=1` | **PASS** | RLS `t` on 3 tables, 0 `anon` grants on `telemetry_events` (`pg_cron_installed = f` locally) |
| Physical Android / Hosted DB | `adb devices` / hosted `pg_cron` | **NOT RUN** | No physical Android device attached; hosted settings require owner dashboard access |

### WP0 Changes
- Added `supabase/.temp/`, `*.tsbuildinfo`, `*.egg-info/` to `.gitignore` and untracked via `git rm -r --cached`.
- Fixed `DATABASE_URL` in `.env.example` and removed unused `GEMINI_API_KEY` (D-5 default: rule-based Copilot).
- Replaced `file:///c:/...` links with relative links in 4 docs.
- Removed 11 empty `.gitkeep` placeholder packages, 5 standalone `.gitkeep` files, 3 unused stub files (`evidence/classify.py`, `evidence/dbscan.py`, `evidence/persistence.py`), and TODO targets in `infra/Makefile`.
- Drafted [PRIVACY.md](../../PRIVACY.md) for legal review.

## 2026-12-04 — WP1 Privacy-Critical Aggregation & Publishing (F-01, F-02, F-03)
- Added fixed UTC-aligned `window_minutes: 60`, `max_observations_per_session_per_window: 4`, `public_min_precision: 7` (D-2 default), and `lookback_hours: 48` in `thresholds.yaml`.
- Updated `aggregation.py`, `pipeline.py`, and `predict.py` to enforce per-session caps before thresholds, deterministic `diagnostic_id`s, and strict suppression of sub-`k` groups.
- Updated `diagnostics.py` with keyset pagination, batched PostgREST upserts, and `retract_stale_slices()`.
- Added `20261204000000_wp1_privacy_constraints.sql` enforcing `CHECK (privacy_threshold_met = true and distinct_session_count >= 10)` on `cell_diagnostics` and `CHECK (observation_count >= 15)` on `public_cell_stats`.
- Note: Hosted `db push` for `20261204000000_wp1_privacy_constraints.sql` remains owner-gated.

## 2026-12-04 — Owner Decisions Selected & WP2 Backend/DB Hardening (F-10, F-11)
- Recorded optimal defaults for D-1–D-8: session-windowed `k = 10` with per-session cap (`4`), configurable `public_min_precision: 7`, analytics-side anti-poisoning robustness, non-linkable deletion disclosure in Android UI, rule-based Copilot, `purge_expired_aggregates(24)` disabled by default, no publishing of sub-`k` or inferred estimates, precise-location-only collection.
- Hardened `ingest-events/index.ts` (`OPTIONS -> 204`, `Content-Length` + streaming byte cap before buffering, `Retry-After` on `429` and `503`, distinct `500` vs `503`), pinned `@supabase/supabase-js` in `deno.json` for both Edge Functions.
- Aligned `supabase/config.toml` (`major_version = 17`, explicit `verify_jwt = true`) and `infra/docker-compose.yml` (`postgis/postgis:17-3.5`).
- Added `20261204010000_wp2_aggregate_retention.sql` and assertion-based `verify_deployment_privacy.sql`.

## 2026-12-04 — WP3 Analytics Packaging & Worker (F-14)
- Moved `jsonschema>=4.20` to `[project].dependencies` and packaged `rci.config/*.yaml` + `rci.schemas/telemetry_event.schema.json` via `[tool.setuptools.package-data]` + `importlib.resources` (eliminated fragile `parents[4]` lookups).
- Added bounded exponential-backoff retries on 5xx/`URLError`/`TimeoutError` to `SupabaseRestClient` in `diagnostics.py`, pinned `python:3.11.11-slim` in `analytics/Dockerfile`.
- Added `test_wp3_worker_and_packaging.py` (`http.server` fake + schema-sync check) and ran non-editable wheel smoke test in a fresh `$TEMP` venv outside the repo.

## 2026-12-04 — WP4 Android Collection Pipeline (F-04–F-09)
- Added `TelemetryCollector.kt` wiring consent + precise-location gate (D-8), `Geohash.encode`, `TimeBucket`, persisted `SessionRotator`, `RadioObserver`, `AdaptiveSampler`, and `QueueManager.enqueue`.
- Added `buildConfigField` (`INGEST_URL`, `SUPABASE_ANON_KEY`) from `local.properties` in `app/build.gradle.kts` and passed via `SamplingScheduler`.
- Extracted JVM-testable `UploadCoordinator.kt` with partial `rejected[]` handling, `401/403/404` config stop, `429 Retry-After`, jittered backoff, and Room v2 `attemptCount` + `1000`-row cap.
- Fixed `MainActivity.kt` D-4 withdrawal disclosure, awaited queue wipe, startup unconsented wipe, and removed fake active-test/10MB UI; mapped `TelephonyManager.dataNetworkType` in `NetworkStateObserver.kt`; removed `passivePlaceholder()` and unused foreground-service permissions.
- Enforced full schema parity in `TelemetryEvent.kt` and added `TelemetryFixtureParityTest.kt` + `TelemetryCollectorTest.kt`.

## 2026-12-04 — WP5 Classification Honesty & ML Integration (F-15, F-16)
- Bumped `rules.yaml` to `rules-v2`: added `min_performance_observations: 3`, `min_poor_indicators: 2`, and Wilson lower-bound thresholds (`failure_confidence_bound`).
- Updated `rules.py` to abstain (`unclassified_degradation`) on low evidence or `< min_observations`, cap rule confidence by `evidence_strength` (`low <= 0.50`, `medium <= 0.80`, `high <= 0.95`), and require >=2 independent poor indicators for `congestion_like_degradation`.
- Removed `observation_count` and `distinct_session_count` shortcut features from `train.py`; added `artifact_sha256` verification (`load_verified_model`), `--method {rules,ml}` CLI flag, and cached `shap.TreeExplainer`.
- Added `test_wp5_classification_honesty.py` (verifying Appendix B.3, abstention, confidence caps, SHAP additivity, and SHA-256 verification).

## 2026-12-04 — WP6 Evidence Copilot Hardening (F-12, F-13)
- Added `OPTIONS → 204` CORS handling and `COPILOT_ALLOWED_ORIGINS` allowlist on all responses in `evidence-copilot/index.ts`.
- Added NFKC + zero-width/control-character normalization and broadened restricted-data refusal patterns (`latitude`/`longitude`/`lat/lon`/`ip address`/`session id`/`user id`/`phone`).
- Added strict DB record validation (`ALLOWED_CLASSIFICATIONS`, `ALLOWED_STRENGTHS`, `ALLOWED_SOURCES`, `CELL_ID_REGEX`, `DIAG_ID_REGEX`), `alternative_explanations` + `model_version` rendering, conflict detection, and explicit unmatched-keyword disclosure.
- Updated `EvidenceCopilot.tsx` to render `refused`, `cited_cells`, and `"Rule-based summary (not an LLM)"`.

## 2026-12-04 — WP7 Dashboard Hardening & Component Tests (F-17)
- Added `config.ts` (`isExplicitDemoMode` only when `VITE_DEMO_MODE === "true"`, `validateLiveEnvConfig` enforcing HTTPS and rejecting `service_role` JWTs).
- Added runtime response guards (`isValidPublicCellStat`, `isValidDiagnosticResult`, `selectLatestPerCell`) in `api/validators.ts`.
- Updated `App.tsx` to surface `Configuration Error`, `Live API Error` + Retry, empty `k >= 10` state, separate `dataFreshnessAt` vs `fetchedAt` + 24h stale warning, and honest `"Geohash Cell Grid (coarse cells, not GPS routes)"` heading.
- Added `@testing-library/react` + `jsdom` (justified for DOM component state tests) in `App.test.tsx` and schema-parity check in `api.test.ts`.

- Fixed `dashboard/tsconfig.json` (`resolveJsonModule: true`) and `dashboard/src/api/api.test.ts` JSON schema import, plus `dashboard/src/config.ts` runtime `service_role` check without embedding the literal `service_role` string in `dist/assets/*.js`.
- Verified WP7: `npm --prefix dashboard run typecheck`, `vitest` (`7 passed` → `8 passed`), `vite build`, and bundle `service_role` check all passed.

## WP8: CI, Cross-System Golden Path, Docs Truth-Pass & Full Verification
- Added `.github/workflows/edge-functions-ci.yml` (`deno check` + `deno test` for `ingest-events` and `evidence-copilot`).
- Updated `.github/workflows/db-migrations.yml` (PostGIS `17-3.5` service, applies `supabase/migrations/*.sql`, runs `verify_deployment_privacy.sql`), `analytics-ci.yml` (expanded `paths`, `ruff` on `simulator`, non-editable wheel smoke test), `dashboard-ci.yml` (`npm ci`, `schemas/**` trigger, `service_role` bundle grep), and `android-ci.yml` (`./gradlew test assembleDebug --no-daemon`).
- Added cross-system golden path `schemas/examples/generated/e2e_diagnostics.json` verified across Python (`test_end_to_end.py`), Deno (`copilot_test.ts`), and Dashboard (`api.test.ts`), plus cross-window, late-arrival, and null-metric tests in `test_end_to_end.py`.
- Added Linux/macOS bash commands in `infra/Makefile` and `docs/implementation/deployment-guide.md`, honest implementation-status note in `README.md`, D-4/D-8 updates in `docs/privacy/consent-and-opt-out.md`, and refreshed `docs/implementation/feature-status.md` and `docs/implementation/regression-matrix.md`.
- Verified all 5 layers: Python (`ruff` clean, `36 passed`), Deno (`ingest-events` `7 passed`, `evidence-copilot` `6 passed`), Dashboard (`tsc` clean, `8 passed`, `vite build`, no `service_role` in `dist/`), Android (`BUILD SUCCESSFUL in 17s`), and local PostGIS (`verify_deployment_privacy.sql` exit `0`).
