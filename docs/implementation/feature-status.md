# NetSense Feature Status Tracker

> Last updated: 2026-12-04 | Branch: `main`  
> Rubric (§7): Workstream score = acceptance criteria with observed evidence ÷ total criteria. Owner-gated / unverified criteria score 0.  
> Status vocabulary (§7.1): `Not started`, `In progress`, `Implemented, unverified`, `Tested, not integrated`, `Integrated, pending validation`, `Complete`.

## 1. Weighted Progress Summary (§7 Rubric)

| Workstream | Weight | Score | Weighted | Evidence & Remaining Owner-Gated Items (WP18) |
| :--- | :---: | :---: | :---: | :--- |
| Foundation, hygiene, privacy | 8% | 0.90 | 7.20% | `k = 10` session counting, UTC-aligned `SessionRotator`, `public_min_precision` enforced, copy-lint & privacy matrix pass; owner legal review & D-1–D-4/D-6 ratification pending |
| Backend, ingestion, database | 12% | 0.85 | 10.20% | `ingest-events` (`7/7` Deno tests), per-origin Copilot rate limit, `analytics_runs` + `publish_analytics_run` atomic RPC, `verify_privacy_behavior.sql` + `verify_contract_fixtures.sql` in CI; local DB stopped (Docker Desktop off) & hosted deploy owner-gated |
| Analytics, statistics, AI | 15% | 0.85 | 12.75% | `--method ml` wired to `run_ml_diagnostic_pipeline`, sigmoid calibration, SHA-256 verification, retraction safety (`min_events_for_retraction`, `max_retract_fraction`), pinned `constraints.txt`; real-world field ML validation owner-gated |
| Android app | 18% | 0.80 | 14.40% | `CollectionService` (`foregroundServiceType="location"`), pure-JVM `CollectionLoop`, `PlatformSources`, `nextAttemptAtMs` backoff, `IWLAN -> unknown`, Room `exportSchema=true`, adaptive vs baseline simulated harness (`28` JVM tests); physical device & `batterystats` owner-gated |
| Dashboard | 10% | 0.85 | 8.50% | `typecheck`, `9/9` Vitest (incl. XSS/RAG badge/fallback/refusal), `vite build`, zero `service_role` in `dist/`; production static hosting & interactive tile map pending |
| Evidence Copilot (incl. RAG) | 7% | 0.90 | 6.30% | `copilot_diagnostics_v` / `copilot_cell_stats_v` SQL retrieval, deterministic intent parser, `FakeLlmClient`, validators **a–h** + privacy scan, `40/40` retrieval eval, `60/60` recorded RAG eval (`100%` citation & numeric grounding); live provider contract & D-9–D-13 owner-gated |
| Regression, security, field validation | 15% | 0.80 | 12.00% | `golden_path_gate.py` (`S1`–`S10`), `golden-path.yml`, 10-category shared contract fixtures, `contract.lock.json`, cross-system privacy & failure injection; live CI runner & field pilot pending |
| Deployment and operations | 15% | 0.55 | 8.25% | `analytics/Dockerfile` pinned + CI build, `deployment-guide.md`, `0001-rag-copilot.md`, bash + PowerShell parity; hosted Supabase deploy, `pg_cron`, release signing & backup/restore drill owner-gated |
| **Total** | **100%** | — | **79.60%** | **Internal WP10–WP17 engineering complete; ~20.40% owner-gated (WP18)** |

## 2. Feature Implementation, Testing & Integration Matrix (§7.1)

| Feature | Implemented | Tested (Automated) | Integrated (Production Caller) | External / Owner-Gated (WP18) | Status |
| :--- | :---: | :--- | :--- | :--- | :--- |
| Android Collection Loop (`CollectionService`, `CollectionLoop`) | Yes | Yes (`CollectionLoopAndBaselineTest`, `Wp11RedTests`) | Yes (`MainActivity` -> `CollectionService` -> `TelemetryCollector`) | Physical device radio & `batterystats` benchmark | Integrated, pending validation |
| Adaptive Sampling & Baseline Comparison | Yes | Yes (`CollectionLoopAndBaselineTest`) | Yes (`CollectionLoop` consumes `SamplingDecision`, resets hourly quota) | Physical device battery profiling | Integrated, pending validation |
| UTC-Aligned Session Rotation & Uploader Backoff | Yes | Yes (`PrivacyTransformsTest`, `Wp11RedTests`) | Yes (`CollectionService`, `BatchUploader` -> `UploadCoordinator`) | Live upload against hosted Supabase | Integrated, pending validation |
| Canonical 10-Category Telemetry Contract | Yes | Yes (`test_wp17_contract_and_golden`, `validate_test`, `TelemetryFixtureParityTest`) | Yes (shared `schemas/examples/` + `contract.lock.json`) | CI PostgreSQL execution of `verify_contract_fixtures.sql` | Complete (local) |
| Retraction Safety, `public_min_precision` & Atomic Sync | Yes | Yes (`test_wp12_privacy_and_sync`) | Yes (`diagnostics.py` -> `publish_analytics_run`) | Live worker schedule & destructive cleanup approval | Integrated, pending validation |
| Calibrated ML Pipeline (`--method ml`) | Yes | Yes (`test_wp13_ml_and_container`) | Yes (`diagnostics.main` -> `sync_diagnostics` -> `run_ml_diagnostic_pipeline`) | Field-labeled real-world dataset | Integrated, pending validation |
| Structured SQL RAG Retrieval & Freshness (`WP14/14.A/14.B`) | Yes | Yes (`rag_eval_test.ts`: 40 retrieval cases, 100% filter/empty) | Yes (`defaultFetchDiagnostics` -> `copilot_diagnostics_v`) | Hosted view verification | Integrated, pending validation |
| Grounded RAG Generation & Guardrails (`WP15/15.A/16`) | Yes | Yes (`rag_eval_test.ts`: validators **a–h**, 60 recorded cases 100% citation/numeric) | Yes (`runCopilotPipeline` behind `COPILOT_MODE`, `EvidenceCopilot.tsx`) | Owner LLM provider contract (`D-9`), secret & budget (`D-11`) | Integrated, pending validation |
| Unified Golden-Path Gate (`S1`–`S10`) | Yes | Yes (`test_golden_path_gate_s1_to_s10`) | Yes (`golden_path_gate.py` + `golden-path.yml`) | Remote GitHub Actions execution | Complete (local) |

## 3. Owner Decisions Pending Ratification (§5)
- `D-1`–`D-4`, `D-6`–`D-8`, `D-9`–`D-15`: Implemented behind configuration defaults; awaiting explicit owner sign-off (`D-5` resolved to implement RAG behind `COPILOT_MODE=rule_based`).

## 4. Antigravity Execution Spec v3 Phases (P0–P9) Status (§16 Vocabulary)

> Last updated: 2026-12-05 | Vocabulary: `Implemented`, `Tested`, `Integrated`, `Device-verified`, `Deployed`, `Owner-reported`

| Phase / Feature | Implemented | Tested (Automated) | Integrated | Device-verified / Deployed | Status |
| :--- | :---: | :--- | :---: | :---: | :--- |
| **P1**: Android Foundation, Flavors (`prod`/`demo`), Compose & R8 | Yes | Yes (`StateMachinesAndFlavorTest`) | Yes (`MainActivity`, `CollectionService`) | Gate G1 / Release signing pending | Integrated |
| **P2**: Android Data Quality (`null` signal skip, `10s` drop debounce) | Yes | Yes (`DataQualityAndDebounceTest`) | Yes (`TelemetryCollector`, `CollectionLoop`) | Gate G1 physical radio pending | Integrated |
| **P3**: Analytics Connectivity Levels (`conn-rules-v1`, `connectivity_cell_levels`) | Yes | Yes (`test_p3_connectivity_levels.py`) | Yes (`diagnostics.py` -> `upsert_connectivity_levels`) | Hosted DB migration & `pg_cron` pending | Integrated |
| **P4**: Cell-Summary Public API (`cell-summaries`, `connectivity_cell.schema.json`) | Yes | Yes (`cell_summaries_test.ts`, `test_p4_cell_summary_contract.py`) | Yes (`CellSummariesRepository`, `dashboard/src/types.ts`) | Hosted Edge deploy pending | Integrated |
| **P5**: Interactive 2.5D/2D Connectivity Map (`0003-android-3d-map.md`) | Yes | Yes (`MapTransformAndCacheTest`, `PrivacyTransformsTest`) | Yes (`ConnectivityMapScreen` in `MainActivity` NavHost) | Physical device UI & TalkBack check pending | Integrated |
| **P6**: Android Insights, Inspector, Contribution, Settings & Share (`RPT-03`) | Yes | Yes (`InsightsSettingsAndShareTest`) | Yes (`NavHost` + `SamplingScheduler` constraints) | Physical device E2E pending | Integrated |
| **P7**: Deterministic Community Reports (`generate-report`) & Dashboard (`DASH-10`–`31`, `RPT-02`) | Yes | Yes (`report_test.ts`, `App.test.tsx`) | Yes (`App.tsx`, `FilterBar`, `GlossaryAndReportBar`) | Hosted Edge & static web deploy pending | Integrated |
| **P8–P9**: Cross-Cutting Gates (`XC-01`–`XC-08`) & CI Guardrails | Yes | Yes (`test_p8_cross_cutting_gates.py`, `android-ci.yml`, `edge-functions-ci.yml`) | Yes (`contract.lock.json` 4 schemas) | Remote CI & Docker DB run pending | Tested |
