-- WP2 Aggregate & Diagnostic Retention Function (D-6)
-- Deletes public_cell_stats and cell_diagnostics older than retention_months (default 24).
-- Schedule is disabled by default; owner enables via pg_cron when approved.

create or replace function public.purge_expired_aggregates(retention_months integer default 24)
returns integer
language plpgsql
security definer
set search_path = public
as $$
declare
  stats_deleted integer;
  diags_deleted integer;
begin
  if retention_months < 1 then
    raise exception 'retention_months must be >= 1';
  end if;

  delete from public.public_cell_stats
  where window_end < now() - make_interval(months => retention_months);
  get diagnostics stats_deleted = row_count;

  delete from public.cell_diagnostics
  where analysis_window_end < now() - make_interval(months => retention_months);
  get diagnostics diags_deleted = row_count;

  return stats_deleted + diags_deleted;
end;
$$;

revoke all on function public.purge_expired_aggregates(integer) from public, anon, authenticated;
grant execute on function public.purge_expired_aggregates(integer) to service_role;
