# NetSense Deployment Guide

## 1. Database & Edge Functions (Supabase)
1. Link target project: `supabase link --project-ref <project-ref>`
2. **Owner approval required for destructive cleanup:** before pushing `20261204020000_wp12_destructive_privacy_cleanup.sql`, run [preflight_destructive_cleanup.sql](../../supabase/scripts/preflight_destructive_cleanup.sql) and obtain explicit owner sign-off on the row counts.
3. Push migrations: `supabase db push --remote --yes`
3. Deploy functions:
   - `supabase functions deploy ingest-events --yes`
   - `supabase functions deploy evidence-copilot --yes`
4. Verify RLS & purge function: run [verify_deployment_privacy.sql](../../supabase/scripts/verify_deployment_privacy.sql) and confirm `pg_cron` job `netsense-purge-telemetry-90d` is active in the Supabase Dashboard.

## 2. Analytics Worker Container & Hourly Refresh (DEC-10)
Build and dry-run locally (pass `.env` at runtime, never bake secrets into the image):
```bash
docker build -f analytics/Dockerfile -t netsense-analytics:latest .
docker run --rm --env-file .env netsense-analytics:latest --dry-run
```
For production refresh, schedule the container **hourly** (matching 60-minute UTC windows) via your host scheduler (e.g. Cloud Scheduler, cron, or Kubernetes CronJob) and alert if `analytics_last_publication_v.last_successful_at` ages beyond 2 hours.

## 3. Web Dashboard
Configure `dashboard/.env` (`VITE_SUPABASE_URL`, `VITE_SUPABASE_ANON_KEY`, `VITE_DEMO_MODE=false`), then run:
```bash
npm --prefix dashboard run typecheck
npm --prefix dashboard test
npm --prefix dashboard run build
```
Deploy `dashboard/dist/` to your HTTPS static host.

## 4. Android Build
Run unit tests:
- Linux/macOS: `cd android && ./gradlew test --no-daemon`
- Windows PowerShell: `cd android; .\gradlew.bat test --no-daemon`

For release APK/AAB, configure owner-controlled keystore properties outside version control and run `./gradlew bundleRelease` (or `.\gradlew.bat bundleRelease`).
