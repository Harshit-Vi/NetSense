# NetSense Operations Runbook

## 1. Routine Health Checks
- **Ingestion (`ingest-events`)**: Monitor HTTP `4xx`/`5xx` rates and `rejected_count` spikes (never log raw payloads or client IPs).
- **Analytics Worker**: Verify scheduled `python -m rci.reporting.diagnostics` exits `0` and updates `cell_diagnostics` within expected window freshness.
- **Retention**: Confirm `public.purge_expired_telemetry_events(90)` executes daily at `03:00 UTC` via `pg_cron`.

## 2. Incident Response & Rollback
- **Ingestion abuse / poisoning**: Tighten `RATE_LIMIT_PER_WINDOW` in `ingest-events`, redeploy previous Edge Function version via Supabase Dashboard, and inspect `rejected` counts.
- **Bad analytics model/rule release**: Revert `model_version` / `rules.yaml`, re-run `diagnostics.py` (idempotent upsert on `diagnostic_id`), and tag affected windows `requires_verification = true`.
- **Dashboard outage**: Roll back static deployment to previous release; live UI automatically displays explicit error + Retry state without showing stale demo fixtures.
- **Android regression**: Halt staged Play rollout and instruct users to pause collection in-app if needed.
- **Database recovery**: Restore from Supabase point-in-time / scheduled backup into staging first, verify `verify_deployment_privacy.sql`, then promote.
