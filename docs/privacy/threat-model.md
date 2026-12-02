# NetSense Privacy Threat Model (Phase 1 Foundation)

> Status: Phase 1 engineering draft. Legal and community-governance review is required before production deployment.

## 1. Scope & Assets to Protect
NetSense collects crowdsourced mobile network observations in rural areas where population density may be low. The primary privacy-sensitive assets are:
- **Contributor location**: Where a device was when an observation occurred.
- **Contributor time**: Exact timestamps that could correlate with movement or daily routines.
- **Contributor identity / linkability**: Anything that links observations across days/weeks to a single person or handset.

## 2. Threat Actors & Attack Vectors
1. **Curious or adversarial dashboard user**:
   - Attempts to infer an individual's home, travel route, or carrier usage in a sparsely populated cell.
   - **Differencing attack**: Queries overlapping time windows or adjacent filters to isolate a single contributor's contribution.
2. **Compromised or over-privileged API / analytics consumer**:
   - Attempts to read raw `telemetry_events` rows or join on `device_session_id`.
3. **Network-level observer / server log exposure**:
   - Correlates client IP addresses, `User-Agent` strings, or raw request payloads with uploaded telemetry batches.
4. **Malicious contributor (data poisoning / Sybil)**:
   - Rotates `device_session_id` repeatedly to bypass minimum-contributor thresholds (`k = 10` policy) or fabricate dead zones/outages.

## 3. Architectural Controls (Implemented & Planned)
| Threat | Control | Current Status |
| :--- | :--- | :--- |
| Exact GPS exposure | On-device conversion to 7-char geohash (`^[0-9b-hjkmnp-z]{7}$`); schema & DB reject `latitude`/`longitude` (`additionalProperties: false`) | Enforced in schema, `ingest-events`, and PostgreSQL; Android client pending Phase 4 |
| Exact timestamp correlation | On-device flooring to 15-minute UTC boundaries; schema & DB `CHECK` constraints reject non-boundary timestamps | Enforced in schema, `ingest-events`, and PostgreSQL; Android client pending Phase 4 |
| Long-term device tracking | No IMEI/IMSI/Android ID; rotating pseudonymous `device_session_id` aligned with aggregation window | Enforced in schema; Android `SessionRotator` pending Phase 4 |
| Sparse rural cell re-identification | Minimum-contributor threshold (`distinct_session_count >= 10`) enforced in `public_cell_stats` RLS & table `CHECK`; geohash roll-up to 5/6 chars when unmet | Enforced in PostgreSQL RLS; roll-up pipeline in Phase 2 |
| Raw telemetry exposure | RLS enabled on `telemetry_events`; `PUBLIC`/`anon`/`authenticated` revoked; only `service_role` can read/insert | Enforced and verified in PostgreSQL |
| Gateway/log leakage | `ingest-events` does not log IP headers, `User-Agent`, or raw payloads | Verified in `index.ts`; hosted gateway log retention to be verified in deployment |
| Differencing & Sybil poisoning | Rate limiting, plausibility bounds, outlier filtering, and device attestation | Ephemeral rate limit in `index.ts`; full differencing/attestation controls planned in Phase 5 |

## 4. Residual Risks & Limitations
- A 7-character geohash (~150 m × 150 m near the equator) can still be identifying in sparsely populated areas if released without roll-up or minimum-contributor suppression.
- `distinct_session_count >= 10` is an upper bound on distinct people (since sessions rotate), not a formal $k$-anonymity proof.
- Crowdsourced data can still be skewed by device model, indoor/outdoor usage, and travel corridors.
