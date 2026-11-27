# NetSense - Rural Connectivity Intelligence

SYSTEM ARCHITECTURE & IMPLEMENTATION BLUEPRINT
NetSense
Privacy-Preserving Rural Connectivity Intelligence Platform with 4-Layer AI Diagnostics

Platform Name	NetSense (Rural Connectivity Intelligence)
Document Scope	End-to-End Architecture, Data Contract, 4-Layer AI Stack, Repository Map & 4-Phase Roadmap
Privacy Standard	Privacy-by-Architecture (7-Char Geohash, 15-Min UTC Bucket, Rotating Session ID, k-Anonymity)
Core Stack	Android (Kotlin / LiteRT), Supabase Edge (TypeScript), PostgreSQL/PostGIS, Python (XGBoost/GNN), React/Vite
Development Branch	phase1-foundation

Executive Overview
NetSense transforms fragmented, device-side mobile network telemetry into statistically rigorous, AI-diagnosed, and k-anonymous connectivity intelligence. Unlike conventional crowdsourced speed-test apps that log invasive raw GPS tracks, NetSense sanitizes location, time, and identity directly on the device edge—capturing discrete failure modes (network loss, no service, handover oscillation) and diagnosing physical dead zones versus tower congestion to guide rural infrastructure planning.


DOCUMENT CONTENTS
01	Executive Vision & Core Philosophy
02	Core Architectural Pillars & Their Importance
03	End-to-End System Architecture & Data Flow
04	Detailed 4-Layer AI Implementation Architecture
05	Complete Telemetry Data Contract (JSON Schema)
06	Updated Repository Structure
07	Four-Phase Stepwise Implementation Roadmap
08	Part-by-Part & Element-by-Element Operational Summary

 01  Executive Vision & Core Philosophy
NetSense is a privacy-preserving rural connectivity intelligence platform engineered to transform fragmented, device-side mobile network observations into statistically rigorous, AI-diagnosed, and k-anonymous connectivity evidence.
Unlike conventional crowdsourced speed-test applications that prioritize peak download throughput and rely on invasive background GPS tracking, NetSense is architected around reliability diagnostics and privacy-by-architecture. It captures discrete network failure modes (signal_sample, network_loss, no_service, network_transition) alongside radio-frequency (RF) metrics (rsrp, rssi, sinr, signal_dbm), sanitizes them at the device edge prior to transmission, validates them against strict cross-layer contracts, diagnoses root causes using machine learning and statistical confidence bounds, and renders actionable spatial intelligence on a map-oriented dashboard.
Core Architectural Guarantee
Raw GPS coordinates, exact observation timestamps, and persistent hardware identifiers (IMEI, IMSI, Android ID, Advertising ID) never leave the user's device and are strictly rejected at the ingestion boundary.

02  Core Architectural Pillars & Their Importance
2.1 Privacy-by-Architecture (Edge Sanitization)
How it Works: All identifying spatial, temporal, and device signals are stripped and transformed locally on the mobile client before any network payload is constructed:
•	Spatial Coarsening: Exact GPS coordinates are encoded into a 7-character base32 geohash (^[0-9b-hjkmnp-z]{7}$), grouping observations into coarse geographic cells rather than pinpointing a user's home or exact travel route.
•	Temporal Bucketing: Exact observation timestamps are floored to 15-minute UTC boundaries (e.g., 2026-10-03T10:14:52Z becomes 2026-10-03T10:00:00Z), preventing fine-grained movement reconstruction across consecutive cells.
•	Rotating Pseudonymous Sessions: A short-lived, randomly generated device_session_id (^[A-Za-z0-9_-]{8,64}$) links consecutive events within a brief diagnostic window (to detect handover oscillation) before rotating, eliminating cross-day user profiling.
•	k-Anonymity Enforcement: Public cell statistics are withheld from the dashboard API until a minimum contributor threshold (k distinct sessions) is met within a given cell and time window.
Why it is Important: Rural communities have low population density; in a sparsely populated village, even anonymized raw GPS tracks can be trivially re-identified to a specific household or farm. Enforcing coarsening at the edge eliminates server-side breach liability and establishes community trust.
2.2 Cross-Layer Contract Consistency
How it Works: A canonical JSON Schema (schemas/telemetry_event.schema.json, Draft 2020-12) defines exact field names, regex patterns, enums, and numerical bounds (rsrp: -140 to -40, rssi: -140 to 0, sinr: -30 to 50, signal_dbm: -140 to 0) with additionalProperties: false. Every layer—Kotlin Android models, Python synthetic generators, TypeScript Edge Function validators, PostgreSQL CHECK constraints, and OpenAPI specifications—mirrors this exact contract.
Why it is Important: Distributed telemetry pipelines fail silently when client field names drift from database constraints or analytics expectations. Contract parity guarantees deterministic validation and prevents corrupt RF readings from poisoning downstream ML models.
2.3 Failure-Mode Evidence Over Raw Signal Bars
How it Works: Standard signal bars obscure why a connection failed. NetSense separates continuous radio quality (signal_sample) from discrete state failures (network_loss, no_service, network_transition) and evaluates them using Wilson score lower bounds and configurable YAML thresholds.
Why it is Important: A rural highway corridor may display strong RSRP while experiencing constant network_transition drop-offs or severe SINR interference. Separating failure modes enables targeted infrastructure remediation rather than guesswork.
2.4 Privacy-Preserving Artificial Intelligence (4-Layer AI Stack)
How it Works: Rather than running opaque models on invasive user trajectories, NetSense embeds specialized AI components strictly on top of sanitized edge buffers, coarse geohash aggregates, and k-anonymous summaries.
Why it is Important: Rural telemetry is inherently sparse, noisy, and battery-constrained. AI elevates NetSense from a passive data logger into an intelligent diagnostic engine capable of classifying physical versus capacity bottlenecks, imputing unmeasured corridor gaps, conserving device battery, and translating RF statistics into plain-language insights for planners.
03  End-to-End System Architecture & Data Flow
The diagram below traces the complete lifecycle of a connectivity observation from edge radio capture through privacy transformation, contract validation, k-anonymous aggregation, AI diagnosis, and map visualization.
+------------------------------------------------------------------------------+
| 1. EDGE LAYER  (Android Kotlin App  /  Synthetic Scenario Simulator)         |
|  * Captures RF metrics (RSRP, RSSI, SINR, dBm) & radio state transitions     |
|  * [AI Layer 1: TinyML Adaptive Sampler] adjusts polling on RF slope drops   |
|  * Privacy Transform: 7-char Geohash + 15-min UTC Bucket + Rotating Session  |
|  * Offline Store-and-Forward Queue (Room DB) buffers events in dead zones    |
+--------------------------------------+---------------------------------------+
                                       |  HTTPS POST (Batch <= 500 events)
                                       v
+------------------------------------------------------------------------------+
| 2. INGESTION LAYER  (Supabase Edge Function: ingest-events)                  |
|  * Validates payload strictly against schemas/telemetry_event.schema.json    |
|  * Rejects payloads containing raw coordinates or undeclared properties      |
|  * Deduplicates idempotently via client-generated UUID (event_id)            |
|  * Returns HTTP 202 (acked_event_ids + rejected diagnostics), 400/413/422    |
+--------------------------------------+---------------------------------------+
                                       |  Idempotent Batch Upsert
                                       v
+------------------------------------------------------------------------------+
| 3. STORAGE & AGGREGATION LAYER  (PostgreSQL + PostGIS)                       |
|  * Persists validated events in `telemetry_events` with CHECK constraints    |
|  * Aggregates by (coarse_cell_id, event_time_bucket, network_type, operator) |
|  * Enforces k-anonymity filter (distinct sessions >= k) -> public_cell_stats |
+--------------------------------------+---------------------------------------+
                                       |  Scheduled / Triggered Batch Read
                                       v
+------------------------------------------------------------------------------+
| 4. ANALYTICS & AI INTELLIGENCE LAYER  (Python `rci-analytics`)               |
|  * Applies YAML rules (rules.yaml, thresholds.yaml) & Wilson lower bounds    |
|  * [AI Layer 2: Root-Cause Classifier (XGBoost)] -> Congestion vs Dead Zone  |
|  * [AI Layer 3: Spatiotemporal Forecaster (GNN / Isolation Forest)]          |
|  * Writes enriched diagnostic labels & confidence scores -> cell_diagnostics |
+--------------------------------------+---------------------------------------+
                                       |  REST / PostgREST / OpenAPI
                                       v
+------------------------------------------------------------------------------+
| 5. PRESENTATION LAYER  (React + TypeScript + Vite Map Dashboard)             |
|  * Renders coarse 7-char geohash polygons colored by reliability & cause     |
|  * Filters by operator_class, network_type (2G-5G), and time-of-day window   |
|  * [AI Layer 4: NL Evidence Copilot] answers planner queries over k-anon data|
+------------------------------------------------------------------------------+

04  Detailed 4-Layer AI Implementation Architecture
Strict AI Privacy Invariant
No AI model in NetSense may ever ingest raw GPS coordinates, persistent device identifiers, or unaggregated single-user records. All inference operates strictly on ephemeral edge buffers, k-anonymous aggregates, or coarse geohash graphs.

AI Layer	System Tier	Model Architecture	Core Function
1. Adaptive Sampler	Android Edge	Quantized TinyML (LiteRT, <50 KB)	Modulates RF polling rate to save battery while capturing failure bursts.
2. Root-Cause Classifier	Python Analytics	XGBoost / LightGBM + SHAP	Classifies congestion, dead zones, handover ping-pong & backhaul faults.
3. Spatiotemporal Forecaster	Python Analytics	Geohash GraphSAGE / Kriging + Isolation Forest	Imputes sparse rural corridors and detects sudden infrastructure outages.
4. Evidence Copilot	Dashboard / Edge	Structured RAG LLM over k-anon views	Translates cell statistics into cited, plain-language planner insights.

4.1 AI Component 1: Edge TinyML Adaptive Sampler (Android)
•	Module Path: android/app/src/main/java/com/netsense/rci/ml/AdaptiveSampler.kt

•	Model Type: Lightweight quantized Decision Tree / Multi-Layer Perceptron exported to TensorFlow Lite (LiteRT) (sampler_policy.tflite, < 50 KB).

•	Inputs: On-device sliding window of rolling RSRP slope (dRSRP/dt), rolling SINR slope (dSINR/dt), current network_type, motion state (stationary vs. moving), and battery level.

•	Output & Mechanism: Recommended polling interval between 5 seconds and 300 seconds. When stationary in a healthy cell, polling throttles to every 5 minutes to preserve battery. The instant RSRP/SINR exhibits a steep negative gradient or a handover initiates, the sampler triggers 5-second burst capture to record the exact precursor to a network_loss or no_service event.

4.2 AI Component 2: Automated Root-Cause Classifier (Python Analytics)
•	Module Path: analytics/src/rci/ml/root_cause.py
•	Model Type: Supervised Gradient Boosted Decision Trees (XGBoost / LightGBM), trained on labeled synthetic scenarios generated by simulator/ and calibrated against domain thresholds.
•	Feature Engineering: Computed per (coarse_cell_id, event_time_bucket): median & 10th-percentile RSRP/RSSI/SINR; event failure ratios (network_loss, no_service, network_transition divided by total events); intra-session transition frequency per unique device_session_id; and local diurnal solar hour.
•	Target Classes & Explainability: Outputs primary_root_cause, class probability distribution, and SHAP feature attributions across five diagnostic classes:
•	`healthy_coverage`: High RSRP, positive SINR, negligible failure ratios.
•	`tower_congestion`: Strong RSRP (> -95 dBm) paired with degraded SINR (< 0 dB) and elevated network_loss concentrated in peak evening buckets.
•	`coverage_dead_zone`: Weak RSRP (< -115 dBm) and persistent no_service / network_loss across all hours.
•	`handover_ping_pong`: Moderate RSRP with high intra-session network_transition oscillation (e.g., rapid 4G <-> 3G/2G switching) without sustained no_service.
•	`hardware_or_backhaul_fault`: Sudden sharp drop across all metrics compared to the cell's trailing 14-day baseline.
4.3 AI Component 3: Spatiotemporal Sparse-Cell Imputation & Anomaly Detection
•	Module Path: analytics/src/rci/ml/spatial_forecaster.py
•	Model Type: Spatial Graph Neural Network (GraphSAGE) or Distance-Weighted Kriging paired with an Isolation Forest for temporal anomaly detection.
•	Mechanism: Connects each 7-character geohash to its 8 immediate spatial neighbors to estimate connectivity reliability along under-sampled rural road corridors (strictly tagged as inferred_estimate rather than observed_k_anon). Simultaneously, the Isolation Forest monitors historical 15-minute cell series to flag sudden infrastructure outages (e.g., storm damage) versus predictable daily load curves.
4.4 AI Component 4: Natural-Language Evidence Copilot (Dashboard)
•	Module Path: supabase/functions/evidence-copilot/index.ts & dashboard/src/components/EvidenceCopilot.tsx
•	Model Type & Guardrail: Structured Retrieval-Augmented Generation (RAG) querying strictly public_cell_stats and cell_diagnostics (zero database permissions on telemetry_events).
•	Mechanism: Allows rural telecom planners and community advocates to ask plain-language questions (e.g., *"Which 4G corridors experience evening tower congestion versus true dead zones?"*) and receive concise, citation-backed diagnostic summaries referencing exact coarse_cell_id polygons.
05  Complete Telemetry Data Contract
Canonical Schema Path: schemas/telemetry_event.schema.json (JSON Schema Draft 2020-12). The schema strictly enforces additionalProperties: false to block undeclared or privacy-violating fields.
Field Name	Type	Req.	Validation Constraint / Enum	Privacy & Engineering Role
event_id	string (UUID)	Yes	RFC 4122 UUID v4	Client-generated key for idempotent deduplication at ingestion.
event_time_bucket	string (ISO-8601)	Yes	UTC floored to :00, :15, :30, :45	Prevents exact timestamp tracking while preserving diurnal load patterns.
coarse_cell_id	string	Yes	^[0-9b-hjkmnp-z]{7}$ (Base32)	Coarsens location to ~153m x 153m at the equator (varies by latitude).
event_type	enum	Yes	signal_sample, network_loss, no_service, network_transition	Distinguishes routine RF samples from discrete connectivity failures.
network_type	enum	Yes	unknown, 2g, 3g, 4g, 5g, wifi	Identifies radio access technology (RAT) and technology downgrades.
operator_class	string | null	No	^[a-z0-9_]{1,32}$	Normalized carrier label (e.g., operator_a) without exposing subscriber IMSI.
signal_dbm	number | null	No	Range: -140 to 0	Generic received signal power in dBm when RAT-specific metrics are absent.
rsrp	integer | null	No	Range: -140 to -40	Reference Signal Received Power (4G LTE / 5G NR coverage strength).
rssi	integer | null	No	Range: -140 to 0	Received Signal Strength Indicator (total wideband power + interference).
sinr	integer | null	No	Range: -30 to 50	Signal-to-Interference-plus-Noise Ratio (primary tower congestion signal).
device_session_id	string | null	No	^[A-Za-z0-9_-]{8,64}$	Rotating pseudonymous ID enabling intra-session handover analysis.

06  Updated Repository Structure
The monorepo isolates edge collection, schema contracts, ingestion, database migrations, statistical/AI analytics, and dashboard presentation into cleanly testable domains.
NetSense/
├── .github/workflows/
│   ├── analytics-ci.yml                 # Runs pytest, Ruff linting & ML unit tests
│   ├── android-ci.yml                   # Runs Gradle unit tests (Geohash, TimeBucket, Sampler)
│   ├── dashboard-ci.yml                 # Runs TypeScript typecheck & Vite production build
│   └── db-migrations.yml                # Validates SQL migrations against local PostGIS
├── analytics/
│   ├── pyproject.toml                   # Python package `rci-analytics` (PyYAML, xgboost, scipy)
│   ├── models/                          # Versioned model artifacts (.joblib / .onnx) & metadata
│   ├── src/rci/
│   │   ├── config/
│   │   │   ├── loader.py                # Loads & validates YAML rules and thresholds
│   │   │   ├── rules.yaml               # Deterministic evidence evaluation rules
│   │   │   └── thresholds.yaml          # k-anonymity floor, Wilson z-score, RF cutoffs
│   │   ├── evidence/
│   │   │   ├── stats.py                 # Wilson score intervals & k-anonymity aggregation
│   │   │   └── pipeline.py              # End-to-end batch scoring orchestrator
│   │   └── ml/
│   │       ├── features.py              # Aggregated RF & transition feature extraction
│   │       ├── root_cause.py            # XGBoost root-cause classifier + SHAP explainer
│   │       ├── train_root_cause.py      # Training script consuming simulator datasets
│   │       └── spatial_forecaster.py    # Geohash graph imputation & Isolation Forest detector
│   └── tests/
│       ├── test_config.py
│       ├── test_evidence_basics.py
│       └── test_ml_root_cause.py        # Verifies model determinism & privacy bounds
├── android/
│   ├── app/src/main/
│   │   ├── AndroidManifest.xml
│   │   ├── assets/sampler_policy.tflite # TinyML adaptive polling model (< 50 KB)
│   │   └── java/com/netsense/rci/
│   │       ├── MainActivity.kt
│   │       ├── ml/AdaptiveSampler.kt    # LiteRT inference on rolling RF gradient window
│   │       ├── privacy/
│   │       │   ├── Geohash.kt           # Encodes lat/lon to 7-char geohash on-device
│   │       │   ├── TimeBucket.kt        # Floors instant to 15-min UTC boundary
│   │       │   └── SessionRotator.kt    # Rotates pseudonymous session ID on schedule
│   │       ├── storage/OfflineQueueDb.kt# Encrypted Room DB for dead-zone store-and-forward
│   │       └── telemetry/
│   │           ├── RadioObserver.kt     # TelephonyManager callback listener
│   │           └── BatchUploader.kt     # WorkManager background sync (<= 500 events/batch)
│   └── app/src/test/java/com/netsense/rci/privacy/
├── dashboard/
│   └── src/
│       ├── App.tsx & main.tsx
│       ├── api/ (cells.ts, copilot.ts)  # Fetches k-anon stats, ML labels & copilot responses
│       ├── components/                  # FilterBar, CellDetailDrawer, EvidenceCopilot
│       └── map/CellMap.tsx              # Interactive polygon renderer for 7-char geohashes
├── docs/api/openapi.yaml                # OpenAPI 3.1 contract for ingestion & public APIs
├── infra/ (docker-compose.yml, Makefile)# Local PostgreSQL/PostGIS + Supabase Edge runtime
├── schemas/
│   ├── telemetry_event.schema.json      # Single source of truth JSON Schema (Draft 2020-12)
│   └── examples/                        # Valid JSON fixtures for cross-layer testing
├── simulator/
│   ├── generate.py                      # CLI generator for single events or scenario datasets
│   └── scenarios/ (engine.py, presets.yaml, README.md)
└── supabase/
    ├── migrations/
    │   ├── 20261001000000_telemetry_events_and_public_cell_stats.sql
    │   └── 20261101000000_cell_diagnostics_and_ml_outputs.sql
    ├── functions/
    │   ├── ingest-events/ (index.ts, validate.ts, validate_test.ts)
    │   └── evidence-copilot/ (index.ts) # Privacy-guarded LLM RAG endpoint
    └── seed.sql                         # Sample k-anonymous seed records for UI testing

07  Four-Phase Stepwise Implementation Roadmap
PHASE 1  |  Foundation, Contract Parity & Local Pipeline Verification
Objective: Establish a verified end-to-end local pipeline where synthetic events flow cleanly from simulator -> ingestion -> PostGIS -> deterministic analytics.

1.1  Environment & CI Hygiene: Configure .gitignore (excluding .venv/, node_modules/, __pycache__/, .env), verify the Python virtual environment (PyYAML, pytest, jsonschema), and ensure Docker Desktop's Linux engine is running.
1.2  Cross-Layer Contract Audit: Inspect schemas/telemetry_event.schema.json, supabase/functions/ingest-events/validate.ts, and supabase/migrations/20261001000000_telemetry_events_and_public_cell_stats.sql side-by-side to enforce identical regexes, enums, and numeric ranges.
1.3  Database & Ingestion Verification: Start local PostgreSQL/PostGIS via docker compose -f infra/docker-compose.yml up -d, apply migrations and seed.sql, and execute deno test on validate_test.ts.
1.4  End-to-End Smoke Test: Pipe python simulator/generate.py into /functions/v1/ingest-events, confirm HTTP 202 acknowledgement, verify duplicate event_id idempotency, and run python -m pytest analytics/tests -v.
PHASE 2  |  Synthetic Scenario Engine & AI Root-Cause Diagnostics
Objective: Expand synthetic telemetry generation to model realistic rural failure modes and train the core AI root-cause classifier.

2.1  Multi-Scenario Simulator: Extend simulator/generate.py with parameterized scenario presets (healthy_coverage, tower_congestion, coverage_dead_zone, handover_ping_pong) emitting multi-user, multi-bucket datasets with realistic RF distributions and rotating device_session_id sequences.
2.2  Feature Extraction Pipeline: Build deterministic feature transformers in analytics/src/rci/ml/features.py that group validated events by (coarse_cell_id, event_time_bucket) to compute RF percentiles, failure-mode ratios, and intra-session transition rates.
2.3  Root-Cause Classifier Training: Train an XGBoost/LightGBM classifier in train_root_cause.py, validate macro-F1 > 0.90 on held-out synthetic geohashes, export the versioned model artifact, and integrate SHAP explanation extraction.
2.4  Diagnostic Storage Migration: Create 20261101000000_cell_diagnostics_and_ml_outputs.sql to persist k-anonymous Wilson bounds alongside ML-predicted root causes and confidence scores in cell_diagnostics.
PHASE 3  |  Android Edge Client, Offline Resilience & TinyML Sampler
Objective: Complete the Android telemetry collector with on-device privacy transforms, dead-zone offline queuing, and battery-aware TinyML polling.

3.1  Telephony & Privacy Integration: Wire RadioObserver.kt (TelephonyManager callbacks) into Geohash.kt (precision 7), TimeBucket.kt (15-min UTC floor), and SessionRotator.kt. Discard raw GPS Location objects in memory immediately after encoding.
3.2  Offline Store-and-Forward Queue: Implement OfflineQueueDb.kt (Room SQLite) so no_service and network_loss events captured inside rural dead zones are persisted locally and flushed in batches (<= 500) via Android WorkManager once connectivity returns.
3.3  Edge TinyML Adaptive Sampler: Train a compact decision tree/MLP on RF slope transitions, convert to sampler_policy.tflite, bundle in android/app/src/main/assets/, and dynamically modulate polling intervals to conserve battery while capturing failure bursts.
3.4  Client Verification: Execute ./gradlew test assembleDebug and validate that serialized Android JSON payloads pass schemas/telemetry_event.schema.json with zero schema violations.
PHASE 4  |  Spatiotemporal Intelligence, Map Dashboard & Evidence Copilot
Objective: Deliver the interactive geospatial dashboard, sparse-cell graph imputation, privacy-guarded NL copilot, and production security hardening.

4.1  Spatial Graph & Anomaly Pipeline: Implement 8-neighbor geohash graph imputation in spatial_forecaster.py for sparse rural corridors (explicitly tagged as inferred_estimate) and Isolation Forest anomaly detection for sudden tower outages.
4.2  Interactive Map Visualization: Build dashboard/src/map/CellMap.tsx to render 7-character geohash polygons color-coded by Wilson reliability score or AI root-cause label, with filters for carrier (operator_class), RAT (2G-5G), and time window.
4.3  Natural-Language Evidence Copilot: Deploy supabase/functions/evidence-copilot and EvidenceCopilot.tsx over public_cell_stats so planners can query regional connectivity patterns in plain English without accessing raw event tables.
4.4  Security Hardening & Production Readiness: Enforce strict Edge Function authentication, verify PostgreSQL Row-Level Security (RLS) so public clients can only read k-anonymous views, and validate all four GitHub Actions CI workflows.
08  Part-by-Part & Element-by-Element Operational Summary
This summary explains how each individual module operates in concert from the moment a radio wave is measured on a rural road to the moment a planner inspects a diagnosed geohash cell on the dashboard.
8.1 Edge Capture & Privacy Elements (`android/` & `simulator/`)
•	RadioObserver.kt & AdaptiveSampler.kt: Listens to Android modem callbacks for RSRP, RSSI, SINR, and network state transitions. Feeds the last 5 readings into sampler_policy.tflite—sleeping for 5 minutes when signal is flat, or accelerating to 5-second burst sampling when SINR drops or a handover starts.
•	Geohash.kt: Converts the device's Location object into a 7-character base32 geohash string (e.g., tv2nz4y) and immediately drops the raw Location reference so exact coordinates never touch disk or logs.
•	TimeBucket.kt: Truncates Instant.now() down to the nearest 15-minute UTC boundary (minute - (minute % 15), seconds/nanos zeroed).
•	SessionRotator.kt: Generates a random alphanumeric device_session_id held only in volatile/encrypted memory and rotated on a rolling timer so multi-day travel trajectories cannot be stitched together.
•	OfflineQueueDb.kt & BatchUploader.kt: Persists events locally in Room SQLite during offline dead zones (critical because no_service events occur when upload is impossible) and flushes batches of up to 500 events via HTTPS POST once connectivity resumes.
8.2 Contract & Ingestion Elements (`schemas/` & `supabase/functions/ingest-events/`)
•	telemetry_event.schema.json: Acts as the single source of truth enforcing field types, regex patterns, numeric RF bounds, and additionalProperties: false.
•	validate.ts & index.ts: Parses single objects, arrays, or { "events": [...] } payloads up to 500 records. Each item is validated independently: malformed records populate the rejected array with field-level diagnostics, while valid records are upserted into PostgreSQL using ON CONFLICT (event_id) DO NOTHING for idempotency, returning HTTP 202 Accepted.
8.3 Storage & k-Anonymity Aggregation Elements (`supabase/migrations/` & `infra/`)
•	telemetry_events Table: Stores validated, privacy-transformed events with database-level CHECK constraints mirroring the JSON schema and composite indexes on (coarse_cell_id, event_time_bucket).
•	public_cell_stats View / Table: Aggregates observations by (coarse_cell_id, event_time_bucket, network_type, operator_class) and strictly enforces HAVING COUNT(DISTINCT device_session_id) >= k (e.g., k = 5), guaranteeing no isolated individual's telemetry is ever exposed publicly.
8.4 Statistical Evidence & AI Diagnostic Elements (`analytics/src/rci/`)
•	loader.py, rules.yaml & thresholds.yaml: Externalizes domain parameters (RSRP dead-zone cutoffs, k-anonymity minimums, Wilson z-scores) into version-controlled YAML rather than hardcoding magic numbers.
•	stats.py: Computes the Wilson score lower bound for failure rates, preventing a cell with 1 failure out of 1 sample (100% raw failure) from outranking a cell with 80 failures out of 100 samples (80% failure, high statistical confidence).
•	features.py & root_cause.py: Converts each k-anonymous cell-bucket into an RF + failure-rate feature vector and runs the trained XGBoost classifier to assign healthy_coverage, tower_congestion, coverage_dead_zone, or handover_ping_pong, accompanied by SHAP explanations.
•	spatial_forecaster.py: Constructs an 8-neighbor geohash graph to infer likely coverage gaps along unmeasured rural road segments between observed cells, tagging synthetic predictions clearly as inferred_estimate.
8.5 Visualization & Decision-Support Elements (`dashboard/` & `evidence-copilot/`)
•	api/cells.ts & map/CellMap.tsx: Queries public_cell_stats joined with cell_diagnostics, decodes each 7-character coarse_cell_id into its bounding-box polygon, and renders an interactive color-coded reliability/root-cause choropleth layer.
•	components/CellDetailDrawer.tsx: Clicking any geohash cell opens a diagnostic side panel displaying contributor counts, Wilson lower-bound reliability scores, RSRP/SINR distributions, and SHAP root-cause drivers.
•	components/EvidenceCopilot.tsx & evidence-copilot/index.ts: Enables rural telecom planners, researchers, and community advocates to query the k-anonymous dataset in plain English, converting complex RF distributions and statistical outputs into actionable infrastructure recommendations.
