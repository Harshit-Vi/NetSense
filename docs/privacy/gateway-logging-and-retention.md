# Hosted Gateway Logging & Retention Configuration

This document covers the operational controls that complement application-level privacy in `ingest-events` and PostgreSQL.

## 1. Hosted Gateway / Edge Function Log Hygiene
- **Application code**: [index.ts](file:///c:/Users/rishu/GitHub/NetSense/supabase/functions/ingest-events/index.ts) does not read or log `x-forwarded-for`, `x-real-ip`, `cf-connecting-ip`, `user-agent`, or raw telemetry payloads, and uses an ephemeral in-memory rate-limit counter.
- **Local Supabase config**: [config.toml](file:///c:/Users/rishu/GitHub/NetSense/supabase/config.toml) sets `[analytics] enabled = false`.
- **Hosted deployment checklist (manual/platform step)**:
  1. In the hosted Supabase project (or upstream reverse proxy / CDN), disable persistent client IP and `User-Agent` access logging on `/functions/v1/ingest-events`, or cap operational log retention to **7 days** per [data-retention.md](file:///c:/Users/rishu/GitHub/NetSense/docs/privacy/data-retention.md).
  2. Enforce rate limiting at the API gateway/WAF without persisting raw IP addresses beyond the sliding window.
  3. Confirm Edge Function environment variables do not enable verbose request-body debug logging.

## 2. 90-Day `telemetry_events` Purge Job
- Implemented in [20261115000000_telemetry_retention_purge.sql](file:///c:/Users/rishu/GitHub/NetSense/supabase/migrations/20261115000000_telemetry_retention_purge.sql):
  - `public.purge_expired_telemetry_events(retention_days integer default 90)` deletes rows older than `now() - make_interval(days => retention_days)`.
  - Execution is revoked from `PUBLIC`, `anon`, and `authenticated` and granted only to `service_role`.
  - Automatically schedules daily execution at `03:00 UTC` (`0 3 * * *`) via `pg_cron` when `pg_cron` is available (on plain local `postgis/postgis` containers without `pg_cron`, the migration safely skips scheduling and the function can be invoked directly by `service_role`).
