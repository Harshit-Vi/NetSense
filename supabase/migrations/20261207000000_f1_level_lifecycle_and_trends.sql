-- F1: Connectivity level history CHECK constraint, lifecycle purge, and trend view.

-- F1.1: Enforce identical evidence floor on connectivity_level_history.
alter table public.connectivity_level_history
  drop constraint if exists chk_connectivity_history_non_unknown_requires_evidence;

alter table public.connectivity_level_history
  add constraint chk_connectivity_history_non_unknown_requires_evidence
  check (level = 'unknown' or (window_count >= 3 and observation_count >= 45));

-- F1.5: Read-only trend view over approved connectivity_level_history snapshots.
create or replace view public.connectivity_trend_v
with (security_invoker = true)
as
select
  snapshot_date,
  cell_id,
  precision,
  network_type,
  operator_class,
  level,
  level_reason,
  observation_count,
  window_count,
  rsrp_median,
  sinr_median,
  drop_ratio_lower_bound,
  rules_version
from public.connectivity_level_history
where level = 'unknown' or (window_count >= 3 and observation_count >= 45)
order by snapshot_date desc, cell_id asc;

revoke all on public.connectivity_trend_v from public;
grant select on public.connectivity_trend_v to anon, authenticated, service_role;

-- F1.4: Extend purge_expired_aggregates to cover connectivity_cell_levels and connectivity_level_history.
-- Schedule remains disabled until explicit owner approval (OD-4).
create or replace function public.purge_expired_aggregates(retention_months integer default 24)
returns integer
language plpgsql
security definer
set search_path = public
as $$
declare
  stats_deleted integer;
  diags_deleted integer;
  levels_deleted integer;
  history_deleted integer;
  cutoff_ts timestamptz;
begin
  if retention_months < 1 then
    raise exception 'retention_months must be >= 1';
  end if;

  cutoff_ts := now() - make_interval(months => retention_months);

  delete from public.public_cell_stats
  where window_end < cutoff_ts;
  get diagnostics stats_deleted = row_count;

  delete from public.cell_diagnostics
  where analysis_window_end < cutoff_ts;
  get diagnostics diags_deleted = row_count;

  delete from public.connectivity_cell_levels
  where last_window_end < cutoff_ts;
  get diagnostics levels_deleted = row_count;

  delete from public.connectivity_level_history
  where snapshot_date < (cutoff_ts at time zone 'utc')::date;
  get diagnostics history_deleted = row_count;

  return stats_deleted + diags_deleted + levels_deleted + history_deleted;
end;
$$;

revoke all on function public.purge_expired_aggregates(integer) from public, anon, authenticated;
grant execute on function public.purge_expired_aggregates(integer) to service_role;
