# NetSense v2 feature checklist

Use this file to resume work on `development/netsense-v2`. A checked box records an implemented capability or completed audit action within the stated scope. It does not imply field validation. Open items distinguish **Partial** code from **Missing** functionality, **Verify** evidence gaps and **Decision** items. The [roadmap](DEVELOPMENT_ROADMAP.md) defines phase acceptance. See [status](PROJECT_STATUS.md) for the exact tested revision, local results and risk IDs.

## Phase 1 · Audit and foundations

- [x] Inspect instructions, branch, tracked modules, ignored configuration boundaries, dependencies, historical reports, CI and release scripts.
- [x] Trace the [data path](ARCHITECTURE.md) from Android to ingestion, storage, analytics, clients, exports and retention. Compare against the seven-phase brief.
- [x] Establish root documentation and link it from the README. Keep existing architecture decisions, policies and dated evidence.
- [x] Separate skipped integration stages from Python checks, validate diagnostic and level payload structure, and test truthful counting and missing reports.
- [x] Isolate test asset output, disposable PostGIS instances and Docker build inputs. Ignore local release signing material. Bind the local database to loopback.
- [x] Compare installed dependencies to declared versions. Restore the dashboard lockfile installation and record Python differences.
- [x] Run local suites and capture failures, reruns, limitations and hardware requirements in the [verification record](PROJECT_STATUS.md).
- [ ] **Decision** · Wait for explicit direction before starting Phase 2. No deployment or push is part of the baseline.

## Phase 2 · Monitoring and local data

- [x] `CollectionService`, notification stop action, consent default off, pause and permission gates, platform listeners and timed collection.
- [x] LTE RSRP/RSSI/RSSNR and NR SS-RSRP/SS-SINR extraction on supported APIs, nullable values, technology mapping and loss/transition events.
- [x] On-device geohash, quarter-hour UTC buckets, rotating sessions and strict Kotlin event construction.
- [x] Room queue, bounded FIFO, WorkManager periodic and manual upload, retry/backoff and opt-out paths.
- [ ] **Partial A1** · Unify service and UI state, reconcile actual lifecycle, bound location waits, reject stale fixes and close callback resources.
- [ ] **Partial A2** · Serialize priority and timer work. Enforce sample and Burst budgets at collection time. Add privacy-preserving stationary/moving adaptation and measure recovery.
- [ ] **Partial A3** · Distinguish radio technology from default data transport. Verify multi-SIM behavior, unsupported APIs, metric units, missing readings and intentional radio-off conditions.
- [ ] **Missing A3** · Version nullable RSRQ and band end to end. Populate only a reviewed operator category. Keep identifiers and raw GPS out of every payload.
- [ ] **Partial A4** · Replace upload-dependent seven-day expiry with configurable 24-hour default local retention. Test Room migration, offline expiry, deletion, queue capacity and reboot.
- [ ] **Partial A5** · Cover manual and delayed cancellation, consent changes during in-flight work, charging requirements, rejection indexes and acknowledgement counts. Prevent false success.
- [ ] **Partial A6** · Separate synthetic debug events from real ingestion for every build type. Prove opt-out prevents new collection and dispatch.
- [ ] **Verify** · Physical SIM runs, field availability, foreground-service restrictions, Doze, loss/recovery, repeated permission changes, paired energy and fixed-rate quality baseline. Keep active probes off unless separately authorized and bounded.

## Phase 3 · Mobile UI and personal activity

- [x] Compose Material 3, existing bottom navigation, disclosure, monitoring controls, Insights area sharing, settings and queue inspection.
- [x] Existing tokens, vector marks, launcher assets, app window day/night resources and a map detail bottom sheet.
- [ ] **Partial U1** · Adopt [design guidance](DESIGN_SYSTEM.md), map-first navigation and explicit light/dark Compose schemes. Keep every existing action reachable.
- [ ] **Missing** · Activity, Profile, separate local history, journey controls, playback of coarse observations and expiry-aware deletion. Keep journeys private.
- [ ] **Partial U1** · Centralize state and restoration. Complete reviewed localization, semantic labels, error recovery, large fonts, accessible touch targets, adaptive layouts and reduced motion.
- [ ] **Verify** · Compose navigation and restoration tests, screenshot matrix, human TalkBack and brand review. Demonstrate offline use without enabling sharing.

## Phase 4 · Geographic mapping

- [x] Regional cell queries, replacement cache, demo fixtures, mixed-precision bounds, projected Canvas cells, hit testing, 2D alternative, list and details.
- [x] Four existing public level labels. Rules specify 4G defaults and evidence gates.
- [ ] **Decision M1** · Review [ADR 0003](docs/decisions/0003-android-3d-map.md) against the new terrain requirement. Record provider, licensing, attribution, storage and memory budgets before adopting a renderer.
- [ ] **Missing** · Real terrain, elevation, roads, buildings, local live-location follow, free pan/zoom/tilt/rotation and removable offline regional packs.
- [ ] **Partial M2** · Correct filter-scoped caching and paging across network/operator slices. Test expiry, incomplete downloads, suppression and stale fallback.
- [ ] **Missing M3** · Define verified no-service evidence, expiry and retraction. Add black only after schema, storage, analytics, fixtures, API and both clients agree. Preserve grey for insufficient evidence.
- [ ] **Verify** · Device GPU, memory, battery, alignment and offline cold start. Check outbound requests for location disclosure and tracker traffic.

## Phase 5 · Crowdsourcing and peer exchange

- [x] Central schema-checked ingestion, bounded requests, server-side deduplication, protected aggregation, publication RPC, RLS and public summaries.
- [ ] **Partial B1** · Separate monitoring and contribution consent. Add provenance and reviewed contribution limits. Test public thresholds independently of privileged writers.
- [ ] **Partial B2** · Address process-local rate limits, metadata lifetime, cross-origin configuration, upstream errors and incomplete result sets.
- [ ] **Missing** · Separate peer permission, discovery, authenticated pairing, encrypted offline exchange, eligibility and provenance checks, conflict handling, replay protection and withdrawal.
- [ ] **Verify** · Two physical peers, disconnect/resume, malicious or expired inputs and overlap. No raw events or fabricated contributor counts. Confirm denial and deletion under every permission combination.

## Phase 6 · AI/ML and network intelligence

- [x] Deterministic `rules-v2`, evidence and alternatives, configurable thresholds, synthetic scenarios and rule-versus-ML evaluation code.
- [x] Classifier training and inference, model metadata, calibration, SHAP utilities, anomaly detection, clustering and sparse estimate helpers.
- [x] Rule-based copilot with optional retrieval/client path, recorded evaluation cases and citation checks.
- [ ] **Partial D1** · Validate model output provenance across clients. Document when an input is observed and the conclusion remains predictive. Review training/serving compatibility and trusted artifact handling.
- [ ] **Missing** · Independent field labels, terrain features, prospective dead-zone prediction, route optimization and stronger-signal recommendations with privacy-preserving local position.
- [ ] **Partial** · Validate congestion-like classifications with alternative explanations and independent evidence. Do not attribute cause to a tower from handset measurements.
- [ ] **Verify** · Geographic and temporal holdouts, leakage checks, subgroup errors, calibration, abstention, routing and location benefit, drift and rollback. Preserve a measured baseline for each proposed model.

## Phase 7 · Telecom platform, research and release

- [x] Dashboard summary panels, filters, freshness indicators, explicit demo mode, CSV/print controls, trend and report handlers, OpenAPI draft and operational scripts.
- [x] Local CI-equivalent checks, production build paths, signing hooks, deployment templates, alerts, retention functions and policy drafts.
- [ ] **Partial W1** · Correct period-specific reporting, pagination, per-slice identity, partial failure handling, cross-origin access, complete offline startup and export provenance.
- [ ] **Partial B1/B2** · Review analyst access, suppression, differential disclosure, gateway logs, protected service credentials and purge execution. Add denial tests at every release boundary.
- [ ] **Missing** · Governed telecom workflows and roles, approved aggregate research datasets, release review, versioned reproducible research access and consumer support policy.
- [ ] **Verify O1** · Real API performance, reliability objectives, dependency governance, alert delivery, backup and recovery, staging rollback, privacy review and field pilot. Validate an explicitly authorized signed artifact.
- [ ] **Decision** · External releases, schedules, paid services, repository pushes and deployments require approval. Document what was approved and tested before changing status.
