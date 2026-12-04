-- Read-only preflight check before running 20261204020000_wp12_destructive_privacy_cleanup.sql
select
  (select count(*) from public.cell_diagnostics where privacy_threshold_met = false or distinct_session_count < 10) as cell_diagnostics_to_delete,
  (select count(*) from public.public_cell_stats where observation_count < 15 or distinct_session_count < 10) as public_cell_stats_to_delete;
