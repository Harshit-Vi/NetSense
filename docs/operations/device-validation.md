# NetSense Device & Field Validation Protocol (`Gate G1`)

## 1. Gate G1 — Real-Device Telemetry-to-Database Proof (`OA-06`)
1. Install `prodDebug` (or signed `prodRelease`) on a physical Android device with SIM + Location enabled.
2. Enable monitoring consent, grant `ACCESS_FINE_LOCATION`, `POST_NOTIFICATIONS`, and `READ_PHONE_STATE`.
3. Tap **Start Collection** and capture at least 5 minutes of passive radio samples.
4. Verify in local Inspector that `coarse_cell_id` is 7 chars, `rsrp`/`rssi`/`sinr` are non-null on cellular samples, and no raw `latitude`/`longitude` exist.
5. Wait for WorkManager upload (or tap **Sync Now**), then verify the row in Supabase `telemetry_events` (redacted `event_id` in `OA-06` evidence file).

## 2. Battery Benchmark (`OA-07`)
- Run 1-hour adaptive monitoring vs 1-hour fixed-interval baseline on the same device and record `adb shell dumpsys batterystats --charged com.netsense.rci`.
- **Important:** Never present simulated battery estimates as device-measured results.

## 3. Accessibility, Font Scale & Flaky Network (`OA-07`)
- Verify TalkBack navigation on Monitor, Map (`List` mode), Insights, and More.
- Verify 200% system font scaling without clipped primary actions.
- Verify offline queueing, Airplane-mode recovery, and `≥ 95%` valid-metric rate across a 1-hour `signal_sample` session.
