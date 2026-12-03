# NetSense Feature Status Tracker

> Last updated: 2026-12-04 | Branch: `main`  
> Status vocabulary: `Planned`, `In progress`, `Implemented`, `Tested`, `Integrated`, `Deployed`, `Blocked`, `Not applicable`.

## 1. Evidence-Based Readiness Summary (WP0–WP8 Complete, WP9 Owner-Gated)

| Workstream | Status | Local Verification | Remaining / Owner-Gated (WP9) |
| :--- | :--- | :--- | :--- |
| Foundation, hygiene, privacy (`WP0`, `WP1`) | Tested | `PRIVACY.md`, `k = 10` session counting (`max 4 obs/session/window`), `7->6->5` geohash rollup, DB `CHECK` constraints, `ruff` + `pytest` | Owner legal/community review & hosted gateway log verification |
| Backend, ingestion, database (`WP2`) | Tested | `ingest-events` (`7/7` Deno tests), `pg_cron` retention migration (`20261204010000`), `verify_deployment_privacy.sql` passes on local PostGIS | Owner-approved `supabase db push` & `functions deploy` + hosted `pg_cron` check |
| Analytics, packaging, ML honesty (`WP3`, `WP5`) | Tested | Non-editable wheel smoke test, `analytics/Dockerfile`, `rules-v2` abstention/calibration, leakage-free `train.py` + SHA-256 verification, `36/36` pytest | Field-labeled real-world ML validation & live worker schedule |
| Android telemetry pipeline (`WP4`) | Tested | `ConsentStore.commit()`, persisted `SessionRotator`, Room v2 `attemptCount` + 1000-row cap, `BatchUploader`, `NetworkStateObserver`, JVM tests | Physical-device radio capture, `batterystats` benchmark, release signing |
| Evidence copilot (`WP6`) | Tested | Deterministic rule-based summary, `OPTIONS -> 204`, NFKC/zero-width refusal, DB record sanitization, golden E2E fixture (`6/6` Deno tests) | Owner-approved redeploy of updated Edge Function |
| Dashboard (`WP7`) | Tested | Explicit `VITE_DEMO_MODE=true`, `service_role` guard, runtime row validators, `CellMap` honest banner, `tsc` + `8/8` Vitest + `vite build` | Production static hosting, live hosted E2E smoke test, interactive tile map (future) |
| CI & cross-system integration (`WP8`) | Tested | 5 GitHub Actions workflows (`edge-functions-ci.yml`, `db-migrations.yml` w/ PostGIS 17, `analytics-ci.yml`, `dashboard-ci.yml`, `android-ci.yml`), golden E2E fixture | GitHub Actions remote runner execution on push |

## 2. Feature-by-Feature Matrix

| Area | Feature | Status | Evidence / Notes |
| :--- | :--- | :--- | :--- |
| Privacy | Canonical `k = 10` session threshold & `max_obs = 4` | Tested | `thresholds.yaml`, `aggregation.py`, DB `CHECK` constraints, `evidence-copilot` |
| Privacy | Geohash `7 -> 6 -> 5` rollup & zero sparse-cell publication | Tested | `aggregation.py`, `diagnostics.py`, `test_wp1_privacy_aggregation.py` |
| Privacy | Retention purge (`90d` telemetry, `24m` aggregates) | Tested | `20261204010000_wp2_aggregate_retention.sql` (`purge_expired_aggregates`), `data-retention.md` |
| Ingestion | `ingest-events` Edge Function | Tested | `7/7` Deno tests (`http_test.ts` + `validate_test.ts`); ready for owner-approved redeploy |
| Analytics | Packaging & worker (`Dockerfile`, retry/backoff) | Tested | Non-editable wheel test + `test_wp3_worker_and_packaging.py` |
| Analytics | Honest `rules-v2`, leakage-free ML & SHA-256 check | Tested | `test_wp5_classification_honesty.py`, `36/36` pytest; synthetic-only until field pilot |
| Android | Consent, `ACCESS_FINE_LOCATION` gate, Room v2, uploader | Tested | JVM unit tests (`gradlew test`) |
| Android | Physical device radio + `batterystats` benchmark | Blocked | Owner-gated (WP9): no physical Android device attached |
| Dashboard | Explicit demo/live mode, validators, tests & bundle check | Tested | `tsc`, `8/8` Vitest (`api.test.ts`, `App.test.tsx`), `vite build`, no `service_role` in `dist/` |
| Dashboard | Interactive geographic tile map & RAG/LLM copilot | Planned | Currently cell cards/table + deterministic rule-based copilot; documented in `README.md` |
| Copilot | `evidence-copilot` (rule-based summary) | Tested | `6/6` Deno tests incl. golden `e2e_diagnostics.json`; ready for owner-approved redeploy |
| Operations | CI workflows & cross-system golden path | Tested | `.github/workflows/*.yml`, `schemas/examples/generated/e2e_diagnostics.json`, `infra/Makefile` |
