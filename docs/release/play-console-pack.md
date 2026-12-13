# NetSense Play Console Release Pack (Drafts — Owner Review Required)

## 1. Foreground Service & Permission Declarations (`FOREGROUND_SERVICE_LOCATION`)
- **Justification:** NetSense collects passive cellular signal strength and coarse 7-character geohash cells only while the user explicitly starts monitoring via an ongoing persistent notification with a one-tap Stop control. Raw GPS coordinates never leave the device.
- **Manifest Permissions:**
  - `ACCESS_FINE_LOCATION` (+ `ACCESS_COARSE_LOCATION`): Used strictly on-device to compute 7-character geohash cells; raw coordinates are never persisted or uploaded.
  - `READ_PHONE_STATE`: Used solely to read cellular radio generation (`2g`/`3g`/`4g`/`5g`); never reads IMEI/IMSI or phone numbers.
  - `POST_NOTIFICATIONS`: Displays the ongoing foreground monitoring notification (`CollectionService`).

## 2. Google Play Data Safety Answers (Draft)
- **Location:** Approximate location only (converted on-device to ~150 m 7-char geohash before storage/upload; precise GPS never transmitted).
- **Device or other IDs:** None (uses ephemeral 60-minute rotating pseudonymous `device_session_id`).
- **Encryption in transit:** Yes (HTTPS enforced; `cleartextTrafficPermitted="false"`).
- **Data deletion:** Users can withdraw consent and delete the local queue immediately; uploaded aggregates are anonymous and purged on a 90-day rolling raw-telemetry schedule.

## 3. Target API Check (`OD-8`)
- Current `android/app/build.gradle.kts` sets `minSdk = 26`, `targetSdk = 34`, `compileSdk = 34`.
- **Owner Action (`OA-09`):** Verify current Google Play target API requirement (API 35 / Android 15 for new Play Console submissions) and bump `compileSdk`/`targetSdk` to `35` before store submission.

## 4. Testing Track Plan
1. **Internal testing** (team devices + `Gate G1` validation).
2. **Closed pilot** (consent-backed rural test group, 14 days).
3. **Open testing / Production** (after `OA-06`–`OA-10` evidence recorded).
