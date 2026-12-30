# NetSense v2 development roadmap

Work on `development/netsense-v2`. The current assignment ends with Phase 1. Later phases describe proposed work and acceptance tests. Their presence here does not authorize implementation, deployment, paid services or release.

Read [Project status](PROJECT_STATUS.md) for the audit and [Feature checklist](FEATURE_CHECKLIST.md) for individual tasks. [Architecture](ARCHITECTURE.md) records the current data path. [Design system](DESIGN_SYSTEM.md) separates the existing interface from the proposed mobile experience.

## Sequence and decisions

| Phase | Current starting point | Dependency for the next step |
| --- | --- | --- |
| 1. Foundation | Existing five-layer codebase and historical reports | Fresh evidence, reproducible checks and explicit gaps |
| 2. Monitoring | Passive service, rule sampler, upload queue | Reliable local observations, consent and a measured battery baseline |
| 3. Mobile experience | Four Compose destinations and existing brand | Stable collection state and private activity model |
| 4. Geographic map | Public geohash cells and a Canvas renderer | Approved evidence semantics, offline geography and device budgets |
| 5. Participation | Central ingestion and protected aggregates | Separate permissions, safe publication, authenticated peer exchange |
| 6. Intelligence | Rules, synthetic ML and spatial experiments | Independent labels, defensible comparisons and uncertainty |
| 7. Platform | Dashboard, OpenAPI draft, workflows and operations notes | Verified datasets, governance, reliability and release approvals |

**Standing rules** apply to every phase. Keep raw location off the wire and out of logs and persistent storage. Keep UTC quarter-hour buckets, rotating sessions, nullable unavailable readings, minimum-contributor enforcement and RLS. Preserve working code and compatible clients. Treat aggregate observations, estimates and synthetic data separately in tests, exports and interfaces. Schedule external work and spending only after approval.

### Recommended stack

Retain Kotlin, Compose Material 3, platform telephony/location, Room, WorkManager and the Gradle wrapper. Retain TypeScript and Deno for Edge Functions, PostgreSQL 17 with PostGIS, Python with the existing rule and ML packages, and React/TypeScript/Vite. Use disposable local environments for integration. Align automated runs with Python 3.11 and Node 22.22+ while testing version changes independently. No new runtime provider is required for Phase 1.

Evaluate a local vector renderer such as MapLibre Native with licensed offline vector and elevation data in Phase 4. Prototype terrain and fallback behavior on target hardware before selecting it. For peer transfer, evaluate platform discovery and transport with maintained authentication and encryption libraries. For routing, evaluate an offline road graph with a deterministic cost model first. These are candidates. Check redistribution rights, attribution, storage, network use, telemetry and cost before adoption.

## Phase 1 · Repository audit and architectural foundation

**Starting point and gaps.** The root README combines proposals and implementation. Earlier reports refer to other commits. Some scripts could rewrite tracked assets or count services they did not call. Local dependencies and connected-test support needed verification.

**Scope and dependencies.** Inventory modules, source sets, data contracts, migrations, tests and automation. Trace trust boundaries. Protect local signing inputs and test infrastructure. Keep product code, public contracts, policies and previous evidence intact. Use the Android SDK, JDK, Python environment, Node, Deno and isolated PostGIS described in [the run record](PROJECT_STATUS.md).

**Tests.** Reproduce CI locally where possible, exercise debug and release builds, verify the device test harness, package the Python wheel and container, validate SQL grants and fixtures, check dependency drift and scan the intended files. Record missing hardware and external evidence separately.

**Exit criteria**

- All five reference documents exist, link to evidence and identify owners by component, dependencies, debt and work for all seven phases.
- Every runnable suite has a recorded outcome. Failures have a reproduction and disposition. External stages cannot be credited solely by a synthetic Python run.
- Validate tooling changes without changing application behavior, historical evidence, schemas or existing policies. Check Git branch and diff. No push or deployment.
- Stop here pending an instruction to proceed. Phase 1 acceptance establishes a development baseline only.

## Phase 2 · Reliable real-time cellular monitoring

**Starting point and gaps.** Keep `CollectionService`, callbacks, `CollectionLoop`, the deterministic sampler and Room. The service and screen have separate state stores. Sampling adapts to radio conditions without movement input. Hourly enforcement, stale fixes, debug data isolation and offline expiration need work. See findings A1–A6 in [Project status](PROJECT_STATUS.md).

**Plan and dependencies**

1. Unify observable service state. Serialize callbacks and sampling, close callback executors, bound fix waits and handle permissions, sticky restart and stop races. Respect platform limits. Establish whether optional phone and notification permissions can degrade gracefully.
2. Isolate synthetic events before using a configured backend. Check acknowledgements before deletion. Cover periodic, manual and delayed jobs on pause and opt-out.
3. Design configurable local retention with a **24-hour default** and independent expiry while offline. Specify how it applies to unsent rows and future personal history. Keep regional public caches and server policies separate. Plan a tested Room migration and deletion on withdrawal.
4. Inventory radio availability by API, subscription and device. Plan a versioned contract for nullable RSRQ and band, operator category and technology attribution. Do not add stable SIM, tower or hardware identifiers. Use coarse on-device motion states, bounded Burst frequency and duration, and a fixed-interval comparison.

**Tests.** Use fake clocks and providers for stale fixes, permission loss, missing values, signal loss versus disabled radio, transition storms and hourly rollover. Test Room migration, expiry, full queue, process death, partial responses, retries and concurrent withdrawal. Exercise a physical SIM across stationary, walking, driving, Wi-Fi, airplane mode and loss/recovery. Follow [device validation](docs/operations/device-validation.md) and [battery evaluation](evaluation/device-impact/README.md).

**Exit criteria**

- Visible state matches a running, stopped, interrupted or blocked service after every tested transition. No new collection or dispatch after withdrawal. Expired rows cannot be displayed or uploaded, including after a restart.
- Default and configured retention pass boundary tests before, at and after expiry with no network. Manual deletion, acknowledgement and eviction have distinct outcomes.
- Cross-layer fixtures prove units, bounds, missing values, event identity, privacy transforms and old-client behavior. Record availability by technology. No fabricated samples, no synthetic uploads to live ingestion.
- Record paired one-hour adaptive and fixed-rate runs on the same handset with comparable conditions. Report energy, bytes, wakeups, missed events and time to detect loss. Demonstrate enforced limits and compare against an agreed quality and energy target before claiming savings.

## Phase 3 · Complete mobile frontend and UI/UX redesign

**Starting point and gaps.** Compose already provides navigation, cards, map details, controls, inspection and sharing. Activity, Profile, personal history and consistent themes are missing. Map state is split between local Compose state and the ViewModel.

**Plan and dependencies.** Apply [Design system](DESIGN_SYSTEM.md) after Phase 2 state and retention are reliable. Move to Map, Activity, Monitor, Insights and Profile. Retain consent, stop, upload status, settings, queue deletion, sharing and accessible list mode. Build local opt-in coarse journeys and playback from a dedicated private store. Keep history usable independently of uploads. Never reconstruct exact paths.

**Tests.** Exercise navigation, state restoration, interrupted journeys, empty/offline/suppressed/demo/error states and expiry during playback. Review screenshots on compact and expanded screens, both themes, large fonts, TalkBack, reduced motion and reviewed locales.

**Exit criteria**

- Map opens first. All five destinations and existing user actions are reachable, named and functional. Start, stop and withdrawal agree with the underlying service.
- Consent, retention, history deletion and export scope are clear. Activity and playback show gaps and stop showing expired data. Re-entering a screen restores safe state.
- All critical actions remain visible or scrollable at 200% font scale. Verify contrast, focus order, touch targets and low-memory performance. Record visual and accessibility review.

## Phase 4 · Interactive 3D geographical coverage mapping

**Starting point and gaps.** The existing [map decision](docs/decisions/0003-android-3d-map.md) favors a 2.5D cell projection and flat/list alternatives. It lacks a geographic basemap, terrain, roads, buildings, live position and offline map packs. The four-level API cannot express confirmed no service.

**Plan and dependencies.** Review the renderer decision with device and privacy evidence. Prototype licensed regional roads, buildings and elevation, layer ordering, GPS follow in memory, terrain navigation, offline updates and removal. Keep low-end, 2D and list paths. Specify a separately verified and expiring no-service policy before extending the schema, SQL, analytics, clients, exports and legend.

**Tests.** Verify geohash edges at precisions 5–7, overlap, camera and hit testing, region boundaries, network filters, repeated cursor keys, no-data states, invalid packs and disconnected cold starts. Measure memory, frame times, storage, battery and outbound requests on representative physical devices.

**Exit criteria**

- A licensed test region supports pan, zoom, tilt, rotation, elevation, roads, buildings, live local position and offline exploration. Selected coverage aligns with reference bounds in geographic, flat and list views.
- Strong, moderate, weak, confirmed no service and insufficient data are distinguishable without color. Missing, stale, suppressed or inferred data never produces black. Keep the fifth state unavailable until evidence rules are approved and pass positive and negative fixtures.
- Demonstrate offline functionality, graceful fallback and pack deletion. No raw position, fine route or hidden tracker leaves the device. Meet documented device budgets.

## Phase 5 · Crowdsourcing and decentralized peer exchange

**Starting point and gaps.** Central upload, UUID deduplication, RLS, aggregate publication and summaries exist. Monitoring consent currently also enables configured uploads. No independent peer opt-in, discovery, provenance, exchange or conflict handling exists.

**Plan and dependencies.** Separate local monitoring, central contribution and peer sharing permissions. Preserve offline-only use. Define a versioned aggregate envelope with region, period, provenance, expiry, evidence and withdrawal semantics. Start with already releasable snapshots. Require authenticated sessions, integrity checks, bounded transfer and replay protection. Peers must never increase contributor counts by merging overlapping summaries. Address metadata, abuse controls, pagination, CORS and cache invalidation first.

**Tests.** Use two disconnected physical handsets and synthetic eligible and suppressed fixtures. Exercise denial, interruption, cancellation, duplicates, overlap, tampering, old versions, expiry, revocation and retraction. Repeat negative RLS and public response tests and inspect outbound fields.

**Exit criteria**

- Each permission defaults off and is independently reversible. No peer connection or transfer occurs without the relevant consent.
- Two devices exchange only eligible aggregates offline. Repeated transfer is idempotent. Reject untrusted, oversized, expired and sub-threshold records. Never transfer queue JSON, session IDs, raw fixes, private journeys or stable device IDs.
- Demonstrate bounded CPU, bytes and storage, deletion and suppression propagation, documented data lifetime and review of abuse and metadata risks.

## Phase 6 · AI/ML and advanced network intelligence

**Starting point and gaps.** Keep deterministic diagnostics, synthetic scenarios, calibrated XGBoost, SHAP, clustering, anomaly detection and sparse estimates. Terrain prediction, prospective dead zones, defensible congestion analysis, routing and stronger-signal recommendations need independent evaluation data.

**Plan and dependencies.** Obtain permitted terrain, road and independently labeled network observations. Audit missingness, sampling bias, representativeness and leakage. Freeze baselines, split by geography and time before fitting, group correlated sessions and version data, features, models and thresholds. Compare each new method with the relevant deterministic baseline. Add uncertainty, abstention and safe fallback. Keep route endpoints and position local.

**Tests.** Use macro-F1, per-class precision/recall and calibration for classes, error by region and terrain for numeric predictions, missed-zone rate and lead time for alerts, and disconnected distance, detour and verified signal uplift for routing. Report coverage of abstention and confidence intervals. Measure device energy separately for any on-device model.

**Exit criteria**

- Reproduce each claimed gain on independent held-out field data against predefined targets. Publish limitations and subgroup results. Keep failed or unvalidated methods experimental.
- Show source, time, model or rules version, confidence, evidence and alternatives. Preserve `observed_aggregate` versus `inferred_estimate`. SHAP explains model behavior. Handset symptoms cannot establish tower congestion.
- Verified regressions trigger fallback. Introduce LiteRT only after a measured advantage over the rule sampler. Keep the copilot grounded in releasable evidence and test unsupported or malicious prompts.

## Phase 7 · Telecom platform, research and production readiness

**Starting point and gaps.** Public analysis panels, CSV/print, community reports, OpenAPI, CI, draft policies and release scripts exist. Reports can misstate their period. A governed research release, operator access model, service objectives, operational evidence and signed deployment remain open.

**Plan and dependencies.** Define stakeholder roles, aggregate-only APIs, versioning and quotas. Validate report periods and pagination against SQL. Review small-group and differencing risks, data rights, research terms, revocation, retention and destruction. Prepare operational monitoring, rollback, incident response and reviewed release materials. Use local or approved infrastructure.

**Tests.** Exercise API contracts, access denial, privacy thresholds, export field allowlists and attacks by repeated aggregate queries in a controlled review. Run consented staging tests only after approval. Benchmark real handlers, restore from backup, rehearse rollback, check dependencies and signing, then conduct a physical-device field pilot and accessibility review.

**Exit criteria**

- Authorized consumers can reproduce a scoped report and a reviewed research dataset using documented versions and provenance. No public path exposes raw events or private journeys.
- Record approved privacy, licensing and release reviews, verified purge schedules, alerts, performance objectives, recovery results and signed artifact verification. Tie evidence to the actual revision and environment.
- Obtain explicit approval before external publication, production jobs, paid services or deployment. Document rollback and stop conditions.

## Maintaining the handoff

After each material change, update the affected phase, [checklist](FEATURE_CHECKLIST.md) and [status record](PROJECT_STATUS.md) with a revision, command, result and unresolved limitations. Revise architecture when contracts or boundaries change and design guidance when interaction or visual decisions change. Preserve dated evidence and distinguish skipped, failed and passed tests.
