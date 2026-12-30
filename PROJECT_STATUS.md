# NetSense v2 project status

**Phase 1 audit and foundation complete. Phase 2 has not started.** Stop here until the owner requests the next phase.

Audited on 2026-12-29 UTC (30 December local time). Branch `development/netsense-v2` tracked `origin/development/netsense-v2` at `89489a329dd73575f64bf1cf31b8d0bd61f8b597`. Results include the local Phase 1 changes listed below. They do not attest to an unmodified commit, a hosted environment or a production release. No push, deployment, hosted data access or paid service was needed.

| Start here | Purpose |
| --- | --- |
| [Architecture](ARCHITECTURE.md) | Actual components, trust boundaries, contracts, schedules and storage |
| [Development roadmap](DEVELOPMENT_ROADMAP.md) | Seven phases, recommended stack, dependencies, test strategy and acceptance criteria |
| [Feature checklist](FEATURE_CHECKLIST.md) | Implemented, partial, missing and unverified work by phase |
| [Design system](DESIGN_SYSTEM.md) | Existing tokens and proposed interaction, coverage and accessibility rules |
| [Engineering instructions](AGENTS.md) | Branch-independent engineering, privacy and evidence requirements |

## What exists

The initial inventory contained 416 tracked files. The only pre-existing untracked entry was `.vscode/`, left untouched. The audit used tracked sources, test suites, build outputs, dependency manifests, migrations and policies. Existing [regression results](docs/implementation/regression-matrix.md) reference older commits. Treat those as historical. Earlier work-package numbers and v2 phases have different meanings.

| Area | Evidence in source | Current limit |
| --- | --- | --- |
| Android, 91 tracked files | Single application module, prod/demo source sets, Compose, foreground service, platform radio and location adapters, rule sampler, consent and upload state, Room v2, WorkManager, public map and inspector | A monitoring prototype. No field reliability or energy claim. No persistent private journey store. |
| Contracts, 25 files | Four schemas, lock, examples, invalid and cross-layer fixtures | Null and enum handling need per-consumer checks. Adding a field changes multiple layers. |
| Supabase, 44 files | Four Deno functions, 11 migrations, seed, four SQL checks, configuration and locks | Central pipeline. Local SQL and handler tests do not prove hosted permissions, scheduled jobs or real client connectivity. |
| Analytics, 67 files | Python package, configurations, reporting worker, rules, training and evaluation, anomaly and spatial helpers, Dockerfile, tests | Synthetic evidence. No production model endorsement or terrain-aware routing. |
| Simulator, evaluation and data | Seeded scenarios, copilot question and retrieval cases, device impact protocol | No independent field dataset in the tracked data directory. Detection, prediction and privacy evaluation READMEs are placeholders. |
| Dashboard, 47 files | React/Vite app, public clients, geohash grid, analytics panels, evidence copilot, localization scaffold, offline shell and snapshots | Bounded results and limited offline behavior. No terrain map, complete telecom access model or research release. |
| Design, operations and docs | Tokens, vector sources, existing decisions and policies, 11 GitHub workflows, Compose, Makefile, PowerShell and shell scripts | CI and release templates exist. Approval, hosting and operational behavior require external evidence. No peer protocol or service was found. |

## Local environment and dependency gaps

| Component | Inspected environment | Assessment |
| --- | --- | --- |
| Workstation | Windows 11, Git 2.54.0, PowerShell, uv 0.13.13 | Use repository wrappers. No dependency on a global Gradle version. |
| Android | Temurin JDK 17.0.21.1, wrapper 8.7, AGP 8.5.2, Kotlin 1.9.25, KSP 1.9.25-1.0.20, Compose BOM 2024.09.03, Room 2.6.1, WorkManager 2.9.1 | minSdk 26, compile/target 34. SDK platforms 34 and 37.0 and build tools 34.0.0 and 36.0.0 installed. ADB available. SDK emulator executable found under `ANDROID_HOME`. `sdkmanager` command-line tools absent from the inspected SDK and PATH. No physical device connected. |
| Instrumentation | API 37 x86_64 AVD and WHPX available | The transitive Espresso 3.5.0 and trial 3.6.1 failed with missing `InputManager.getInstance`. Test-only 3.7.0 passed after a stalled emulator was restarted read-only using SwiftShader with Vulkan disabled. |
| Python | Project `.venv` 3.14.4, pytest 9.2.0, Ruff 0.17.6. Local XGBoost 3.4.1, SHAP 0.54.1 | [Container constraints](analytics/constraints.txt) pin XGBoost 3.2.0 and SHAP 0.51.0. Both environments passed the synthetic gate. The wheel was tested separately. Local pip reports a leftover `~ip` directory but no broken requirements. No global Python changes. |
| Web | Node 26.15.1 and npm 11.21.3. Manifest requires Node ≥22.22.0 and `.nvmrc` selects 22 | Initial `npm ls` found jsdom 25.0.1 against required 31.0.1. Restored ignored dependencies via `npm ci --ignore-scripts`. Lockfile and package manifest unchanged. Node 22 was not exercised in this run. |
| Backend | Deno 2.9.8, Supabase CLI 3.4.0, Docker 29.10.1, Compose 5.8.1 | Docker Desktop was stopped initially. Started it for disposable checks. Standalone `psql` and Make were absent from PATH. Container psql and direct commands covered the checks. Supabase CLI version was inspected only. |
| Security and release | Gitleaks via isolated Docker, pip-audit and CycloneDX via temporary uv tools | No signing configuration detected by Gradle. APKs and AABs are unsigned release candidates. No signing key, external deployment credential or new service is needed to reproduce local builds. |

### Local verification record

| Check | Result on this working tree | Scope |
| --- | --- | --- |
| Android debug and release | **Pass** for prod and demo APKs, both release AABs and both debug instrumentation APKs | Prod unsigned APK 1,878,847 bytes, below the 25,000,000-byte CI limit. Prod release AAB 3,928,961 bytes. |
| JVM unit tests | **47 passed per variant**, zero skipped, failed or errored across prod/demo × debug/release | 188 executions of overlapping cases. Forced fresh debug tasks. Counts read from the four variant XML directories only. |
| Connected Android | **1/1 prod and 1/1 demo passed** on API 37 after the fixes above | Same Compose scenario in each flavor with supplied stopped and waiting state. No radio or end-to-end service exercise. |
| Android lint and resources | **0 errors, 30 warnings per debug flavor** | Includes skipped library checks due to incompatible lint APIs, `FUSED_PROVIDER` API 31 vs min 26, preferences and dependency warnings. English 86 keys, Hindi 0/86. XML validity is the localization script's effective gate. |
| Python | **86 passed** on the local venv. Ruff passed including scripts after correcting two line lengths. `pip check` passed. | Rules, ML, synthetic scenarios, privacy and schema tests, reporting, local HTTP doubles, governance, tool and packaging tests. |
| Golden path | **9 passed, 5 outside Python** on the host and pinned container | 370 synthetic events validated, nine diagnostics in memory, five level rows checked. S3, S4, S7, S8 and S9 are `not_run` here. Edge, SQL and web have independent results. No continuous device-to-dashboard test. |
| Package and image | **Pass** for isolated non-editable wheel install, packaged thresholds and invalid-event validation, CLI help, Docker image, CLI and pinned ML imports, container `pip check` | Python 3.11.11 image ran the synthetic pipeline offline. No model or event was published. |
| Dashboard | **15 passed**, typecheck, lockfile check, clean dependency installation and Vite production build passed | Two test files, mocked and fixture-backed paths. Node warned about experimental localStorage behavior. No live browser-to-hosted-backend test. |
| Deno | **29 passed**, lint and type checks passed with frozen locks | 7 ingest, 16 copilot including recorded evaluation, 4 summary and 2 report tests. One dependency emitted a punycode deprecation warning. No live LLM. |
| Database | **11/11 migrations and 4/4 scripts passed** on fresh `postgis/postgis:17-3.5` | Deployment privacy, privacy behavior, contract fixtures and cleanup preflight. No existing database or hosted migration was touched. Compose config validation passed. |
| Hygiene and supply chain | **Pass** for generated asset checks, reference and built-JS checks, local Gitleaks directory scan, production npm audit, strict pip-audit on constraints and CycloneDX generation | No findings reported by these checks. The secret scan covered working files, not Git history or ignored files. Python constraints and npm production dependencies do not cover all development dependencies. |
| Sizing and simulation | Scripts completed for 500 and 2,000 synthetic cells, density simulation and 1,000 local JSON parses | A 200-row synthetic page was 128,200 bytes. Built JS totaled 183,146 bytes. The default 9,600-event density scenario released 24 precision-5 windows and no finer windows. These are fixtures and sizing probes. `load-test-local.mjs` measures parsing only. |

### Reproduction notes

Run from the repository root with an isolated Python environment containing `analytics[dev,ml]`. Use a disposable local database and an isolated emulator. No host credentials are required. The following are PowerShell commands for the principal checks.

```powershell
git status --short --branch
.\.venv\Scripts\ruff.exe check analytics/src analytics/tests analytics/scripts simulator scripts
.\.venv\Scripts\python.exe -m pytest -c analytics/pyproject.toml analytics/tests -q
.\.venv\Scripts\python.exe analytics/scripts/golden_path_gate.py
.\.venv\Scripts\python.exe scripts/ci/check_localization.py
.\.venv\Scripts\python.exe analytics/scripts/perf_budget_check.py
.\.venv\Scripts\python.exe analytics/scripts/density_feasibility.py
node scripts/ops/load-test-local.mjs
npm.cmd --prefix dashboard ci --ignore-scripts
npm.cmd --prefix dashboard run typecheck
npm.cmd --prefix dashboard test
npm.cmd --prefix dashboard run build
npm.cmd --prefix dashboard audit --omit=dev --audit-level=high
deno lint --config supabase/functions/deno.json supabase/functions
docker compose -f infra/docker-compose.yml config --quiet
docker build -f analytics/Dockerfile -t netsense-analytics:local .
docker run --rm --network none netsense-analytics:local --help
Push-Location android
.\gradlew.bat lintProdDebug lintDemoDebug testProdDebugUnitTest testDemoDebugUnitTest testProdReleaseUnitTest testDemoReleaseUnitTest --no-daemon
.\gradlew.bat assembleProdDebug assembleDemoDebug assembleProdRelease assembleDemoRelease bundleProdRelease bundleDemoRelease --no-daemon
.\gradlew.bat connectedProdDebugAndroidTest connectedDemoDebugAndroidTest --no-daemon
Pop-Location
```

Run `deno check --frozen index.ts` with the local `*_test.ts` files and `deno test --frozen --allow-env --allow-read` inside each of the four function directories. Add `--allow-net=127.0.0.1` only for ingestion. See [Edge CI](.github/workflows/edge-functions-ci.yml) and [wheel and image CI](.github/workflows/analytics-ci.yml).

The default [verification runner](scripts/verify_all.py) regenerates tracked reports. This audit used individual commands and temporary results to preserve them. For example, to repeat the database check without rewriting documents, run the following from the root.

```powershell
@'
from pathlib import Path
from tempfile import TemporaryDirectory
from scripts import verify_all
with TemporaryDirectory() as tmp:
    verify_all.RESULTS_DIR = Path(tmp)
    result = verify_all.run_db_migrations()
    print(result["status"], result["counts"], result["reason"])
    raise SystemExit(result["status"] != "PASS")
'@ | .\.venv\Scripts\python.exe -
```

Do not use the worker's `--dry-run` as an offline test. It still reads the configured database. Use the synthetic gate. Preserve existing evidence when rerunning suites and inspect skips independently of the runner exit code.

## Findings and remaining work

The rows below describe source-level risks unless a runtime result is explicitly cited. Priorities reflect impact on evidence quality and privacy. The code changes in Phase 1 are listed separately below.

| ID and priority | Finding and consequence | Required proof or disposition |
| --- | --- | --- |
| A1 · High | `AppContainer` and `CollectionService` each create a `CollectionStateStore`. Each flow loads preferences once. `MainActivity.onResume` reconciles with `serviceRunning = false`. UI state can disagree with a live service. | Share lifecycle truth and exercise start, pause, notification stop, interruption, process recreation and stale heartbeat on devices. |
| A2 · High | `AdaptiveSampler` returns a normal interval at its cap. `TelemetryCollector` still enqueues. The service launches concurrent priority work against mutable loop state. Burst duration uses nominal intervals. | Enforce caps before expensive work, serialize state, test storms and elapsed time, and measure fixed versus adaptive battery behavior. |
| A3 · High | `PlatformSources` creates executors without explicit shutdown and reads a last-known fix below API 30 without an age guard. Signal callbacks only refresh a cache. The active transport can mask cellular service. No motion input, band, RSRQ or populated operator category. | Bound resource lifetime and age. Verify API 26–28 null behavior, LTE/NR availability, multi-SIM and transitions on real hardware. Coordinate nullable contract additions. |
| A4 · High | `QueueManager.purgeExpired` uses seven days and `UploadCoordinator` calls it only after configuration and consent checks. Offline or paused rows can outlive the stated limit. The draft privacy promise needs reconciliation. | Agree on separate queue and personal-history scopes. Test automatic local 24-hour default, independent of successful uploads, expiry on read and startup, and withdrawal. |
| A5 · High | `cancelUploads` targets periodic work only. Manual work omits the charging constraint. Consent is checked at worker entry. The 2xx parser accepts some malformed rejection indices and the success path removes the entire batch. | Race-test withdrawal and retry, recheck consent before sending, validate counts and indices and retain ambiguous batches. |
| A6 · High | `enqueueDebugTestEvent` can insert a synthetic passive record into the ordinary queue in a configured debug build. Inspector JSON exports queued payloads including session IDs through a system share action. | Keep test builds away from real ingestion. Add enforceable isolation before field use. Review explicit export consent, destination and safe redaction. |
| B1 · High | The Python publisher gates at 10 sessions and 15 capped observations. Diagnostic SQL enforces the session floor and threshold flag without an independent 15-observation check. Levels rely on upstream eligibility. | Test every public surface for direct sub-threshold writes, unknown rows, retraction and expired releases. Review existing rows before any future forward migration. Never weaken the gates. |
| B2 · High | In-memory Edge rate limits are per process. Report and summary buckets retain request-derived keys. Their default served handlers have an empty origin allowlist. Some non-OK upstream responses become empty arrays. JWT settings are explicit for ingestion and copilot only. | Verify gateway access, bounded metadata, origin allowlists, upstream failure responses and browser preflight locally. Avoid replacing a good snapshot on error. |
| M1–M3 · Medium | Projected cells lack geographic layers. Android caches by prefix even when filtered by network. Pagination uses only cell ID across multi-slice data. Current level rules are 4G-only, and lack a confirmed no-service state. | Preserve 2D/list fallback, scope cache keys, use complete cursors and test mixed networks. Ratify evidence policy and renderer decision before adding black or terrain. |
| U1 · Medium | Map and Insights keep local load state even though ViewModels exist. Current navigation, hardcoded strings, unreviewed locales, night styling and generated PNGs fall short of the requested UI. | Exercise restoration, theme contrast, translation and accessibility. Check generated assets visually. Keep the current frontend intact until Phase 3. |
| W1 · High | `defaultFetchReportCells` accepts 7/30/90 days yet queries the same current levels with a 500-row cap. Web `selectLatestPerCell` collapses network slices. `App.tsx` samples six prefixes and one summary page each. | Prove period-specific results, pagination and filter identity before relying on comparisons. Identify incomplete data in reports and exports. |
| D1 · High | The ML diagnostic path labels aggregate input `observed_aggregate` and returns `requires_verification`. Users could mistake an ML conclusion for an observation. No independent field validation. Historical and fresh rows are merged before separate stale-slice retraction. | Distinguish source from method and predicted result. Test stale-window removal, duplicate timestamp representations, calibration, uncertainty and holdout leakage. |
| O1 · Medium | Schedule, purge jobs, real dashboard origins, signing, backups, alerts and store materials lack live proof. The general runner maps some suite results to broader criteria. A green build cannot certify signing, accessibility or a field study. | Maintain specific evidence per criterion and revision. Test restore, retention, deployment and signed artifacts only in authorized environments. |

## Phase 1 change log

| Files | What changed |
| --- | --- |
| `DEVELOPMENT_ROADMAP.md`, `PROJECT_STATUS.md`, `ARCHITECTURE.md`, `FEATURE_CHECKLIST.md`, `DESIGN_SYSTEM.md` | New persistent v2 handoff. |
| `README.md` | Linked the handoff, repaired the historical reference and replaced obsolete threshold examples with current policy. |
| `.gitignore`, `analytics/Dockerfile.dockerignore`, `infra/docker-compose.yml` | Ignore signing inputs, restrict the analytics build context and bind standalone development PostGIS to localhost. |
| `analytics/scripts/golden_path_gate.py`, `.github/workflows/golden-path.yml`, `scripts/verify_all.py` | Corrected stage reporting, validated output payload shapes, removed misleading CI database URL, avoided logging rejected URLs, isolated verification databases and temporary asset generation. |
| `scripts/brand/export_assets.py` | Added an optional output root. Normal explicit exports keep their existing destination. |
| `analytics/tests/test_h0_verify_all.py`, `analytics/tests/test_s3_store_assets.py`, `analytics/tests/test_wp17_contract_and_golden.py` | Tested report counting, missing reports, container startup failure and isolated asset output. Updated expectations for independent stages. |
| `android/app/build.gradle.kts`, `android/app/src/androidTest/java/com/netsense/rci/ui/ScreenStatesComposeTest.kt` | Pinned Espresso 3.7.0 for instrumentation only. Test now uses resource labels, scrolls and asserts both supplied states. |

Application runtime, UI implementation, public schemas, migrations, thresholds, telemetry and prior reports are unchanged.

## Phase 2 entry requirements

1. Obtain the owner's instruction to begin. Keep all work on `development/netsense-v2`. Prioritize A6, A1, A2, A4 and A5 before connecting a field build.
2. Prepare a physical SIM handset and an isolated, approved test destination. Establish the [device protocol](docs/operations/device-validation.md), a fixed-rate comparison and acceptance targets for event capture and energy.
3. Agree on the local retention scope, separate participation choices and supported radio/OS matrix. Prepare versioned fixtures before adding fields. Recheck B1 and B2 before collecting shared observations.
4. Keep any UI redesign, map-provider choice, P2P, model rollout and release work in the later [roadmap](DEVELOPMENT_ROADMAP.md) phases.
