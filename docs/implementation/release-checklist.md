# NetSense Production Release Checklist

- [ ] All CI workflows pass (`analytics-ci.yml`, `android-ci.yml`, `dashboard-ci.yml`, `db-migrations.yml`).
- [ ] Staging E2E verification completed with synthetic/approved test data.
- [ ] `k = 10` RLS policies verified on `public_cell_stats` and `cell_diagnostics`; `telemetry_events` inaccessible to `anon`/`authenticated`.
- [ ] Hosted `pg_cron` 90-day purge (`netsense-purge-telemetry-90d`) verified active.
- [ ] Hosted gateway IP and `User-Agent` logging disabled or capped to 7 days.
- [ ] `dashboard/.env` has `VITE_DEMO_MODE=false` and no `service_role` key in browser bundle.
- [ ] Android `targetSdk` verified against current Google Play target API policy (currently `34` in `android/app/build.gradle.kts`; bump to API `35` / Android 15 if required for new Play Console submissions).
- [ ] Android release APK/AAB signed with owner-controlled keystore (outside git).
- [ ] Physical Android device `batterystats`/Perfetto benchmark recorded vs fixed-rate baseline.
- [ ] Database backup & non-production restore drill completed.
- [ ] Legal/community review of `docs/privacy/` and Play Data Safety declarations approved by project owner.
