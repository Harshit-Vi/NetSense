# NetSense Completion Roadmap

> Updated: 2026-12-04 | Plan baseline: `docs/implementation/AI-CODING-AGENT-PLAN.md` (v3.1)

## Completed Internal Work Packages (WP0–WP17)
- **WP0–WP8 (v2 baseline):** Repo hygiene, `k = 10` session threshold, Edge ingestion hardening, initial analytics, dashboard, and CI workflows.
- **WP10 (Verification debt):** Restored 4 named Copilot tests, directory-based Edge CI (`validate_test.ts` included), and `verify_privacy_behavior.sql`.
- **WP11 / WP11.A / WP11.B (Android loop & contract):** Wired `CollectionService` + pure-JVM `CollectionLoop` + `PlatformSources`, UTC-aligned `SessionRotator`, `nextAttemptAtMs` uploader deferral, `IWLAN -> unknown`, Room `exportSchema = true`, adaptive vs fixed-interval simulated baseline, and enum/fixture parity.
- **WP12 / WP12.A / WP12.B (Privacy, sync & observability):** Aborted empty/over-ceiling retractions, enforced `public_min_precision`, separated destructive cleanup migration + preflight script, added `analytics_runs` + `publish_analytics_run` atomic RPC, count-only observability, per-origin Copilot rate limit, copy-lint, and cross-system privacy matrix.
- **WP13 (ML & container):** Wired `--method ml` to `run_ml_diagnostic_pipeline`, added sigmoid probability calibration + CLI trainer, pinned `analytics/constraints.txt`, and added CI Docker build.
- **WP14 / WP14.A / WP14.B / WP15 / WP15.A / WP16 (RAG Evidence Copilot):** Added ADR `0001-rag-copilot.md`, `copilot_diagnostics_v` / `copilot_cell_stats_v` views, deterministic intent parser, pushed-down SQL retrieval, 40-case retrieval eval, freshness/staleness policy, `LlmClient` / `FakeLlmClient`, deterministic validators **a–h**, 60-case recorded eval (100% citation & numeric grounding), and `EvidenceCopilot.tsx` UI updates.
- **WP17 / WP17.A / WP17.B / WP17.C (Integration & contracts):** Added 10-category shared telemetry fixtures, `schemas/contract.lock.json`, `verify_contract_fixtures.sql`, and `golden_path_gate.py` (`S1`–`S10`) + `.github/workflows/golden-path.yml`.

## Remaining Owner-Gated Work (WP18)
1. **Android Hardware & Release:** Physical-device radio capture (`Gate G1`), `adb shell dumpsys batterystats` benchmark vs fixed-rate baseline, instrumentation tests, and owner-held release signing (`bundleRelease`).
2. **Hosted Supabase & Operations:** Owner-approved `supabase db push` (including `20261205000000_p3_connectivity_cell_levels.sql` and reviewing `preflight_destructive_cleanup.sql` first), Edge Function deploy (`ingest-events`, `evidence-copilot`, `cell-summaries`, `generate-report`), `pg_cron` retention/hourly analytics verification, gateway rate/log checks, and backup/restore drill.
3. **LLM Provider & Policy Ratification (`D-1`–`D-15`, `DEC-1`–`DEC-12`):** Select LLM provider/zero-retention terms (`D-9`), set `COPILOT_MODE=rag` + `LLM_API_KEY` + budget alerts (`D-11`), ratify `DEC-3` (keep `rsrq_median: null` unless migration approved), ratify privacy/consent disclosures (`D-1`–`D-4`, `D-10`), and complete legal/community review.
4. **Field ML Validation:** Collect labeled real-world field telemetry before enabling `--method ml` in production.

## Completed Execution Spec v3 Phases (P0–P9)
- **P1–P2 (Android Foundation & Data Quality):** `prod`/`demo` flavors, R8 minification, `values-hi/` localization, `CollectionStateStore`, `UploadStateMapper`, Activity Result API permissions, null-signal skip, `10s` drop debounce, `isOutOfService -> "unknown"`.
- **P3–P4 (Connectivity Levels & Cell-Summary API):** `connectivity_rules.yaml` (`conn-rules-v1`), `connectivity_levels.py`, `20261205000000_p3_connectivity_cell_levels.sql`, `schemas/connectivity_cell.schema.json`, `supabase/functions/cell-summaries/`.
- **P5–P6 (Android 3D Map, Insights, Inspector, Settings & Share):** `0003-android-3d-map.md`, `Geohash.decodeBounds`, `CellSummariesRepository` wholesale-replacement cache, Compose Canvas 2.5D isometric slab + 2D grid + TalkBack list map, `NavHost` across Monitor/Map/Insights/More, `SettingsStore`, `TelemetryInspectorHelper`, `AreaSummaryShareFormatter`.
- **P7–P9 (Community Reports, Dashboard & Cross-Cutting Gates):** `schemas/community_report.schema.json`, `supabase/functions/generate-report/`, `dashboard/src/` period/network filters, `i18n/dictionary.ts` (`en`/`hi`), `GlossaryAndReportBar` (glossary + CSV + print), `android-ci.yml` prod-no-fixtures + string-resource checks, and `test_p8_cross_cutting_gates.py`.
