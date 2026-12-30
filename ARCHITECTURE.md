# NetSense v2 architecture

This is the implementation at `89489a3` on `development/netsense-v2`, with the Phase 1 tooling changes described in [Project status](PROJECT_STATUS.md). The [roadmap](DEVELOPMENT_ROADMAP.md) covers future capabilities. The existing [decision records](docs/decisions/README.md) explain earlier choices.

## Where time and data change

A handset can react to a service transition while monitoring is active. Publication is a separate batch process. The map can lag by a collection interval, an offline period, a WorkManager delay and an analytics run. The production refresh schedule is disabled in [the workflow](.github/workflows/analytics-scheduled.yml). Never describe the public layer as live GPS or a continuous stream.

```mermaid
flowchart TD
    A[Consent and runtime permissions] --> B[User-started location foreground service]
    B --> C[Radio callbacks and timed location fixes]
    C --> D[Geohash 7, UTC quarter-hour, rotating session]
    D --> E[(Private Room upload queue)]
    E --> F[WorkManager and UploadCoordinator]
    F --> G[ingest-events and schema checks]
    G --> H[(Private telemetry_events)]
    H --> I[Privileged Python worker]
    I --> J[Cap, roll up, suppress and classify]
    J --> K[Publication RPC]
    K --> L[(Stats, diagnostics, levels and history)]
    L --> M[Public RLS queries and views]
    M --> N[cell-summaries]
    M --> O[generate-report and evidence-copilot]
    N --> P[Android regional cache and map]
    M --> Q[React dashboard]
    N --> Q
    O --> Q
```

### 1. Android edge

Paths below are relative to [the Kotlin source root](android/app/src/main/java/com/netsense/rci). Build settings are in [app Gradle](android/app/build.gradle.kts) and the [manifest](android/app/src/main/AndroidManifest.xml).

| Responsibility | Implementation and boundary |
| --- | --- |
| UI and control | `MainActivity`, `di/AppContainer` and five ViewModels. Compose navigation opens Monitor, Map, Insights or More. `MainActivityController` handles permissions, consent, pause, withdrawal and work state. Settings and consent live in preferences. |
| Lifetime | `CollectionService` is an unexported location foreground service. Start requires consent and precise permission. The controller also gates phone state and, on API 33+, notifications. There is a persistent notification, stop action and sticky restart path. Worker scheduling does not start observation. |
| Radio and position | `PlatformSources` listens via `TelephonyCallback` on API 31+ or `PhoneStateListener` on older versions. `RadioObserver` extracts LTE and NR on API 29+. `NetworkStateObserver` maps the active transport. A fix comes from the current provider on API 30+ or a last-known location below 30. Missing fix skips the event. |
| Sampling | `CollectionLoop` reads cached signal on a timer. Service loss and transitions also request priority samples. `ml/AdaptiveSampler` uses ten recent radio snapshots, battery, charge and power saver. Defaults in `SamplingPolicy.kt` are Normal 300 s, Watch 60 s, Burst 15 s for a nominal 120 s, Recovery 120 s and Saver 900 s. Priority budget is 12/hour with a 10 s drop debounce. The 60/hour sampler setting changes cadence but does not stop writes. There is no motion input. |
| Sanitization | `TelemetryCollector` checks consent, permission and signal validity, suppresses intentional radio-off losses and skips Wi-Fi signal samples. Raw location is used in memory for `Geohash.encode`. `TimeBucket` floors to 15-minute UTC boundaries. `SessionRotator` creates a random pseudonym aligned to the UTC hour. No hardware identifier is needed. |
| Offline | `AppOfflineDatabase` in `storage/QueueManager.kt` is Room v2 with migration 1→2. One `queued_telemetry` table stores event UUID, serialized payload, local creation time and attempts. FIFO cap 1,000 rows. Expiry is seven days when purge runs in the eligible upload path. Acknowledgement deletes rows. This cannot serve as a personal history database. |
| Delivery | `SamplingScheduler` creates 15-minute periodic work with network and optional charging constraints, plus manual work. `BatchUploader` and `UploadCoordinator` check consent, pause and configuration, send up to 100 events and handle duplicates, permanent rejections, retry delays and five-attempt eviction. Recheck cancellation and malformed acknowledgements before field use. |

`BuildConfig` takes the ingestion URL and public client key from ignored `android/local.properties`. The map derives its base URL from ingestion configuration. The prod provider has no bundled area fixtures. The demo provider returns labeled synthetic cells. A debug-only test-event action writes a synthetic passive sample to the ordinary queue. Keep debug and demo builds disconnected from real ingestion until that path has a separate destination or a tested block. The manifest disables app backup and the network config blocks cleartext.

### 2. Ingestion and contracts

[Telemetry](schemas/telemetry_event.schema.json) and [diagnostics](schemas/diagnostic_result.schema.json) are canonical. [Cell summaries](schemas/connectivity_cell.schema.json) and [community reports](schemas/community_report.schema.json) define the other published shapes. All four reject undeclared properties at the schema level. Handwritten readers and SQL checks cover subsets. Verify them independently.

| Interface | Current agreement |
| --- | --- |
| Telemetry | UUIDv4 `event_id`, UTC `event_time_bucket`, seven-character `coarse_cell_id`, `event_type` and `network_type` are required. Optional metrics retain nulls. Wi-Fi forbids cellular RSRP, RSSI and SINR. Session is optional on input and necessary to count a contribution. `operator_class` exists but the Android collector leaves it unset. There is no input RSRQ or band. |
| POST `ingest-events` | [Handler](supabase/functions/ingest-events/index.ts) accepts only an events envelope. It checks declared and streamed bytes up to 256 KiB, 100 rows, Ajv 2020 validation, seven-day maximum age and 15-minute future skew. In-batch and database UUID deduplication feed accepted, duplicate and rejected counts with indexed reasons. Service credentials stay server-side. Logs record counts and status. |
| Diagnostic | Includes window, evidence, alternatives, confidence, method, source, counts and verification flag. Preserve model version. `observed_aggregate` identifies input evidence. A diagnostic interpretation still needs its method and uncertainty. `inferred_estimate` marks estimated coverage. |
| Map and report | v1.0 cell key comprises cell, precision, network and operator class. Current public levels are `strong`, `moderate`, `weak` and `unknown`. `rsrq_median` is nullable even though the telemetry path cannot supply RSRQ. No fifth level is authorized by this contract. |

Change sequence for a new metric or classification

1. Define meaning, unit, valid range, null behavior, privacy impact and old-client behavior. Add [shared examples](schemas/examples/README.md) for boundaries, malformed and unknown fields.
2. Coordinate the schemas and [lock](schemas/contract.lock.json), packaged [Python schema](analytics/src/rci/schemas/telemetry_event.schema.json), Kotlin validation/serialization, Edge validators, new forward SQL migrations, analytics, Android readers, web types/validators and [OpenAPI](docs/api/openapi.yaml).
3. Exercise all affected consumers against the same valid and invalid cases. Verify staged compatibility, suppression, rollback and absence of raw coordinates or stable identifiers at each boundary. Update the lock only after reviewing the intentional diff.

### 3. Storage and publication

[Eleven migrations](supabase/migrations) install PostGIS, checks, RLS, grants, retention functions, publication, history and views. The local Compose service is standalone PostGIS. It shares port 54322 with the local Supabase database, so start one at a time. Use a disposable database for migration replay. An older cleanup migration deletes rows. Never replay that sequence against a populated environment as a test.

| Boundary | Read and write policy |
| --- | --- |
| Private | `telemetry_events` is unavailable to anonymous and authenticated clients. The ingestion service writes and the worker reads privileged data. `analytics_runs` is restricted, with publication freshness exposed by a view. A public client key does not establish a unique contributor. |
| Aggregation | [Thresholds](analytics/src/rci/config/thresholds.yaml) and [aggregation](analytics/src/rci/preprocessing/aggregation.py) group by network, UTC hour and geohash. Exclude Wi-Fi, deduplicate UUIDs, drop missing sessions and cap each session at four observations per slice. Require ≥10 sessions and ≥15 capped observations. Roll only remaining sparse rows from precision 7 to 6 to 5, then suppress. Sessions cannot establish unique people. |
| Publication | [Worker](analytics/src/rci/reporting/diagnostics.py) defaults to a 48-hour lookback and merges eligible historical stats for levels. `publish_analytics_run` writes stats, diagnostics, levels, history and run metadata in one RPC. Retraction is a separate operation with count and fraction guards. The worker also has compatibility paths for clients without the full RPC. |
| Public | RLS protects `public_cell_stats`, `cell_diagnostics`, `connectivity_cell_levels` and `connectivity_level_history`. Review each policy separately. Diagnostics rely on the writer for the 15-observation condition. Levels and history rely on protected upstream windows and allow `unknown` rows. Region counts and last-publication views have explicit projections. Restrict any new projection and test its grants. |
| Retention | Private events have a 90-day purge function with conditional `pg_cron` scheduling. Aggregate/history purge defaults to 24 months and requires schedule approval. Local queue, public caches and server retention are independent. Verify jobs on the target host before promising deletion deadlines. |

### 4. Analysis and evidence

- [Rules](analytics/src/rci/config/rules.yaml) feed the default diagnostic pipeline. Failure ratios, Wilson lower bounds and signal/performance features support seven diagnostic classes. Congestion-like symptoms have alternative explanations. Handset observations alone cannot confirm tower load.
- [Connectivity rules](analytics/src/rci/config/connectivity_rules.yaml) currently define 4G thresholds only. The default evaluation spans 30 days, at least three windows and 45 observations, with evidence no older than 14 days. Missing RSRP, unsupported technologies, stale or conflicting evidence can yield grey. The [classifier](analytics/src/rci/evidence/connectivity_levels.py) also considers SINR and repeated drop evidence. The defaults await validation.
- The optional model path checks a supplied artifact digest, uses a calibrated classifier and can explain features. Use trusted artifacts only. Geographical and time holdouts, Isolation Forest, DBSCAN and sparse-neighbor estimation exist as code. A module being present does not establish scheduled production use. [Simulator scenarios](simulator/scenarios/README.md) exercise behavior. Real-world accuracy remains unmeasured.

### 5. Presentation and trust boundaries

[Android map](android/app/src/main/java/com/netsense/rci/map/ConnectivityMapScreen.kt) projects public geohash bounds onto a Compose Canvas, with a flat mode, accessible list and detail sheet. Its repository pages up to ten times at 200 rows, replaces per-prefix JSON and flags stale data after 24 hours. This is a regional aggregate view. [ADR 0003](docs/decisions/0003-android-3d-map.md) explains the current renderer. Terrain, roads, buildings and live position need a separate decision.

[React application](dashboard/src/App.tsx) reads public stats and diagnostics via REST. It queries up to six prefixes derived from diagnostics, uses `cell-summaries` for levels, regions or trends, and includes report, export, filter and evidence panels. The service worker caches same-origin resources. A seven-day prefix snapshot helps after a secondary fetch failure. Initial REST access and end-to-end offline startup need separate tests.

[Copilot](supabase/functions/evidence-copilot/index.ts) uses eligible evidence and rules by default. Retrieval, citation validation, budgets and a client interface exist for optional RAG. The served handler supplies no live model client. Treat questions and retrieved text as untrusted. Keep reports deterministic and redact logs. Prefix searches disclose approximate region of interest. Inspector JSON contains private queued payloads, unlike an aggregate area share.

## Boundaries for later phases

Keep personal history local and separately consented. Exchange only independently releasable aggregates over any future peer protocol. Check route, tile and recommendation requests for location disclosure before introducing network dependencies. Review [privacy policy](PRIVACY.md), [threat model](docs/privacy/threat-model.md), [data lifecycle](docs/privacy/data-lifecycle.md) and [device protocol](docs/operations/device-validation.md) alongside changes. [Project status](PROJECT_STATUS.md) records gaps between design, tests and implementation.
