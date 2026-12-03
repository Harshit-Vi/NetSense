# Consent and Opt-Out Policy (Phase 1 Foundation)

> Status: Phase 1 engineering draft. Must undergo legal and local-community review before public release.

## 1. Informed Consent Principles
NetSense must never collect or upload network telemetry silently. Before any observation begins on Android (Phase 4), the user must receive a clear, plain-language explanation covering:
- **What is collected**: Coarse 7-character geohash cell, 15-minute UTC time bucket, network type (`2g`/`3g`/`4g`/`5g`/`wifi`), signal metrics (`signal_dbm`, `rsrp`, `rssi`, `sinr`), and optional performance measurements.
- **What is never collected**: Name, phone number, email, IMEI/IMSI/Android ID, contacts, browsing content, or exact GPS coordinates.
- **Why it is collected**: To build community-level connectivity maps and diagnostic evidence for rural coverage gaps.
- **Battery and data impact**: Passive monitoring is preferred; active throughput/latency tests consume mobile data and battery and must remain **explicitly opt-in** with a user-configurable data cap.

## 2. Granular User Controls (Required in Android Phase 4)
1. **Master Monitoring Toggle**: Users can pause or disable all telemetry collection at any time.
2. **Active Performance Test Opt-In**: Disabled by default; requires separate explicit consent and a monthly/daily MB cap.
3. **Background / Foreground Permission Clarity**: Any location permission must be requested with an in-app rationale explaining why Android requires `ACCESS_FINE_LOCATION` to read cellular radio metrics and derive the coarse geohash locally. If `ACCESS_FINE_LOCATION` is not granted, NetSense collects no telemetry.
4. **Local Queue Deletion**: Users can clear any unsent events stored in the local Room offline queue at any time.

## 3. Opt-Out & Withdrawal
- Turning off monitoring stops new event capture immediately and cancels scheduled `WorkManager` uploads.
- Because uploaded events use rotating 60-minute pseudonymous `device_session_id` values and no persistent user account or hardware identifier is stored, NetSense cannot retroactively identify or delete a specific user's already-uploaded rows in `telemetry_events` (retained for up to 90 days) or derived aggregates (retained for up to 24 months). This limitation is disclosed in the Android onboarding/consent UI.
