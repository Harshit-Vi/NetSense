# NetSense Feature Status Tracker

> Last updated: 2026-12-04 | Branch: `main`  
> Status vocabulary: `Planned`, `In progress`, `Implemented`, `Tested`, `Integrated`, `Deployed`, `Blocked`, `Not applicable`.

## 1. Weighted Progress Summary (Section 12)

| Workstream | Weight | Score | Weighted | Current State Summary |
| :--- | :---: | :---: | :---: | :--- |
| Foundation, hygiene, privacy | 8% | 0.75 | 6.00% | `k = 10` enforced, `.env` git-ignored, privacy tests pass; hosted gateway log & legal review pending |
| Backend, ingestion, database | 12% | 0.75 | 9.00% | Migrations & Edge Functions deployed to `mclsqtozlkyhqgrbxolt`; E2E ingestion-to-DB test & `pg_cron` check pending |
| Analytics, statistics, AI | 15% | 0.75 | 11.25% | 21/21 pytest pass (rules, XGBoost+SHAP, Isolation Forest, DBSCAN, sync runner); worker container & field validation pending |
| Android app | 18% | 0.75 | 13.50% | Persistent ConsentStore, backoff uploader, accessible UI, & JVM unit tests pass; physical device & battery benchmark pending |
| Dashboard | 10% | 0.75 | 7.50% | Typecheck, 4/4 Vitest, & build pass; explicit demo/error/retry/freshness UI wired; live integration & hosting pending |
| Evidence copilot | 7% | 0.75 | 5.25% | Rule-based summary service hardened, deployed, & tested (6/6 adversarial/grounding tests); needs redeploy of updated function |
| Regression, security, field validation | 15% | 0.50 | 7.50% | E2E scenario suite (`test_end_to_end.py`) & regression matrix pass; physical-device battery benchmark & field pilot pending |
| Deployment and operations | 15% | 0.50 | 7.50% | Supabase deployed, `analytics/Dockerfile`, `runbook.md`, & `deployment-guide.md` ready; staging, dashboard hosting, signing, & restore drill pending |
| **Total** | **100%** | — | **67.50%** | **~32.50% remaining** (hardware battery benchmark, field ML labels, staging/prod hosting, signing, & restore drill) |

## 2. Feature-by-Feature Matrix

| Area | Feature | Status | Evidence / Notes |
| :--- | :--- | :--- | :--- |
| Privacy | Canonical `k = 10` threshold | Tested | Enforced in SQL RLS, `thresholds.yaml`, `k_anonymity.py`, `evidence-copilot` |
| Privacy | Retention purge (`90d` SQL function) | Deployed | Applied locally & to `mclsqtozlkyhqgrbxolt`; hosted `pg_cron` execution unverified |
| Ingestion | `ingest-events` Edge Function | Deployed | 7/7 Deno tests pass; deployed `v1` on `mclsqtozlkyhqgrbxolt` |
| Backend | Analytics-to-Supabase sync (`diagnostics.py`) | Tested | 2/2 unit tests + live `--dry-run` against `mclsqtozlkyhqgrbxolt` |
| Analytics | Deterministic rules + XGBoost + SHAP | Tested | Synthetic-only validation (`test_classification.py`); no field labels yet |
| Analytics | Isolation Forest + DBSCAN + sparse estimate | Tested | `test_anomaly.py`, `test_spatial.py` pass |
| Android | Privacy transforms (`Geohash`, `TimeBucket`, `SessionRotator`) | Tested | JVM unit tests pass (`gradlew test`) |
| Android | Consent persistence, backoff uploader & UI | Tested | `ConsentStore`, `BatchUploader`, `MainActivity`, & JVM tests pass (`gradlew test`) |
| Android | Physical device radio + `batterystats` benchmark | Blocked | No physical Android device attached (`adb devices` empty) |
| Dashboard | Explicit demo/error/retry/freshness & API tests | Tested | `tsc`, 4/4 Vitest (`api.test.ts`), and `vite build` pass; no silent demo fallback |
| Copilot | `evidence-copilot` (rule-based summary) | Tested | 6/6 Deno tests (refusal, injection, grounding, caution); updated code ready to redeploy |
| Operations | Staging isolation, runbook, backup/restore test | Planned | Tracked in `docs/implementation/completion-roadmap.md` |
