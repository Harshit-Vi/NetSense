# NetSense Full-System Regression Audit

**Audit date:** 2026-12-08
**Repository:** `C:\Users\rishu\GitHub\NetSense`
**Revision:** `8d754f6` (`Harden release workflows and verification`)
**Branch/status at start:** `main...origin/main`, clean
**Overall result:** **INCOMPLETE - do not claim complete system stability.** Executed application tests passed after resolving environment restrictions, but database replay and Docker container validation were unavailable. A clean npm install and live GitHub Actions execution were not performed.

## Executive summary

- Analytics: **PASS** - pytest 72/72 and Ruff clean.
- Dashboard: **PASS** - lockfile/manifest check, installed dependency tree, TypeScript, Vitest 12/12, and production build.
- Supabase Edge Functions: **PASS** - 29 tests across four functions. Dependencies were downloaded from the pinned configuration after approval; test permissions were narrowly scoped.
- Android: **PASS** - lint and prod debug/release assembly completed; freshly rerun prod and demo unit suites each passed 45/45.
- Database: **REVIEW / BLOCKED** - all 11 migrations reviewed in timestamp order; no PostgreSQL/PostGIS server/client was available for replay.
- Docker: **REVIEW / BLOCKED** - Compose configuration validates, but Docker daemon is unavailable, so the analytics image was not built or run.
- GitHub Actions/dependency governance: **REVIEW** - all 11 workflow YAML files parse; local actionlint and hosted CI were unavailable. Current dependency test gates pass, but no dedicated Dependabot PR replay was performed.
- Security/privacy: **REVIEW** - targeted static checks found no matching common private-key/token patterns. The ignored local `.env` was deliberately not read. Gitleaks is not installed, so this is not a complete secrets scan.

## Environment and safety

| Item | Evidence |
|---|---|
| Git worktree | `git status --short --branch` -> exit 0, `## main...origin/main`; remained clean before report creation. |
| Python | Python 3.14.4; repository `.venv` provides pytest 9.2.0 and Ruff. System Python has neither package. |
| Dashboard | Node v24.15.0; `dashboard/node_modules` already existed. `npm.cmd` worked. `npm ci` was not run because it would replace an existing dependency directory; clean-install reproducibility remains unverified. |
| Deno | Deno 2.9.8. Locked dependencies were not cached initially; user approved downloading them. No dependency/config files changed in Git. |
| Android | Java 17.0.21.1, Android SDK present, Gradle wrapper 8.7, AGP 8.5.2, Kotlin 1.9.25, KSP 1.9.25-1.0.20, compile SDK 34. |
| Docker/database | Docker CLI 29.10.1 but no reachable Docker daemon. `psql`, `pg_isready`, `postgres`, and `initdb` are unavailable. |
| Secret handling | Root `.env` is ignored by `.gitignore`; it was not opened or copied to output. |

The initial inspection was read-only. No source or configuration files were modified. Test/build outputs were generated in ignored build/cache locations. The only requested repository addition is this report.

## 1. Analytics

| Classification | Exact command (working directory: `analytics`) | Exit | Relevant result |
|---|---|---:|---|
| PASS | `& ..\.venv\Scripts\python.exe -m pytest` | 0 | `72 passed in 12.49s`. Covers schema/privacy, classification honesty, preprocessing, ML compatibility, retries, golden path, worker/packaging, and end-to-end cases. |
| PASS | `& ..\.venv\Scripts\ruff.exe check .` | 0 | `All checks passed!` |

The first pytest invocation inside the sandbox had 70 passes and two failures because Windows denied localhost socket binding (`WinError 10013`) in retry tests. The same full command was rerun outside the sandbox with approval and passed 72/72. This was an execution restriction, not a reproduced test failure.

## 2. Dashboard

| Classification | Exact command (working directory: `dashboard`) | Exit | Relevant result |
|---|---|---:|---|
| PASS | `node -e "const fs=require('fs');const p=JSON.parse(fs.readFileSync('package.json','utf8'));const l=JSON.parse(fs.readFileSync('package-lock.json','utf8'));const root=l.packages?.[''];const keys=['name','version'];let bad=[];for(const k of keys)if(root?.[k]!==p[k])bad.push(k+': manifest='+p[k]+' lock='+root?.[k]);for(const section of ['dependencies','devDependencies','optionalDependencies'])for(const [n,v] of Object.entries(p[section]||{}))if(root?.[section]?.[n]!==v)bad.push(section+'.'+n+': manifest='+v+' lock='+root?.[section]?.[n]);console.log('lockfileVersion='+l.lockfileVersion);console.log('root manifest fields compared: '+(bad.length?'MISMATCH':'consistent'));if(bad.length)console.log(bad.join('\\n'));process.exitCode=bad.length?1:0;"` | 0 | Lockfile version 3; manifest name/version and all declared root dependency specifiers match. |
| PASS | `npm.cmd ls --depth=0` | 0 | Installed dependency tree is valid; no missing/invalid dependency reported. |
| NOT RUN | `npm.cmd ci` | N/A | Existing `node_modules` was present. A clean install would remove/replace it, so it was not run under the preserve-existing-files rule. |
| PASS | `npm.cmd run typecheck` | 0 | `tsc --noEmit` completed successfully. |
| PASS | `npm.cmd test -- --reporter=dot` | 0 | 2 test files passed; 12 tests passed. |
| PASS | `npm.cmd run build` | 0 | `tsc -b && vite build`; 50 modules transformed; production bundle generated. |

## 3. Supabase Edge Functions

Cached-only attempts initially stopped because JSR/deno.land packages were not present. After approval, locked dependencies were fetched. An initial permission-limited invocation also showed the required fixture-read and named environment permissions; the final runs granted only those needed permissions. No environment values were printed.

| Classification | Exact command (working directory shown) | Exit | Relevant result |
|---|---|---:|---|
| BLOCKED (resolved) | `deno test --cached-only` in each of `ingest-events`, `cell-summaries`, `generate-report`, `evidence-copilot` | 1 each | Locked test dependencies were not in the local cache. |
| BLOCKED (resolved) | `deno test` in those four directories inside the restricted network environment | 1 each | JSR/deno.land resolution failed due unavailable network/DNS. Re-run after approved dependency download succeeded. |
| PASS | `deno test --allow-read=../../../schemas` (`supabase/functions/ingest-events`) | 0 | 7 passed; valid/invalid shared fixtures, batch behavior, payload limits, time buckets, and HTTP handler behavior. |
| PASS | `deno test` (`supabase/functions/cell-summaries`) | 0 | 4 passed. |
| PASS | `deno test` (`supabase/functions/generate-report`) | 0 | 2 passed. |
| PASS | `deno test --allow-env=COPILOT_DAILY_TOKEN_CAP,COPILOT_MODE,COPILOT_ALLOWED_ORIGINS --allow-read=../../../schemas/examples/generated,../../../evaluation/copilot` (`supabase/functions/evidence-copilot`) | 0 | 16 passed, including retrieval evaluation, freshness, grounding/citation checks, injection handling, and fallback behavior. |

Static review: ingest limits request bodies to 256 KiB, rejects undeclared envelope properties, validates shared fixtures, uses a server-side service-role key only for persistence, and logs event counts/status rather than request bodies. Public read functions query summary views and validate geohash/query parameters; rate limits and error responses are present. The local Supabase config enables JWT verification for ingest and evidence-copilot and explicitly documents that the anon key alone is not user authentication. No live Supabase project was contacted.

## 4. Database

**Migration order reviewed (all 11):**

1. `20261001000000_telemetry_events_and_public_cell_stats.sql`
2. `20261101000000_cell_diagnostics_and_ml_outputs.sql`
3. `20261115000000_telemetry_retention_purge.sql`
4. `20261204000000_wp1_privacy_constraints.sql`
5. `20261204010000_wp2_aggregate_retention.sql`
6. `20261204020000_wp12_destructive_privacy_cleanup.sql`
7. `20261204030000_wp12_analytics_runs_and_atomic_publish.sql`
8. `20261204040000_wp14_copilot_views.sql`
9. `20261205000000_p3_connectivity_cell_levels.sql`
10. `20261206000000_wp60_atomic_levels_and_regions.sql`
11. `20261207000000_f1_level_lifecycle_and_trends.sql`

| Classification | Exact command | Exit | Relevant result |
|---|---|---:|---|
| REVIEW | `Get-ChildItem supabase\migrations -Filter *.sql \| Sort-Object Name \| Select-Object -ExpandProperty Name` | 0 | Confirmed timestamp order above. |
| REVIEW | `rg -ni "create table\|create view\|create( or replace)? function\|security definer\|set search_path\|distinct_session_count\|>= ?10\|retention\|delete from\|drop table\|raw gps\|latitude\|longitude" supabase\migrations` | 0 | Reviewed schema objects, threshold predicates, RLS/index definitions, cleanup, retention, and privileged function declarations. |
| BLOCKED | `psql --version` | 1 | `psql` is not installed. No PostgreSQL/PostGIS replay possible. |
| NOT RUN | Fresh local migration replay | N/A | No local database server; Docker daemon unavailable. No production or remote database was contacted. |

Static findings: telemetry rows are restricted to `service_role`; public aggregate/read policies enforce contributor thresholds (`distinct_session_count >= 10`, with additional non-unknown level evidence requirements); migrations define indexes and checks; privileged retention/publish functions use `SECURITY DEFINER`, fixed `search_path = public`, and restricted execution grants. The 2026-12-04 privacy cleanup migration deletes below-threshold historical rows; it was reviewed but not executed. SQL syntax and runtime behavior remain unverified without a database engine.

## 5. Docker

| Classification | Exact command | Exit | Relevant result |
|---|---|---:|---|
| REVIEW | Read `analytics/Dockerfile` and `infra/docker-compose.yml` | N/A | Dockerfile uses Python 3.11.11 slim, installs the ML extra under constraints, and runs as non-root. Compose defines PostGIS 17/3.5 with healthcheck and a named volume. |
| PASS | `docker compose -f infra\docker-compose.yml config --quiet` | 0 | Compose configuration parses. |
| BLOCKED | `docker info --format {{.ServerVersion}}` | 1 | Docker engine pipe is unavailable. |
| NOT RUN | `docker build -f analytics/Dockerfile -t netsense-analytics:audit .` | N/A | Not attempted because the daemon is unavailable; the analytics container was not built or run. |

## 6. Android

| Classification | Exact command (working directory: `android`) | Exit | Relevant result |
|---|---|---:|---|
| PASS | `.\gradlew.bat --offline lint testProdDebugUnitTest assembleProdDebug assembleProdRelease` | 0 | Lint and prod debug/release assembly succeeded. The combined invocation reported the test task `UP-TO-DATE`; it was followed by fresh test executions below. |
| PASS | `.\gradlew.bat --offline --rerun-tasks testProdDebugUnitTest` | 0 | Fresh execution: 14 suites, 45 tests, 0 failures, 0 skipped. |
| PASS | `.\gradlew.bat --offline --rerun-tasks testDemoDebugUnitTest` | 0 | Fresh execution: 14 suites, 45 tests, 0 failures, 0 skipped. |

Build warnings: deprecated `NETWORK_TYPE_IDEN` and `PhoneStateListener`. Release assembly was unsigned because no signing keystore was configured; this is expected for this local audit and does not validate signed release delivery.

Privacy review: Android transforms coordinate fixes to geohash before event serialization; the telemetry DTO/schema contains no latitude/longitude fields. Fifteen-minute UTC bucketing and rotating sessions are implemented and covered by unit/fixture-parity tests. No persistent hardware identifier was found in the telemetry contract path.

## 7. GitHub Actions and dependency governance

| Classification | Exact command | Exit | Relevant result |
|---|---|---:|---|
| PASS | `python -c "import pathlib,yaml; fs=sorted(pathlib.Path('.github/workflows').glob('*.yml')); [(yaml.safe_load(p.read_text(encoding='utf-8')), print('parsed', p.name)) for p in fs]; print('total',len(fs));"` | 0 | All 11 workflow YAML files parse. |
| REVIEW | `rg -n "pull_request_target\|workflow_run\|permissions:\|contents:\|id-token:\|write-all\|persist-credentials\|uses: actions/(checkout\|setup-java\|setup-node\|upload-artifact)@" .github\workflows` | 0 | Workflows specify `contents: read`; reviewed triggers and action references. No `pull_request_target` or `workflow_run` match. Local `actionlint` is unavailable; hosted workflows were not run. |
| REVIEW | `Get-Content .github\dependabot.yml` and `Get-Content analytics\tests\test_g1_dependabot.py` | 0 | Monthly pip/npm/Gradle/actions updates, groups and major-version ignores are configured; analytics governance test passed in pytest. |
| REVIEW | `git log -12 --oneline` | 0 | Recent merged updates include PyYAML, XGBoost, Room/AppCompat, dashboard packages, setup-java, and upload-artifact. Current lock/dependency tree and platform build/test gates passed; no regression attributable to these updates was reproduced. |

The referenced major action tags are published in the upstream action repositories: [checkout](https://github.com/actions/checkout), [setup-node v7](https://github.com/actions/setup-node/releases), [setup-java v6](https://github.com/actions/setup-java/releases), and [upload-artifact v7](https://github.com/actions/upload-artifact/releases). Workflow references are tags rather than immutable commit SHAs, so supply-chain pinning remains a hardening opportunity. This review does not establish successful execution on GitHub-hosted runners.

## 8. Security and privacy

| Classification | Exact command | Exit | Relevant result |
|---|---|---:|---|
| REVIEW | `rg -l -i "PRIVATE KEY\|AKIA[0-9A-Z]{16}\|gh[pousr]_[A-Za-z0-9]{30,}\|sb_secret_[A-Za-z0-9_-]{20,}" --glob "!**/*.lock" --glob "!**/.env" --glob "!**/*template*" .` | 1 | No matching filenames (ripgrep exit 1 means no matches). This is a targeted pattern scan, not a full secret scanner. |
| PASS | `git check-ignore -v .env` | 0 | `.env` is ignored by `.gitignore`; its content was not read. |
| BLOCKED | `gitleaks detect` | N/A | Gitleaks is not installed; complete repository/history secret scanning was not performed. |
| REVIEW | Static review of schemas, Android privacy transforms, Edge ingestion/logging, database policies/views, and dashboard validators | N/A | No raw GPS fields in the shared telemetry schema; `additionalProperties: false` is used. Aggregate/public surfaces distinguish observed from inferred evidence and apply minimum-contributor thresholds. Edge logs inspected contain counts/status/grounding metadata; no telemetry payload or secret output was observed. |

## 9. Cross-system contracts and regression coverage

| Classification | Exact command | Exit | Relevant result |
|---|---|---:|---|
| PASS | `Get-FileHash schemas\telemetry_event.schema.json,analytics\src\rci\schemas\telemetry_event.schema.json -Algorithm SHA256` | 0 | Canonical telemetry schema and packaged analytics copy have identical SHA-256 (`0EF7735F9036392AF7CE90316D73660...`). |
| PASS | Analytics pytest plus Edge ingest fixture tests and Android fixture-parity tests | 0 | Schema valid/invalid fixtures and golden-path tests pass across available layers. |
| PASS | Dashboard Vitest | 0 | API contract validators and app tests pass (12/12). |
| REVIEW | Static schema/API/database/Android comparison | N/A | Coarse geohash cell IDs, 15-minute UTC buckets, rotating session IDs, null/missing measurements, `observed_aggregate`/`inferred_estimate`, and level evidence are represented across the inspected contracts. No concrete cross-layer mismatch was reproduced. |

Live ingestion-to-database-to-dashboard integration was not run; the database and Docker infrastructure were unavailable. This keeps the overall stability claim incomplete.

## Remaining verification

1. Run a fresh migration replay against an isolated PostgreSQL 17 + PostGIS 3.5 database, then execute the database privacy/contract verification scripts.
2. Build and execute the analytics container with Docker.
3. Validate a clean dashboard install in an isolated workspace and rerun its checks.
4. Run actionlint and the actual GitHub Actions workflows; run a complete secret scan including Git history without exposing values.
5. Revisit the Android deprecation warnings and validate a signed release artifact in its release environment.

The current evidence supports passing tested components and reviewed privacy controls, but it does not establish full-system stability while database replay and container execution remain unverified.
