# NetSense Data Lifecycle (Collection to Deletion)

1. **Consent & Opt-In (Android)**: Collection is off by default (`ConsentStore.kt`). Passive monitoring requires explicit consent; active performance tests require a separate opt-in and daily MB cap (`PowerPolicy.kt`).
2. **On-Device Minimization**: Coordinates are encoded to a 7-char geohash (`Geohash.kt`), timestamps floored to 15-min UTC buckets (`TimeBucket.kt`), and `device_session_id` rotated every 60 minutes (`SessionRotator.kt`).
3. **Local Offline Queue**: Sanitized events are queued in Room (`QueueManager.kt`), auto-purged after 7 days, and wiped immediately on consent withdrawal (`onOptOutAndClearLocalQueue`).
4. **Ingestion & Storage**: `ingest-events` validates batches (<= 100 events, <= 256 KiB), deduplicates by `event_id`, and writes via `service_role`. `telemetry_events` has RLS enabled with zero `anon`/`authenticated` privileges.
5. **Protected Release (`k = 10`)**: `rollup_cells_for_privacy` rolls sparse 7-char cells up to 6 or 5 chars. Only groups meeting `distinct_session_count >= 10` are released to `public_cell_stats` and `cell_diagnostics` (enforced by SQL `CHECK` + RLS).
6. **Retention & Purge**: `purge_expired_telemetry_events(90)` deletes raw `telemetry_events` older than 90 days; aggregates and diagnostics are retained for 24 months per [data-retention.md](file:///c:/Users/rishu/GitHub/NetSense/docs/privacy/data-retention.md).
