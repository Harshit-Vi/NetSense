# NetSense Privacy & DPDP / Legal Review Checklist (Draft)

> **Status:** `OWNER / LEGAL REVIEW REQUIRED` — engineering draft only.

## 1. Data Inventory & Minimization
- **On-device only (never transmitted):** precise GPS (`Location`), `ANDROID_ID`, IMEI/IMSI, MAC address.
- **Transmitted after explicit consent:** 7-char geohash (`coarse_cell_id`), 15-min UTC `event_time_bucket`, 60-min rotating `device_session_id`, normalized `network_type`, passive signal metrics (`rsrp`, `rssi`, `sinr`, `signal_dbm`).
- **Publicly exposed (`k >= 10`):** `public_cell_stats`, `cell_diagnostics`, `connectivity_cell_levels`, `connectivity_level_history`, `connectivity_region_counts_v`, `connectivity_trend_v`.

## 2. Retention & Rights Handling
- Local Room queue: max `1000` rows / `7` days; cleared immediately on consent withdrawal.
- Raw `telemetry_events`: `90` days (`purge_expired_telemetry_events(90)`).
- Public aggregates/levels/history: `24` months (`purge_expired_aggregates(24)`, `OD-4`, schedule off until approved).
- **Withdrawal limitation:** Already-uploaded events carry no stable user/device ID and cannot be isolated per person.

## 3. Legal / DPDP Act Readiness Checklist (Owner / Counsel Sign-Off)
- [ ] Confirm anonymized telemetry + `k >= 10` aggregate model qualifies outside personal data or document lawful notice/consent basis under applicable law (e.g., India DPDP Act 2023).
- [ ] Approve user-facing consent copy in `android/app/src/main/res/values/strings.xml` and `dashboard/public/privacy.html`.
- [ ] Approve residual risk note for prefix-sequence disclosure in `/cell-summaries?prefix=...` and Play Data Safety declarations.
