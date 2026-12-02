-- Deployment privacy & retention verification script
-- Run against target PostgreSQL / Supabase database as postgres or service_role.

-- 1. Verify Row-Level Security is enabled on all telemetry and diagnostic tables
select
  c.relname as table_name,
  c.relrowsecurity as rls_enabled
from pg_class c
join pg_namespace n on n.oid = c.relnamespace
where n.nspname = 'public'
  and c.relname in ('telemetry_events', 'public_cell_stats', 'cell_diagnostics')
order by c.relname;

-- 2. Verify anon and authenticated have NO privileges on raw telemetry_events
select
  grantee,
  privilege_type
from information_schema.role_table_grants
where table_schema = 'public'
  and table_name = 'telemetry_events'
  and grantee in ('PUBLIC', 'anon', 'authenticated');

-- 3. Verify 90-day purge function exists
select
  routine_name,
  security_type
from information_schema.routines
where routine_schema = 'public'
  and routine_name = 'purge_expired_telemetry_events';

-- 4. Report pg_cron extension / job status if installed
select
  exists(select 1 from pg_extension where extname = 'pg_cron') as pg_cron_installed;
