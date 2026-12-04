-- DESTRUCTIVE MIGRATION: OWNER APPROVAL REQUIRED BEFORE PUSHING TO PRODUCTION
-- Deletes legacy sub-threshold rows from public.cell_diagnostics and public.public_cell_stats.
-- Run supabase/scripts/preflight_destructive_cleanup.sql first to inspect affected row counts.

do $$
declare
  diag_delete_count integer;
  stats_delete_count integer;
begin
  select count(*) into diag_delete_count
  from public.cell_diagnostics
  where privacy_threshold_met = false or distinct_session_count < 10;

  select count(*) into stats_delete_count
  from public.public_cell_stats
  where observation_count < 15 or distinct_session_count < 10;

  raise notice 'Destructive privacy cleanup: deleting % cell_diagnostics row(s) and % public_cell_stats row(s).',
    diag_delete_count, stats_delete_count;
end
$$;

delete from public.cell_diagnostics
where privacy_threshold_met = false or distinct_session_count < 10;

delete from public.public_cell_stats
where observation_count < 15 or distinct_session_count < 10;
