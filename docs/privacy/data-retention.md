# Data Retention & Deletion Policy (Phase 1 Foundation)

> Status: Phase 1 engineering draft. Retention windows are initial engineering defaults subject to governance approval.

## 1. Retention Schedule by Data Tier
| Data Store | Contents | Proposed Retention | Rationale |
| :--- | :--- | :--- | :--- |
| **Android Local Offline Queue (`Room`)** | Unsent sanitized `TelemetryEvent` records | Until uploaded, or max **7 days** (auto-purged if expired or user clears data) | Prevents stale uploads and respects device storage |
| **Raw Telemetry (`public.telemetry_events`)** | Validated, sanitized events (`coarse_cell_id`, 15-min UTC bucket, rotating `device_session_id`) | **90 days** rolling retention (scheduled purge) | Sufficient for seasonal/weekly aggregation and model retraining without accumulating long-term raw event history |
| **Public Aggregates (`public.public_cell_stats`)** | Threshold-gated (`distinct_session_count >= 10`) cell/window statistics | **24 months** (or longer for longitudinal rural coverage tracking) | Preserves historical connectivity trends without individual-level records |
| **Diagnostic Outputs (`cell_diagnostics`)** | Windowed classifications, SHAP summaries, confidence & evidence metadata | **24 months** | Supports auditability and model-version comparisons |
| **Edge Function / Gateway Logs** | Operational error counts (no IP addresses, no `User-Agent`, no raw telemetry payloads) | **7 days** max for operational debugging | Minimizes metadata exposure |

## 2. Deletion & Enforcement Mechanics
- **Late-arrival alignment**: `ingest-events` rejects `event_time_bucket` values older than 7 days (`DEFAULT_MAX_STALE_AGE_MS`), matching the local offline queue expiry.
- **Automated purge (Planned)**: A scheduled database job will delete `telemetry_events` rows where `event_time_bucket < now() - interval '90 days'`.
- **Suppression over release**: Any cell/window aggregate failing `distinct_session_count >= 10` is never written to `public_cell_stats` (or is rolled up to a 6- or 5-character geohash prefix before release).
