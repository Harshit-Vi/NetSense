# NetSense Privacy Policy (Draft for Legal & Community Review)

> **Status**: Engineering draft for legal and community governance review. Do not represent as final legal counsel.

## 1. Data Collected (Only After Explicit Consent)
- **Coarse geographical cell**: 7-character base-32 geohash (`coarse_cell_id`), computed on-device from location. Raw latitude and longitude are never stored, logged, or transmitted.
- **Coarse time bucket**: Event timestamps floored on-device to 15-minute UTC boundaries (`event_time_bucket`).
- **Rotating pseudonymous session ID**: Randomly generated `device_session_id` rotated every 60 minutes without persistent hardware identifiers.
- **Network & radio metrics**: Network technology (`2g`/`3g`/`4g`/`5g`/`wifi`), signal measurements (`signal_dbm`, `rsrp`, `rssi`, `sinr`), and connectivity events (`signal_sample`, `network_loss`, `no_service`, `network_transition`). Missing values remain `null`.

## 2. Data Never Collected
- Name, email address, phone number, contacts, or account credentials.
- Persistent hardware or advertising identifiers (`IMEI`, `IMSI`, `ANDROID_ID`, MAC address).
- Raw GPS coordinates or continuous location histories.
- Browsing history or application payload contents.

## 3. Contributor Threshold (`k = 10`) & Semantics
- Public aggregates (`public_cell_stats`) and diagnostics (`cell_diagnostics`) require at least **`k = 10` distinct `device_session_id` values** and **15 observations** before release.
- **Important limitation**: Because session IDs rotate, `distinct_session_count` is a count of **rotating sessions, not unique people**. A single device active across multiple rotation windows can contribute multiple sessions.

## 4. Retention, Opt-Out & Withdrawal
- **Local offline queue**: Unsent events are retained up to 7 days and deleted immediately when the user withdraws consent.
- **Raw telemetry (`telemetry_events`)**: Subject to a 90-day rolling purge (`purge_expired_telemetry_events(90)`).
- **Aggregates (`connectivity_cell_levels`, `connectivity_level_history`)**: Subject to `OD-4` 24-month retention (purge schedule disabled until owner approval).
- **Withdrawal limitation**: Turning off consent stops future collection and clears the local queue, but already-uploaded events cannot be retroactively isolated or deleted because NetSense stores no persistent user or device identifier.

## 5. Public Maps, Reports, Share & Local Exports
- **Map & Summary Queries (`/functions/v1/cell-summaries`)**: Clients request 4–5 character geohash prefixes (`prefix`) or coarse region counts (`mode=regions`). Note that requesting a specific 4–5 character prefix reveals the user's approximate queried region to the API server, even though no device GPS coordinates are sent.
- **Community Reports (`/functions/v1/generate-report`)**: Deterministic rule-based summaries over `k >= 10` aggregates with explicit `data_as_of`, `rules_version`, and caveats; no raw telemetry or LLM-invented claims.
- **Android Share & Inspector Exports**: Plain-text area share summaries exclude precise coordinates, session IDs, and device identifiers; local Inspector exports are user-initiated only from the on-device Room queue.
