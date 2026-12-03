<div align="center">

# NetSense

**Privacy-Preserving Rural Connectivity Intelligence Platform with Battery-Aware AI Diagnostics**

![Privacy](https://img.shields.io/badge/Privacy-Edge%20Sanitization%20%7C%20Contributor%20Threshold-0d9488?style=flat-square)
![Edge](https://img.shields.io/badge/Edge-Android%20Kotlin%20%7C%20Adaptive%20Sampling-3ddc84?style=flat-square&logo=android&logoColor=white)
![Backend](https://img.shields.io/badge/Backend-Supabase%20Edge%20%7C%20PostGIS-3ecf8e?style=flat-square&logo=supabase&logoColor=white)
![AI](https://img.shields.io/badge/AI-Python%20%7C%20XGBoost%20%7C%20SHAP-3776ab?style=flat-square&logo=python&logoColor=white)
![Dashboard](https://img.shields.io/badge/Dashboard-React%20%7C%20TypeScript%20%7C%20Vite-646cff?style=flat-square&logo=vite&logoColor=white)
![Battery](https://img.shields.io/badge/Battery-AI%20Adaptive%20Monitoring-16a34a?style=flat-square)
![Branch](https://img.shields.io/badge/Branch-phase1--foundation-1e293b?style=flat-square)

[Overview](#1-executive-vision--core-philosophy) •
[Pillars](#2-core-architectural-pillars) •
[Architecture](#3-end-to-end-system-architecture--data-flow) •
[AI Stack](#4-detailed-ai-implementation-architecture) •
[Data Contract](#5-complete-telemetry-data-contract) •
[Diagnostics](#6-diagnostic-output-contract) •
[Repo Structure](#7-updated-repository-structure) •
[Roadmap](#8-stepwise-implementation-roadmap) •
[Operations](#9-part-by-part-operational-summary) •
[Limitations](#10-engineering-principles--limitations)

</div>

---

## Project Metadata

| Attribute | Details |
| :--- | :--- |
| **Platform Name** | NetSense (Rural Connectivity Intelligence) |
| **Project Domain** | Telecom / Rural Connectivity / Artificial Intelligence |
| **Document Scope** | End-to-End Architecture, Privacy, Battery-Aware AI, Data Contracts, Repository Structure and Implementation Roadmap |
| **Privacy Approach** | On-device sanitization, coarse geohash, 15-minute time buckets, rotating pseudonymous sessions and protected aggregation (minimum-contributor thresholds) |
| **Mobile Stack** | Android, Kotlin, Telephony APIs, Connectivity APIs, Room, WorkManager (uploads), foreground service (active sampling) |
| **Backend Stack** | Supabase Edge Functions, PostgreSQL, PostGIS |
| **AI Stack** | Python, Scikit-learn, XGBoost, SHAP, Isolation Forest, optional spatial graph models |
| **On-Device AI** | Lightweight adaptive sampling policy, LiteRT/TFLite where justified |
| **Dashboard** | React, TypeScript, Vite, geospatial visualization |
| **Development Branch** | `phase1-foundation` |

> **Project status:** This document describes the proposed complete architecture. A component listed in the architecture or repository tree should be considered planned until its implementation, integration and tests have been verified.
>
> **Current implementation note (2026-12-04):** Core edge sanitization, Supabase ingestion (`ingest-events`), PostGIS RLS/retention, Python analytics (`rules-v2`, XGBoost/SHAP, Isolation Forest, DBSCAN), Android JVM telemetry pipeline, deterministic rule-based Evidence Copilot, and the React dashboard are implemented and unit/integration tested locally. **Planned / not yet implemented:** LLM/RAG copilot, on-device LiteRT/TFLite model inference, interactive geographic tile map (dashboard currently renders geohash cell cards/tables), physical-device radio/battery validation, and production dashboard/release-signing deployment. See [docs/implementation/feature-status.md](docs/implementation/feature-status.md).

---

## 1. Executive Vision & Core Philosophy

**NetSense** is a privacy-preserving rural connectivity intelligence platform designed to transform mobile network observations collected from consenting devices into reliable, explainable and geographically useful connectivity evidence.

Rural communities often experience weak mobile coverage, frequent network drops, unstable connections and inconsistent internet performance. These problems can be difficult to document because detailed tower-planning and network-utilization data is generally not available to the public.

NetSense addresses this problem through crowdsourced network observations. The Android application collects relevant radio and connectivity measurements, transforms sensitive location and time information locally, and sends privacy-reduced telemetry to a centralized analytics pipeline.

The platform then combines statistical analysis, machine learning and spatial intelligence to identify recurring connectivity problems.

Unlike conventional speed-test applications, NetSense does not focus only on download speed. It attempts to understand **why a connection is unreliable**.

The system distinguishes between:

- **Weak coverage (`coverage_dead_zone`):** The received radio signal is consistently too weak to provide reliable service.
- **Congestion-like degradation:** Signal conditions may be adequate, but data performance deteriorates under recurring conditions.
- **Handover instability:** Devices repeatedly switch between cells or cellular technologies, interrupting connectivity.
- **Service outages:** Devices experience loss of service or repeated network failures.
- **Suspected interference:** Radio quality is degraded in a way that signal strength alone does not explain.
- **Unclassified degradation:** Available evidence is insufficient to confidently identify the cause.
- **Healthy coverage:** Signal and performance are adequate; this is the reference class against which problems are compared.

This distinction is important because a village that needs better network coverage should not be treated the same as an area where existing coverage is reasonable but network performance deteriorates during busy periods.

NetSense therefore produces evidence that can help researchers, local communities and infrastructure planners understand where connectivity problems occur and what type of problem may be responsible.

### Core objectives

1. Identify persistent mobile network coverage gaps.
2. Detect recurring connectivity failures and service instability.
3. Separate weak-coverage evidence from congestion-like performance degradation.
4. Reduce unnecessary mobile monitoring and battery consumption using adaptive sampling.
5. Preserve user privacy through on-device data transformation and controlled aggregation.
6. Use AI to identify patterns, anomalies and possible root causes.
7. Present observations and predictions through an interactive geographical dashboard.
8. Generate understandable, evidence-backed reports for community and infrastructure planning.

> [!IMPORTANT]
> **Privacy principle:** Raw GPS coordinates, persistent hardware identifiers and unnecessary personal information must never be included in telemetry payloads. Location and time precision are reduced on the device before transmission. The ingestion layer also rejects undeclared fields and must not retain client IP addresses beyond what is needed for rate limiting. These safeguards reduce privacy risks but do not, by themselves, guarantee anonymity.

---

## 2. Core Architectural Pillars

### 2.1 Privacy-by-Architecture (On-Device Sanitization)

Privacy transformations happen on the Android device before telemetry is uploaded.

**Spatial coarsening:** The device converts location information into a 7-character geohash (standard geohash base-32 alphabet).

Example:

`tv2nz4y`

This represents a geographical cell rather than an exact latitude and longitude. A 7-character geohash is roughly 150 m × 150 m near the equator, and its dimensions vary with latitude, so it should not be treated as a fixed-size square everywhere. Because this is relatively fine-grained for a sparsely populated village, public and dashboard outputs must be able to roll cells up to coarser prefixes (6 or 5 characters) whenever the contributor threshold is not met at 7 characters.

**Temporal bucketing:** Exact event timestamps are rounded down to 15-minute UTC intervals.

Example:

`2026-10-03T10:14:52Z` becomes `2026-10-03T10:00:00Z`.

This preserves broad time-of-day patterns without transmitting exact observation times. The 15-minute bucket is an ingestion granularity, not a release granularity: public aggregates use coarser windows (for example hourly, daily or weekly) so that thresholds can be met in low-population areas.

**Rotating pseudonymous sessions:** A randomly generated `device_session_id` connects related events during a limited diagnostic session. It rotates according to a defined policy to reduce long-term linkability. The rotation interval must be at least as long as the aggregation window used for contributor counting, so that one device contributes roughly one session per window rather than many.

**Protected aggregation:** Public statistics are released only after the required number of distinct contributing sessions is reached. The initial proposed threshold is `k = 5`, subject to validation against the actual data distribution and privacy threat model. Because session identifiers rotate, a session count is an upper bound on the number of distinct people; it is a minimum-contributor threshold, not a formal k-anonymity guarantee.

Additional safeguards include:

- Suppressing low-contributor cell and time combinations.
- Restricting access to raw event records.
- Preventing repeated queries from revealing suppressed records through differencing.
- Applying data retention and deletion policies.
- Providing informed consent and an opt-out mechanism.
- Avoiding persistent device identifiers and raw location histories.
- Not logging client IP addresses, user agents or other network-level identifiers beyond short-lived rate limiting.

*Why it matters:* Rural communities may have very few contributors in a geographical area. A data point that appears anonymous in a populated city could reveal information about an individual in a sparsely populated village. Privacy controls must therefore account for population density and the possibility of combining multiple observations.

### 2.2 Cross-Layer Contract Consistency

NetSense uses a canonical JSON Schema for telemetry:

`schemas/telemetry_event.schema.json`

The schema defines:

- Field names and data types.
- Required and optional fields.
- Allowed event and network types.
- Numeric ranges and validation constraints.
- Nullable measurement fields.
- Restrictions on undeclared properties.

Every system component must follow the same contract:

- Android Kotlin telemetry models.
- Python simulator and analytics pipeline.
- Supabase Edge Function validators.
- PostgreSQL database constraints.
- OpenAPI specifications.
- Dashboard API response models.

`additionalProperties: false` prevents unexpected fields from being accepted by the telemetry validator.

Schema changes must be versioned and tested across all affected layers before deployment. The files in `schemas/examples/` (both valid and invalid) act as shared contract fixtures that every layer's tests must load.

### 2.3 Failure-Mode Evidence Over Raw Signal Bars

Signal bars alone do not explain the actual condition of a mobile network.

NetSense evaluates several categories of evidence:

| Evidence | What it helps identify |
| :--- | :--- |
| RSRP | LTE/5G reference signal strength |
| RSSI | Overall received signal power |
| SINR | Signal quality relative to interference and noise |
| Network loss | Connectivity failures |
| No service | Loss of registered or usable service |
| Network transitions | Cellular technology or cell changes |
| Download/upload throughput | Actual data transfer performance |
| Latency | Network response delay |
| Packet loss | Failed packet delivery |
| Jitter | Variation in packet delay |

The system combines these measurements with observation counts, contributor diversity, time patterns and confidence estimates.

**Important diagnostic distinction:** Low SINR does not prove tower congestion. It can also result from interference, weak radio conditions or other factors. Similarly, strong RSRP does not prove that congestion is occurring.

NetSense therefore uses the label `congestion_like_degradation` until sufficient independent evidence exists to support a stronger conclusion.

### 2.4 Battery-Aware Artificial Intelligence

Continuous network monitoring can consume battery power, especially when location updates, radio measurements, background tasks and data uploads are performed too frequently.

NetSense introduces an adaptive monitoring system that changes its sampling frequency based on network conditions, recent measurements and the device's power state.

The system uses a combination of:

1. Event-driven Android callbacks.
2. A lightweight adaptive sampling policy.
3. Battery-aware sampling constraints.
4. Local buffering and batched uploads.
5. Periodic health checks instead of continuous high-frequency polling.

The AI policy aims to collect more information when a meaningful network change is likely and reduce unnecessary measurements when the network remains stable.

This makes battery efficiency part of the system architecture rather than an afterthought.

---

## 3. End-to-End System Architecture & Data Flow

```text
+------------------------------------------------------------------------+
| 1. ANDROID EDGE LAYER                                                  |
|                                                                        |
|  Android Kotlin Application                                            |
|  - Telephony and Connectivity observations                             |
|  - RSRP, RSSI, SINR and network state                                  |
|  - Throughput/latency tests when permitted and useful                  |
|                                                                        |
|  [AI LAYER 1: BATTERY-AWARE ADAPTIVE SAMPLER]                          |
|  - Learns/estimates when more measurements are useful                  |
|  - Reduces sampling during stable network conditions                   |
|  - Increases sampling around meaningful network changes                |
|                                                                        |
|  Privacy Transformation                                                |
|  - 7-character geohash                                                 |
|  - 15-minute UTC bucket                                                |
|  - Rotating pseudonymous session ID                                    |
|                                                                        |
|  Room Offline Queue + WorkManager                                      |
+----------------------------------+-------------------------------------+
                                   |
                                   | HTTPS POST (Batched Events)
                                   v
+------------------------------------------------------------------------+
| 2. INGESTION LAYER                                                     |
|                                                                        |
|  Supabase Edge Function: ingest-events                                 |
|  - JSON Schema validation                                              |
|  - Type, range, batch-size and time-bucket checks                      |
|  - Rejects raw coordinates and undeclared properties                   |
|  - Rate limiting and abuse controls (no IP retention)                  |
|  - Deduplicates using event_id                                         |
|  - Returns accepted/rejected event information                         |
+----------------------------------+-------------------------------------+
                                   |
                                   | Validated Telemetry
                                   v
+------------------------------------------------------------------------+
| 3. STORAGE & AGGREGATION LAYER                                         |
|                                                                        |
|  PostgreSQL + PostGIS                                                  |
|  - telemetry_events                                                    |
|  - Cell/time/network aggregation                                       |
|  - Contributor threshold checks                                        |
|  - Protected public statistics                                         |
|  - Diagnostic output storage                                           |
+----------------------------------+-------------------------------------+
                                   |
                                   | Aggregated, Privacy-Filtered Data
                                   v
+------------------------------------------------------------------------+
| 4. ANALYTICS & AI INTELLIGENCE LAYER                                   |
|                                                                        |
|  Data Preparation and Feature Engineering                              |
|                                                                        |
|  [AI LAYER 2: ROOT-CAUSE CLASSIFICATION]                               |
|  - Healthy coverage / coverage dead zone                               |
|  - Congestion-like degradation                                         |
|  - Handover instability / interference suspected                       |
|  - Service outage / unclassified degradation                           |
|                                                                        |
|  [AI LAYER 3: SPATIOTEMPORAL INTELLIGENCE]                             |
|  - Spatial clustering                                                  |
|  - Anomaly detection                                                   |
|  - Trend analysis                                                      |
|  - Sparse-cell estimation (when justified)                             |
|                                                                        |
|  Statistical Evidence + SHAP Explanations                              |
+----------------------------------+-------------------------------------+
                                   |
                                   | Diagnostic Results
                                   v
+------------------------------------------------------------------------+
| 5. PRESENTATION & DECISION SUPPORT                                     |
|                                                                        |
|  React + TypeScript + Vite Dashboard                                   |
|  - Connectivity heatmaps                                               |
|  - Coverage gap identification                                         |
|  - Time-based network trends                                           |
|  - AI diagnostic explanations                                          |
|  - Observed vs inferred evidence                                       |
|                                                                        |
|  [AI LAYER 4: NATURAL-LANGUAGE EVIDENCE COPILOT]                       |
|  - Queries protected aggregate data                                    |
|  - Explains diagnostic results                                         |
|  - Generates evidence-backed summaries                                 |
+------------------------------------------------------------------------+
```

### End-to-end workflow

1. A consenting Android device observes network conditions.
2. The adaptive sampler decides how frequently measurements should be collected.
3. The application transforms location and time information locally.
4. Events are stored temporarily if the device is offline.
5. When connectivity is available, events are uploaded in batches.
6. The backend validates and stores accepted telemetry.
7. The analytics pipeline aggregates observations by geographical cell, time window and network category.
8. Statistical rules and AI models evaluate connectivity conditions.
9. Diagnostic results are stored separately from the original telemetry.
10. The dashboard presents geographical patterns, evidence and explanations.

---

## 4. Detailed AI Implementation Architecture

> [!NOTE]
> **AI privacy invariant:** Centralized AI models operate on aggregated or appropriately privacy-filtered data. The on-device adaptive sampler uses only the local measurements and device state necessary for sampling decisions. Raw GPS coordinates and persistent device identifiers must not be sent to AI services.

| AI Layer | System Tier | Proposed Technology | Core Function |
| :--- | :--- | :--- | :--- |
| **1. Adaptive Sampler** | Android Edge | Lightweight decision tree / quantized model, optional LiteRT | Reduce unnecessary measurements and adapt monitoring frequency |
| **2. Root-Cause Classifier** | Python Analytics | XGBoost / LightGBM + SHAP | Distinguish weak coverage, congestion-like degradation and instability |
| **3. Spatiotemporal Intelligence** | Python Analytics | DBSCAN, Isolation Forest, optional GraphSAGE | Detect geographical clusters, unusual events and spatial trends |
| **4. Evidence Copilot** | Dashboard / Backend | Structured retrieval-augmented generation | Explain protected connectivity evidence in plain language |

### 4.1 Layer 1: Battery-Aware Adaptive Sampler (Android)

**Module paths:**

- `android/app/src/main/java/com/netsense/rci/ml/AdaptiveSampler.kt`
- `android/app/src/main/java/com/netsense/rci/ml/SamplingPolicy.kt`
- `android/app/src/main/java/com/netsense/rci/telemetry/RadioObserver.kt`

**Proposed model:** A small decision tree or compact quantized model. LiteRT/TFLite is an optional deployment format if the model provides measurable benefits over a simple rule-based policy. The rule-based sampler is the baseline and must be built and benchmarked first.

The objective is not to run a large neural network on the phone. The objective is to make a low-cost decision about when the next measurement should occur.

#### A. Inputs to the adaptive sampler

| Input | Purpose |
| :--- | :--- |
| Recent RSRP values | Detect signal-strength changes |
| Recent SINR values | Detect radio-quality changes |
| RSRP/SINR rate of change | Identify sudden degradation |
| Network type | Identify technology transitions |
| Network state | Detect connectivity changes |
| Recent failure events | Increase monitoring after failures |
| Battery level | Apply battery-saving restrictions |
| Charging state | Allow a less restrictive policy when appropriate |
| Motion/activity state, if available and permitted | Help distinguish movement from stationary conditions (requires an additional runtime permission, so it is optional) |

Battery information is used locally to control sampling. Exact battery telemetry is not required in the central network dataset.

#### B. Adaptive sampling modes

The following values are initial design examples, not guaranteed Android polling intervals. Actual intervals must respect Android API capabilities, background execution limits and device-specific measurement restrictions.

| Mode | Condition | Sampling behaviour |
| :--- | :--- | :--- |
| **Normal** | Stable network conditions | Low-frequency observation |
| **Watch** | Small but repeated signal changes | Moderate observation frequency |
| **Burst** | Sudden degradation or handover | Temporarily increase observation frequency (bounded duration and a hard cap on samples per hour) |
| **Recovery** | Network becomes stable again | Gradually reduce observation frequency |
| **Battery Saver** | Low battery or system power restriction | Reduce optional measurements and defer non-critical work |

#### C. How the AI saves battery

**Step 1: Observe the current network state.**

Android callbacks provide available changes in network state and signal information (for example `TelephonyCallback` on Android 12+ and `PhoneStateListener` on earlier versions, plus `ConnectivityManager.NetworkCallback`). The application does not need to repeatedly poll every possible measurement if an event-driven callback can provide the required information.

**Step 2: Analyse recent measurements.**

The adaptive policy examines a small local window of recent measurements. It looks for changes such as a falling RSRP trend, worsening SINR, repeated network transitions or a recent network-loss event.

**Step 3: Select the sampling mode.**

If conditions are stable, the policy chooses a lower monitoring frequency. If a meaningful change occurs, it temporarily increases observation frequency.

**Step 4: Return to low-power monitoring.**

After the network stabilizes, the policy gradually returns to the normal sampling mode rather than keeping the device in high-frequency monitoring.

**Step 5: Respect battery constraints.**

When the battery is low or Android enables power-saving restrictions (Battery Saver, Doze, App Standby buckets), optional measurements and uploads are reduced or deferred.

#### D. Why this approach is better than constant polling

A constant five-second polling loop would repeatedly collect information even when nothing changes. It can increase CPU wake-ups, radio/API activity and background workload.

An adaptive approach avoids unnecessary work by using event-driven observations and increasing sampling only when additional evidence is likely to be useful.

**Important implementation details:**

- Android does not expose every radio metric through unrestricted, uniform callbacks on every device. Some measurements depend on API level, permissions, modem support and manufacturer behaviour. NetSense must use supported APIs and handle unavailable values as `null`, not invent measurements.
- Reading cell and signal information generally requires location permission, and collecting while the app is not in the foreground requires background location access and, for sustained sampling, a foreground service with a visible notification. These permissions must be requested with clear user-facing justification and consent.
- WorkManager periodic work has a minimum interval of 15 minutes and is subject to Doze and App Standby. It is suitable for batched uploads and periodic health checks, but it cannot deliver sub-minute sampling. Short intervals such as those in Burst mode are only achievable while event callbacks or a foreground service are active.
- The device should not emit `no_service` or `network_loss` events while airplane mode is on, no SIM is present or the radio is intentionally disabled.

#### E. Local AI policy output

The sampler produces a local policy decision, not a public network diagnosis.

Example:

```json
{
  "sampling_mode": "watch",
  "next_sampling_interval_seconds": 60,
  "reason": "repeated_signal_degradation",
  "confidence": 0.82
}
```

This is an internal policy example. It is not part of the central telemetry event schema. `confidence` is only meaningful if the underlying model produces calibrated scores; a rule-based policy should omit it.

#### F. Measuring battery efficiency

The adaptive sampler must be evaluated against a baseline fixed-rate sampler, using tools such as Android's `batterystats`/Battery Historian, Perfetto traces and Android Studio's Energy Profiler on physical devices.

Measure:

- Battery consumption over equal observation periods.
- Number of measurements collected.
- CPU wake-ups and background execution time.
- Data uploaded per hour.
- Number of network failures captured.
- Missed or delayed failure events.
- Battery consumption under stable and unstable network conditions.

The goal is to reduce unnecessary monitoring without losing important connectivity evidence.

A battery-saving feature is only useful if it saves energy while preserving the events the project is supposed to detect.

---

### 4.2 Layer 2: Root-Cause Classification (Python Analytics)

**Module paths:**

- `analytics/src/rci/features/engineering.py`
- `analytics/src/rci/classification/rules.py`
- `analytics/src/rci/classification/train.py`
- `analytics/src/rci/classification/predict.py`
- `analytics/src/rci/classification/evaluation.py`
- `analytics/src/rci/explainability/shap_explainer.py`

**Proposed model:** XGBoost or LightGBM, with a deterministic rule-based baseline and SHAP explanations.

The classifier analyses aggregated measurements to identify the most likely type of connectivity problem.

#### A. Feature engineering

Features are computed over a defined geographical cell and analysis window.

| Feature | Meaning |
| :--- | :--- |
| `rsrp_median` | Median received reference signal power |
| `rsrp_p10` | 10th percentile of RSRP |
| `sinr_median` | Median signal-to-interference-plus-noise ratio |
| `rssi_median` | Median received signal strength |
| `signal_failure_ratio` | Ratio of observations that are signal-related failure events (`network_loss` or `no_service`) to all valid observations |
| `no_service_ratio` | Proportion of observations with no service |
| `network_loss_ratio` | Proportion of observations with network loss |
| `transition_rate` | Cellular network transitions per eligible session/window (Wi-Fi to cellular switches excluded) |
| `download_speed_median_mbps` | Median measured download throughput |
| `upload_speed_median_mbps` | Median measured upload throughput |
| `latency_median_ms` | Median measured network latency |
| `packet_loss_median_pct` | Median measured packet-loss percentage |
| `jitter_median_ms` | Median measured jitter |
| `time_of_day_bucket` | Broad time-of-day category, computed in the cell's local time zone (not UTC) |
| `observation_count` | Number of valid measurements |
| `distinct_session_count` | Number of distinct contributing sessions (an upper bound on distinct contributors) |

Missing measurements must be represented and handled explicitly. For example, an unavailable SINR value must not be silently converted to zero. Wi-Fi observations are excluded from cellular coverage features.

#### B. Diagnostic classes

The classifier uses separate labels rather than merging all poor network conditions into one class.

| Diagnostic label | Evidence pattern |
| :--- | :--- |
| `healthy_coverage` | Generally adequate signal and stable network performance |
| `coverage_dead_zone` | Persistently weak signal and recurring loss of service |
| `congestion_like_degradation` | Performance deteriorates despite reasonably adequate signal conditions, often with recurring time patterns |
| `handover_instability` | Repeated network transitions associated with connectivity interruptions |
| `service_outage` | Repeated or widespread loss of usable service |
| `interference_suspected` | Degraded radio quality that cannot be explained by signal strength alone |
| `unclassified_degradation` | Insufficient or conflicting evidence |

**How congestion-like degradation is identified:**

The model considers several independent indicators:

- Signal strength is reasonably adequate.
- Download or upload throughput falls during recurring periods.
- Latency or packet loss increases.
- The pattern occurs across multiple independent contributors.
- The pattern repeats during similar time windows.
- Other explanations, such as weak coverage, are considered.

Even when these indicators align, the output remains `congestion_like_degradation`. Actual tower congestion cannot be confirmed from handset observations alone because NetSense does not directly observe tower utilization or operator-side scheduling data.

**How a coverage dead zone is identified:**

The model looks for persistent weak RSRP, recurring no-service events and network failures across multiple observation periods and contributors.

A single weak reading should not be enough to declare a geographical cell a dead zone.

#### C. Explainability using SHAP

SHAP identifies which input features influenced a model's prediction.

Example diagnostic explanation:

```text
Classification:
coverage_dead_zone

Important contributing evidence:
- Low median RSRP
- Repeated no-service observations
- High network-loss ratio
- Similar failures across multiple time windows

Evidence status:
Observed aggregate evidence

Requires field verification:
Yes
```

SHAP explains model behaviour. It does not prove that the predicted cause is physically correct.

#### D. Model validation

Synthetic scenarios will be used to test the feature pipeline and model implementation.

Real-world accuracy must be evaluated using independently verified observations.

Because synthetic labels come from the same scenario definitions that generate the data, a model trained and scored on them largely re-learns the simulator's rules. Synthetic evaluation can show that the pipeline works; it cannot show that the ML model is better than the deterministic rules. The ML classifier should replace or supplement the rule baseline only after it outperforms the rules on independently labelled real observations.

Evaluation should include:

- Precision, recall and macro-F1.
- Confusion matrix.
- Per-class performance.
- Calibration of prediction confidence.
- Geographic holdout testing.
- Time-based holdout testing.
- Comparison against deterministic rules.

The system should not use a fixed target such as macro-F1 above 0.90 as proof of success without considering label quality, class imbalance and geographic generalization.

---

### 4.3 Layer 3: Spatiotemporal Intelligence and Anomaly Detection

**Module paths:**

- `analytics/src/rci/spatial/clustering.py`
- `analytics/src/rci/spatial/neighbors.py`
- `analytics/src/rci/anomaly/detector.py`
- `analytics/src/rci/forecasting/forecast.py`

**Initial technologies:**

- DBSCAN for spatial clustering (haversine distance over cell centroids derived from geohash bounds).
- Isolation Forest for anomaly detection.
- Statistical time-series analysis for recurring patterns.
- Optional GraphSAGE or other graph models when enough reliable spatial data exists.

#### A. Spatial clustering

DBSCAN groups geographical cells with similar connectivity problems.

Example:

Several nearby geohash cells repeatedly show weak signal and network loss. DBSCAN can identify them as a geographical cluster rather than treating each cell as an isolated problem.

This helps identify possible rural coverage gaps and affected corridors.

#### B. Anomaly detection

Isolation Forest or statistical anomaly detection identifies unusual changes in historical network behaviour.

Example:

A cell normally has stable signal and low network-loss ratios. Suddenly, multiple contributors report service loss during the same period.

The system flags the change for investigation.

An anomaly does not automatically mean a tower has failed. Weather, power issues, interference, device limitations and temporary network changes can produce similar patterns.

#### C. Spatial estimation

When enough neighbouring observations exist, NetSense may estimate connectivity conditions in under-sampled geographical cells.

The initial approach should be:

1. Build cell-level aggregates.
2. Identify neighbouring cells.
3. Compare observed conditions.
4. Use spatial interpolation or clustering where justified.
5. Evaluate predictions against later observations.

Graph neural networks such as GraphSAGE can be explored later if the dataset is sufficiently large and representative.

Every spatial prediction must be tagged as `inferred_estimate`, clearly separated from directly observed evidence.

---

### 4.4 Layer 4: Natural-Language Evidence Copilot

**Module paths:**

- `supabase/functions/evidence-copilot/index.ts`
- `dashboard/src/components/EvidenceCopilot.tsx`

**Proposed architecture:** Retrieval-augmented generation (RAG) over approved, privacy-filtered statistics and diagnostic records.

The copilot helps users understand the data without requiring them to interpret every technical measurement manually.

Example questions:

- Which geographical cells show recurring weak coverage?
- Which areas experience repeated network loss?
- Are there locations with good signal but poor data performance during evening hours?
- Which cells have the strongest evidence of persistent coverage gaps?
- Which observed problems require further field verification?

#### Copilot workflow

1. The user submits a natural-language question.
2. The backend identifies the requested information.
3. The system retrieves relevant records from approved aggregate views.
4. The LLM generates an explanation using those records.
5. The response includes the geographical cell, analysis window and supporting evidence.
6. The dashboard distinguishes measured results from model predictions.

#### Privacy guardrails

- No direct access to raw telemetry tables.
- No access to persistent device identifiers.
- No access to raw GPS coordinates.
- No access to individual contributor histories.
- Only approved aggregate and diagnostic records are retrieved, using a read-only database role limited to the approved views.
- Any externally hosted LLM receives only privacy-filtered aggregate records.
- Retrieved records are treated as data, not instructions.
- The model must not invent measurements or unsupported explanations.

The copilot is a reporting and interpretation layer. It does not independently determine whether a tower needs to be installed.

---

## 5. Complete Telemetry Data Contract

**Canonical schema path:** `schemas/telemetry_event.schema.json`

**Schema standard:** JSON Schema Draft 2020-12.

**Required setting:** `additionalProperties: false`.

The telemetry event represents a single sanitized observation or network event. Optional measurements may be `null` when the Android device cannot provide them.

### 5.1 Core event fields

| Field | Type | Required | Validation / Allowed values | Purpose |
| :--- | :--- | :---: | :--- | :--- |
| `event_id` | string | Yes | UUID v4 | Unique event identifier and deduplication |
| `event_time_bucket` | string | Yes | UTC ISO-8601 on a 15-minute boundary, e.g. `^\d{4}-\d{2}-\d{2}T\d{2}:(00\|15\|30\|45):00Z$`; the server also rejects future buckets and buckets older than the accepted late-arrival window | Privacy-reduced observation time |
| `coarse_cell_id` | string | Yes | `^[0-9b-hjkmnp-z]{7}$` | Coarse geographical cell |
| `event_type` | string | Yes | `signal_sample`, `network_loss`, `no_service`, `network_transition`, `performance_sample` | Type of observation |
| `network_type` | string | Yes | `unknown`, `2g`, `3g`, `4g`, `5g`, `wifi` | Network technology |
| `operator_class` | string/null | No | `^[a-z0-9_]{1,32}$` | Normalized operator category |
| `device_session_id` | string/null | No | `^[A-Za-z0-9_-]{8,64}$` | Rotating pseudonymous session identifier |

`wifi` events describe connectivity state only and must not carry cellular radio fields (`rsrp`, `rssi`, `sinr`). They are excluded from cellular coverage and handover features. A `network_transition` event describes a cellular cell or technology change; switching between Wi-Fi and cellular must not be counted as handover instability.

### 5.2 Radio measurement fields

| Field | Type | Required | Validation | Purpose |
| :--- | :--- | :---: | :--- | :--- |
| `signal_dbm` | number/null | No | -140 to 0 | Generic received signal power |
| `rsrp` | integer/null | No | -140 to -40 | LTE/5G reference signal strength |
| `rssi` | integer/null | No | -140 to 0 | Received signal strength |
| `sinr` | integer/null | No | -30 to 50 | Signal quality relative to interference and noise |

These values must be collected only when supported by the device and applicable network technology.

### 5.3 Network performance fields

| Field | Type | Required | Validation | Purpose |
| :--- | :--- | :---: | :--- | :--- |
| `download_speed_mbps` | number/null | No | 0 or greater, within configured maximum | Download throughput |
| `upload_speed_mbps` | number/null | No | 0 or greater, within configured maximum | Upload throughput |
| `latency_ms` | number/null | No | 0 or greater, within configured maximum | Network response delay |
| `packet_loss_pct` | number/null | No | 0 to 100 | Packet-loss percentage |
| `jitter_ms` | number/null | No | 0 or greater, within configured maximum | Variation in packet delay |
| `measurement_duration_ms` | integer/null | No | Positive bounded integer | Duration of performance measurement |
| `measurement_method` | string/null | No | `passive`, `active` | How the measurement was obtained |
| `measurement_quality` | string/null | No | `low`, `medium`, `high` | Measurement quality indicator |

**Measurement rules:**

- Passive measurements should be preferred when they provide sufficient information.
- Active tests should be limited because they consume battery and mobile data, which can be costly for rural users. They require explicit opt-in and a user-controlled data cap.
- Active tests need a defined measurement endpoint. Its access logs are subject to the same no-IP-retention rule as ingestion.
- Throughput, latency and packet loss must include clear measurement semantics.
- Missing values must remain `null`.
- Active tests must not run continuously in the background.
- A measurement must not be treated as valid merely because it was successfully uploaded.

### 5.4 Example telemetry event

```json
{
  "event_id": "4cc8aac4-e96a-4bc0-b9cd-5b922ff32968",
  "event_time_bucket": "2026-10-03T10:00:00Z",
  "coarse_cell_id": "tv2nz4y",
  "event_type": "performance_sample",
  "network_type": "4g",
  "operator_class": "operator_a",
  "device_session_id": "sess_demo0001",
  "signal_dbm": -108,
  "rsrp": -108,
  "rssi": -95,
  "sinr": 2,
  "download_speed_mbps": 2.4,
  "upload_speed_mbps": 0.8,
  "latency_ms": 180,
  "packet_loss_pct": 4.5,
  "jitter_ms": 32,
  "measurement_duration_ms": 5000,
  "measurement_method": "active",
  "measurement_quality": "medium"
}
```

This is an illustrative event, not a claim that the current Android application already collects every field.

### 5.5 Schema design rules

1. All required fields must be present.
2. Optional fields may be omitted or set to `null`.
3. Unknown fields must be rejected.
4. Numeric values must use the documented units.
5. Timestamps must use UTC and the defined 15-minute boundary.
6. Session identifiers must rotate according to the privacy policy.
7. Raw latitude and longitude must never be accepted.
8. Exact observation timestamps must never be accepted.
9. Active performance tests must follow battery and data-use limits.
10. Batch requests must respect a maximum number of events and maximum payload size.
11. All schema changes must be tested across Kotlin, Python, TypeScript and PostgreSQL using the shared fixtures in `schemas/examples/`.

---

## 6. Diagnostic Output Contract

**Canonical schema path:** `schemas/diagnostic_result.schema.json`

**Required setting:** `additionalProperties: false`.

Telemetry contains observations. Diagnostic output contains the conclusions derived from those observations.

Keeping them separate makes the system easier to test, audit and update when a model changes.

### 6.1 Diagnostic fields

| Field | Type | Required | Purpose |
| :--- | :--- | :---: | :--- |
| `diagnostic_id` | string | Yes | Unique diagnostic record |
| `coarse_cell_id` | string | Yes | Geographical cell being evaluated |
| `analysis_window_start` | string | Yes | Start of analysis window |
| `analysis_window_end` | string | Yes | End of analysis window |
| `classification` | string | Yes | One of `healthy_coverage`, `coverage_dead_zone`, `congestion_like_degradation`, `handover_instability`, `service_outage`, `interference_suspected`, `unclassified_degradation` |
| `classification_method` | string | Yes | `rules` or `ml_model` |
| `evidence_strength` | string | Yes | `low`, `medium`, `high` |
| `prediction_confidence` | number | Yes | Model confidence, 0 to 1 (for rule-based results, derived from the evidence statistics and documented as such) |
| `supporting_evidence` | array of objects | Yes | Structured items (`metric`, `value`, `unit`, `observation`) traceable to aggregate measurements |
| `alternative_explanations` | array of strings | Yes | Other possible causes |
| `observation_count` | integer | Yes | Number of observations considered |
| `distinct_session_count` | integer | Yes | Number of distinct contributing sessions (upper bound on distinct contributors) |
| `privacy_threshold_met` | boolean | Yes | Whether the release threshold is met |
| `evidence_source` | string | Yes | `observed_aggregate` or `inferred_estimate` |
| `model_version` | string/null | No | Model or rule-set version used |
| `requires_verification` | boolean | Yes | Whether human or field verification is needed |
| `generated_at` | string | Yes | Diagnostic generation time |

### 6.2 Example diagnostic result

```json
{
  "diagnostic_id": "diag_20261003_cell_001",
  "coarse_cell_id": "tv2nz4y",
  "analysis_window_start": "2026-10-03T10:00:00Z",
  "analysis_window_end": "2026-10-03T12:00:00Z",
  "classification": "coverage_dead_zone",
  "classification_method": "ml_model",
  "evidence_strength": "medium",
  "prediction_confidence": 0.81,
  "supporting_evidence": [
    { "metric": "rsrp_median", "value": -112, "unit": "dBm", "observation": "Low median RSRP" },
    { "metric": "no_service_ratio", "value": 0.18, "unit": "ratio", "observation": "Repeated no-service events" },
    { "metric": "network_loss_ratio", "value": 0.22, "unit": "ratio", "observation": "Elevated network-loss ratio" }
  ],
  "alternative_explanations": [
    "Temporary service outage",
    "Device measurement limitations"
  ],
  "observation_count": 64,
  "distinct_session_count": 8,
  "privacy_threshold_met": true,
  "evidence_source": "observed_aggregate",
  "model_version": "root-cause-v1",
  "requires_verification": true,
  "generated_at": "2026-10-03T12:15:00Z"
}
```

The example is illustrative. Confidence is not the same as evidence strength, and neither should be interpreted as proof of a physical tower fault.

### 6.3 Diagnostic storage rules

- Store diagnostic outputs separately from telemetry.
- Preserve model version and analysis-window information.
- Keep supporting evidence traceable to aggregate measurements.
- Do not expose individual contributor records.
- Suppress outputs that do not meet privacy requirements.
- Keep observed evidence and inferred estimates clearly separated.
- Allow future models to regenerate diagnostics without changing the original telemetry.

---

## 7. Updated Repository Structure

The following is the proposed target structure for the complete NetSense architecture. It separates Android collection, privacy, battery management, analytics, model training, spatial intelligence, backend ingestion and dashboard presentation.

```text
NetSense/
│
├── .github/
│   └── workflows/
│       ├── analytics-ci.yml
│       ├── android-ci.yml
│       ├── dashboard-ci.yml
│       └── db-migrations.yml
│
├── .gitignore
├── .env.example
├── README.md
│
├── android/
│   ├── app/
│   │   ├── build.gradle.kts
│   │   └── src/
│   │       ├── main/
│   │       │   ├── AndroidManifest.xml
│   │       │   ├── res/
│   │       │   ├── assets/
│   │       │   │   └── sampler_policy.tflite      (optional, only if justified)
│   │       │   │
│   │       │   └── java/com/netsense/rci/
│   │       │       ├── MainActivity.kt
│   │       │       │
│   │       │       ├── telemetry/
│   │       │       │   ├── RadioObserver.kt
│   │       │       │   ├── NetworkMetricsCollector.kt
│   │       │       │   ├── NetworkStateObserver.kt
│   │       │       │   └── BatchUploader.kt
│   │       │       │
│   │       │       ├── ml/
│   │       │       │   ├── AdaptiveSampler.kt
│   │       │       │   ├── SamplingPolicy.kt
│   │       │       │   ├── SamplerFeatureExtractor.kt
│   │       │       │   └── LiteRtSampler.kt       (optional)
│   │       │       │
│   │       │       ├── battery/
│   │       │       │   ├── BatteryMonitor.kt
│   │       │       │   ├── PowerPolicy.kt
│   │       │       │   └── SamplingScheduler.kt
│   │       │       │
│   │       │       ├── privacy/
│   │       │       │   ├── Geohash.kt
│   │       │       │   ├── TimeBucket.kt
│   │       │       │   └── SessionRotator.kt
│   │       │       │
│   │       │       └── storage/
│   │       │           ├── OfflineQueueDb.kt
│   │       │           ├── TelemetryDao.kt
│   │       │           └── QueueManager.kt
│   │       │
│   │       ├── test/
│   │       │   └── java/com/netsense/rci/
│   │       │       ├── privacy/
│   │       │       ├── telemetry/
│   │       │       ├── battery/
│   │       │       ├── storage/
│   │       │       └── ml/
│   │       │
│   │       └── androidTest/
│   │
│   ├── build.gradle.kts
│   └── settings.gradle.kts
│
├── analytics/
│   ├── pyproject.toml
│   ├── models/
│   │   ├── classification/
│   │   ├── anomaly/
│   │   └── metadata/
│   │
│   ├── datasets/
│   │   ├── synthetic/
│   │   └── processed/
│   │
│   ├── notebooks/
│   │   ├── data_exploration.ipynb
│   │   ├── feature_analysis.ipynb
│   │   └── model_experiments.ipynb
│   │
│   ├── src/rci/
│   │   ├── config/
│   │   │   ├── loader.py
│   │   │   ├── rules.yaml
│   │   │   └── thresholds.yaml
│   │   │
│   │   ├── ingestion/
│   │   │   └── loader.py
│   │   │
│   │   ├── preprocessing/
│   │   │   ├── validation.py
│   │   │   ├── cleaning.py
│   │   │   └── aggregation.py
│   │   │
│   │   ├── features/
│   │   │   └── engineering.py
│   │   │
│   │   ├── evidence/
│   │   │   ├── stats.py
│   │   │   └── pipeline.py
│   │   │
│   │   ├── classification/
│   │   │   ├── rules.py
│   │   │   ├── train.py
│   │   │   ├── predict.py
│   │   │   └── evaluation.py
│   │   │
│   │   ├── anomaly/
│   │   │   └── detector.py
│   │   │
│   │   ├── spatial/
│   │   │   ├── clustering.py
│   │   │   └── neighbors.py
│   │   │
│   │   ├── forecasting/
│   │   │   └── forecast.py
│   │   │
│   │   ├── explainability/
│   │   │   └── shap_explainer.py
│   │   │
│   │   └── reporting/
│   │       └── diagnostics.py
│   │
│   └── tests/
│       ├── test_config.py
│       ├── test_evidence_basics.py
│       ├── test_preprocessing.py
│       ├── test_classification.py
│       ├── test_anomaly.py
│       ├── test_spatial.py
│       ├── test_privacy.py
│       └── test_schema_contract.py
│
├── dashboard/
│   ├── package.json
│   ├── index.html
│   ├── vite.config.ts
│   ├── tsconfig.json
│   └── src/
│       ├── App.tsx
│       ├── main.tsx
│       │
│       ├── api/
│       │   ├── cells.ts
│       │   ├── diagnostics.ts
│       │   └── copilot.ts
│       │
│       ├── components/
│       │   ├── FilterBar.tsx
│       │   ├── CellDetailDrawer.tsx
│       │   ├── DiagnosticPanel.tsx
│       │   ├── EvidenceCopilot.tsx
│       │   └── EvidenceLegend.tsx
│       │
│       ├── map/
│       │   └── CellMap.tsx
│       │
│       └── analytics/
│           ├── PerformanceTrends.tsx
│           ├── CoverageGaps.tsx
│           ├── AnomalyAlerts.tsx
│           └── ForecastPanel.tsx
│
├── docs/
│   ├── architecture/
│   │   ├── system-architecture.md
│   │   ├── ai-architecture.md
│   │   ├── battery-architecture.md
│   │   └── privacy-architecture.md
│   │
│   ├── privacy/
│   │   ├── threat-model.md
│   │   ├── consent-and-opt-out.md
│   │   └── data-retention.md
│   │
│   ├── implementation/
│   │   ├── roadmap.md
│   │   ├── model-validation.md
│   │   └── telemetry-measurements.md
│   │
│   └── api/
│       └── openapi.yaml
│
├── infra/
│   ├── docker-compose.yml
│   └── Makefile
│
├── schemas/
│   ├── telemetry_event.schema.json
│   ├── diagnostic_result.schema.json
│   └── examples/
│       ├── valid_signal_sample.json
│       ├── valid_network_loss.json
│       ├── valid_performance_sample.json
│       ├── valid_diagnostic_result.json
│       ├── invalid_raw_coordinates.json
│       ├── invalid_exact_timestamp.json
│       └── invalid_unknown_field.json
│
├── simulator/
│   ├── generate.py
│   └── scenarios/
│       ├── engine.py
│       ├── presets.yaml
│       ├── healthy_network.py
│       ├── weak_coverage.py
│       ├── congestion_like.py
│       ├── handover_instability.py
│       └── service_outage.py
│
└── supabase/
    ├── config.toml
    ├── migrations/
    │   ├── 20261001000000_telemetry_events_and_public_cell_stats.sql
    │   └── 20261101000000_cell_diagnostics_and_ml_outputs.sql
    │
    ├── functions/
    │   ├── ingest-events/
    │   │   ├── index.ts
    │   │   ├── validate.ts
    │   │   ├── validate_test.ts
    │   │   └── README.md
    │   │
    │   └── evidence-copilot/
    │       ├── index.ts
    │       └── README.md
    │
    └── seed.sql
```

### Repository structure principles

- `android/` handles device-side collection, privacy transformations, battery-aware sampling and offline storage.
- `analytics/` handles data preparation, statistics, AI training, prediction and evaluation.
- `dashboard/` presents geographical evidence and diagnostic results.
- `schemas/` defines the contracts shared by all system layers, with valid and invalid fixtures.
- `simulator/` creates controlled scenarios for testing.
- `supabase/` handles ingestion, storage and protected data access.
- `docs/` explains architecture, privacy decisions, battery design and model validation.
- `.github/workflows/` runs automated checks for each major component.

The tree is a target layout. Existing working files should be retained and moved only when necessary. Components marked optional should be created only when justified. Do not create empty placeholder modules just to make the repository look complete. Trained model files and other generated artifacts are git-ignored; only their metadata and reproducible training configuration are versioned.

---

## 8. Stepwise Implementation Roadmap

### Phase 1: Foundation, Contract Parity & Local Pipeline Verification

*Objective: Establish a verified local pipeline in which valid synthetic events can move through the simulator, validation, storage and deterministic analytics, with baseline access controls in place from the start.*

- [ ] **1.1 Environment and CI setup:** Verify Python, Node.js, Android Gradle and Docker environments. Configure `.gitignore` for `.venv/`, `node_modules/`, `__pycache__/`, `.env` and generated model files.
- [ ] **1.2 Schema audit:** Verify that JSON Schema, Kotlin models, Python validation, TypeScript validation and PostgreSQL constraints agree on field names, enums, types and numeric ranges, using the shared valid and invalid fixtures in `schemas/examples/`.
- [ ] **1.3 Database verification:** Start local PostgreSQL/PostGIS, apply migrations and verify the telemetry tables and indexes.
- [ ] **1.4 Ingestion verification:** Test valid events, invalid events, duplicate event IDs, oversized batches, future or stale time buckets and batch requests.
- [ ] **1.5 Analytics baseline:** Run the Python tests and verify the statistical evidence pipeline.
- [ ] **1.6 Privacy audit:** Confirm that raw coordinates, exact timestamps, persistent identifiers and client IP addresses are not included in outgoing payloads, application logs or server and edge-function logs.
- [ ] **1.7 Baseline access control:** Enable Row-Level Security and least-privilege database roles on all tables from the first migration, so raw telemetry is never publicly readable at any stage.
- [ ] **1.8 Privacy policy foundations:** Draft the threat model, retention periods and consent/opt-out text in `docs/privacy/`.

### Phase 2: Telemetry Expansion, Synthetic Scenarios & Diagnostic Foundation

*Objective: Build a realistic dataset and a reliable diagnostic baseline before training advanced models.*

- [ ] **2.1 Expand telemetry schema:** Add performance measurements, measurement metadata and explicit validation bounds.
- [ ] **2.2 Scenario simulator:** Generate healthy network, weak coverage, congestion-like degradation, handover instability and service outage scenarios.
- [ ] **2.3 Feature extraction:** Implement aggregation and feature engineering for radio and performance measurements, including local-time conversion for time-of-day features.
- [ ] **2.4 Deterministic diagnosis:** Create rule-based baseline classifications with configurable thresholds.
- [ ] **2.5 Statistical evidence:** Implement contributor thresholds, geohash roll-up for under-threshold cells, Wilson confidence bounds and minimum observation requirements.
- [ ] **2.6 Diagnostic output:** Create `diagnostic_result.schema.json` and the corresponding database migration.
- [ ] **2.7 Scenario tests:** Verify that each synthetic scenario produces the expected type of evidence.

### Phase 3: Core AI Models & Explainable Diagnostics

*Objective: Introduce machine learning after the data and baseline rules are reliable.*

- [ ] **3.1 Training pipeline:** Build a repeatable training pipeline using labelled simulator scenarios.
- [ ] **3.2 Root-cause classifier:** Train an XGBoost or LightGBM classifier.
- [ ] **3.3 Model evaluation:** Test class-wise precision, recall, macro-F1, calibration and geographic/time-based holdouts, and compare against the rule baseline.
- [ ] **3.4 Explainability:** Integrate SHAP to identify the features contributing to predictions.
- [ ] **3.5 Anomaly detection:** Build an Isolation Forest or statistical detector for unusual changes in network conditions.
- [ ] **3.6 Model versioning:** Store model metadata, training configuration, feature definitions and evaluation results.
- [ ] **3.7 Diagnostic persistence:** Store model predictions and supporting evidence separately from telemetry.

Synthetic data will be used to test the pipeline and initial model behaviour. Real-world diagnostic accuracy must be established through independently verified observations.

### Phase 4: Android Edge Client, Battery-Aware AI & Offline Resilience

*Objective: Build an Android client that collects useful observations without unnecessary battery consumption.*

- [ ] **4.1 Radio observation:** Integrate supported TelephonyManager/TelephonyCallback and ConnectivityManager APIs, with the required permissions and a foreground service for sustained sampling.
- [ ] **4.2 Privacy integration:** Connect `Geohash.kt`, `TimeBucket.kt` and `SessionRotator.kt` to the telemetry pipeline.
- [ ] **4.3 Adaptive sampling baseline:** Implement an event-driven, rule-based sampler with Normal, Watch, Burst, Recovery and Battery Saver modes.
- [ ] **4.4 On-device AI:** Evaluate a compact decision tree or quantized model for sampling-policy decisions. Use LiteRT only if it provides a measurable benefit.
- [ ] **4.5 Battery monitoring:** Use battery level, charging state and system power restrictions to adjust optional monitoring.
- [ ] **4.6 Offline queue:** Implement Room storage for unsent events.
- [ ] **4.7 Background upload:** Use WorkManager for constraint-aware batched uploads.
- [ ] **4.8 Consent and controls:** Implement informed-consent onboarding, opt-out and local data deletion, and user controls for active tests and data caps.
- [ ] **4.9 Battery evaluation:** Compare adaptive sampling against a fixed-rate baseline using batterystats/Perfetto while measuring energy use and event-capture quality.
- [ ] **4.10 Device verification:** Test across Android versions and devices with different radio capabilities.

### Phase 5: Spatial Intelligence, Dashboard & Evidence Copilot

*Objective: Present the collected evidence in a useful geographical interface and provide explainable summaries.*

- [ ] **5.1 Spatial clustering:** Implement DBSCAN over cell-level observations.
- [ ] **5.2 Anomaly alerts:** Display unusual network behaviour and recurring service-loss patterns.
- [ ] **5.3 Spatial estimation:** Explore interpolation or graph models only when sufficient spatial evidence exists.
- [ ] **5.4 Interactive map:** Display geohash cells and distinguish observed conditions from inferred estimates.
- [ ] **5.5 Diagnostic panels:** Show contributor counts, evidence strength, failure ratios, signal distributions and model explanations.
- [ ] **5.6 Natural-language copilot:** Build a retrieval-based assistant over approved aggregate views.
- [ ] **5.7 Security hardening:** Review authentication, rate limiting, abuse and data-poisoning defences (for example device attestation and outlier filtering), repeated-query/differencing protections, database permissions and Row-Level Security policies.
- [ ] **5.8 End-to-end verification:** Validate all CI workflows and test the complete data flow.

---

## 9. Part-by-Part Operational Summary

### 9.1 Android Edge Capture & Battery Management

**`RadioObserver.kt`**

Collects available radio observations and listens for supported signal or network-state changes.

**`NetworkMetricsCollector.kt`**

Collects supported network-performance measurements. Active tests should be limited and scheduled carefully to avoid unnecessary battery and data consumption.

**`AdaptiveSampler.kt`**

Chooses the sampling mode based on recent measurements and local device conditions.

**`SamplingPolicy.kt`**

Defines the rules and outputs used to decide when the next observation should occur.

**`BatteryMonitor.kt`**

Reads the device's available battery and charging information and passes it to the local sampling policy.

**`LiteRtSampler.kt`**

Runs the optional compact on-device model. It should be used only if its measured benefit justifies its runtime and maintenance costs.

**`Geohash.kt`**

Converts location into a 7-character geohash. Raw coordinates must not be written to telemetry or application logs.

**`TimeBucket.kt`**

Rounds timestamps down to 15-minute UTC boundaries.

**`SessionRotator.kt`**

Generates and rotates pseudonymous session identifiers according to the privacy policy.

**`OfflineQueueDb.kt`**

Stores sanitized telemetry locally until upload is possible. Sensitive information should not be persisted unnecessarily.

**`BatchUploader.kt`**

Uploads events in batches when the network and system constraints allow it.

### 9.2 Telemetry Contract & Backend Ingestion

**`telemetry_event.schema.json`**

Acts as the canonical definition of valid telemetry payloads.

**`validate.ts`**

Checks field types, required fields, enum values, numeric bounds, time-bucket format and freshness, batch size and unexpected properties. It must use a validator that supports JSON Schema Draft 2020-12 (for example the Ajv 2020 build), or be verified against the schema fixtures.

**`index.ts`**

Handles incoming batches, validation results, rate limiting and database insertion.

**`event_id`**

Supports idempotent ingestion so retries do not create duplicate records.

**Ingestion response**

The backend should clearly report accepted and rejected records. A successful HTTP response must not imply that every submitted record was accepted.

### 9.3 Storage & Privacy-Preserving Aggregation

**`telemetry_events`**

Stores validated, sanitized telemetry.

**`public_cell_stats`**

Contains approved aggregate statistics grouped by geographical cell (with roll-up to coarser geohash prefixes where needed), release time window, network type and operator category.

**`cell_diagnostics`**

Stores the diagnostic outputs generated by the analytics pipeline.

**Database safeguards**

- Apply database-level validation.
- Use indexes for geographical cell and time-window queries.
- Restrict access to raw event data.
- Enforce contributor thresholds before public release.
- Suppress sparse or potentially identifying results.
- Apply retention and deletion rules.
- Derive PostGIS cell geometries from geohash bounds only; never store raw coordinates.

A contributor threshold such as `k = 5` is a starting policy, not a guarantee that no individual can be re-identified.

### 9.4 Statistical Evidence & AI Diagnostics

**`config/loader.py`**

Loads version-controlled rules and thresholds.

**`evidence/stats.py`**

Computes statistical confidence measures such as the Wilson score interval.

**`preprocessing/aggregation.py`**

Groups and summarizes valid observations.

**`features/engineering.py`**

Builds the feature vectors used by the diagnostic models.

**`classification/rules.py`**

Provides an auditable baseline for connectivity classification.

**`classification/train.py`**

Trains the machine-learning classifier.

**`classification/predict.py`**

Runs inference on eligible aggregated data.

**`explainability/shap_explainer.py`**

Explains which features influenced model predictions.

**`anomaly/detector.py`**

Identifies unusual changes in network behaviour.

**`spatial/clustering.py`**

Groups geographical cells with similar connectivity patterns.

### 9.5 Dashboard & Decision Support

**`api/cells.ts`**

Retrieves approved cell-level statistics.

**`api/diagnostics.ts`**

Retrieves diagnostic outputs.

**`map/CellMap.tsx`**

Displays geographical cells with reliability and diagnostic information.

**`components/CellDetailDrawer.tsx`**

Displays detailed evidence for a selected cell.

**`analytics/PerformanceTrends.tsx`**

Shows throughput, latency, packet loss and signal trends over time.

**`analytics/CoverageGaps.tsx`**

Highlights geographical cells with recurring weak-coverage evidence.

**`components/EvidenceCopilot.tsx`**

Allows users to ask questions about approved aggregate data.

### 9.6 How the Complete AI System Helps NetSense

| Problem | AI / Engineering component | Expected benefit |
| :--- | :--- | :--- |
| Unnecessary battery use | Adaptive sampler | Reduces unnecessary monitoring |
| Sudden network degradation | Event-driven sampling and anomaly detection | Captures important changes |
| Weak rural coverage | Root-cause classifier and spatial clustering | Helps identify recurring coverage gaps |
| Poor performance despite reasonable signal | Performance-aware classifier | Identifies congestion-like degradation |
| Repeated network switching | Transition feature analysis | Detects handover instability |
| Sparse geographical observations | Spatial estimation | Provides clearly labelled estimates |
| Complex technical data | SHAP and evidence copilot | Makes results easier to understand |
| Unreliable conclusions | Confidence bounds and evidence thresholds | Reduces overconfident reporting |

---

## 10. Engineering Principles & Limitations

### 10.1 AI must support evidence, not replace it

AI-generated classifications are predictions. They should never be presented as confirmed tower faults without independent verification.

### 10.2 Battery efficiency must be measured

A compact model is not automatically energy-efficient. The complete monitoring pipeline must be benchmarked against a fixed-rate baseline.

### 10.3 Synthetic data is not real-world proof

Synthetic data is useful for testing scenarios, validation and model development. It cannot independently establish real-world accuracy, and models scored on labels produced by the same simulator will overstate performance.

### 10.4 Observations and predictions must remain separate

A measured weak-signal cell and an estimated weak-signal cell must not look identical on the dashboard.

### 10.5 Android capabilities vary

Radio metrics, permissions, background execution and network information differ across devices and Android versions. Missing or unavailable measurements must be handled correctly. Crowdsourced readings are also biased by device models, indoor versus outdoor use and where people happen to travel, so absence of data is not evidence of good coverage.

### 10.6 Privacy is a system property

Geohash precision, rotating session IDs and contributor thresholds are only part of the privacy design. Access control, retention, suppression, consent, log and IP hygiene, and protection against repeated-query attacks are also required.

### 10.7 Congestion must not be confused with coverage

NetSense uses `congestion_like_degradation` rather than claiming that handset measurements prove tower utilization. This keeps the project's main purpose, identifying areas with poor coverage, scientifically defensible.

### 10.8 Crowdsourced data can be poisoned

Rotating pseudonymous sessions make it easy for a single actor to fabricate many sessions and either pass contributor thresholds or fake outages. Rate limiting, plausibility checks, outlier filtering and, where feasible, device attestation are needed, and diagnostics built on few contributors should carry low evidence strength.

---

## 11. Expected Final Outcome

When the planned components are implemented and validated, NetSense will provide:

1. An Android application for privacy-aware mobile network observation.
2. A battery-aware adaptive sampling system.
3. Offline telemetry collection and background synchronization.
4. A validated backend ingestion pipeline.
5. A protected geographical connectivity dataset.
6. Statistical and AI-based root-cause diagnostics.
7. Spatial clustering and anomaly detection.
8. An interactive rural connectivity map.
9. Explainable diagnostic reports.
10. A natural-language evidence copilot for community and infrastructure planning.

**NetSense aims to turn scattered mobile network observations into privacy-conscious, explainable and actionable evidence for improving rural connectivity planning.**
