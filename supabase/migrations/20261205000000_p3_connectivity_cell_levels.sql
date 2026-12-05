-- Phase P3 (ANA-20): Connectivity cell levels and snapshot history tables.

create table if not exists public.connectivity_cell_levels (
  id bigserial primary key,
  cell_id text not null check (cell_id ~ '^[0-9b-hjkmnp-z]{5,7}$'),
  precision smallint not null check (precision in (5, 6, 7) and char_length(cell_id) = precision),
  network_type text not null check (network_type in ('unknown', '2g', '3g', '4g', '5g', 'wifi')),
  operator_class text not null default '',
  level text not null check (level in ('weak', 'moderate', 'strong', 'unknown')),
  level_reason text not null,
  evidence_strength text not null check (evidence_strength in ('low', 'medium', 'high')),
  observation_count integer not null check (observation_count >= 0),
  window_count integer not null check (window_count >= 0),
  period_start timestamptz not null,
  period_end timestamptz not null,
  last_window_end timestamptz not null,
  rsrp_median numeric,
  rsrq_median numeric,
  sinr_median numeric,
  drop_ratio numeric check (drop_ratio is null or (drop_ratio >= 0 and drop_ratio <= 1)),
  drop_ratio_lower_bound numeric check (drop_ratio_lower_bound is null or (drop_ratio_lower_bound >= 0 and drop_ratio_lower_bound <= 1)),
  rules_version text not null,
  generated_at timestamptz not null default now(),

  constraint uq_connectivity_cell_levels_slice unique (cell_id, precision, network_type, operator_class),
  constraint chk_connectivity_non_unknown_requires_evidence check (
    level = 'unknown' or (window_count >= 3 and observation_count >= 45)
  )
);

create index if not exists idx_connectivity_cell_levels_prefix
  on public.connectivity_cell_levels (cell_id text_pattern_ops, network_type);

create index if not exists idx_connectivity_cell_levels_generated
  on public.connectivity_cell_levels (generated_at desc);

alter table public.connectivity_cell_levels enable row level security;
revoke all on table public.connectivity_cell_levels from public, anon, authenticated;
grant select on table public.connectivity_cell_levels to anon, authenticated;
grant all on table public.connectivity_cell_levels to service_role;
grant usage, select on sequence public.connectivity_cell_levels_id_seq to service_role;

drop policy if exists connectivity_cell_levels_public_read on public.connectivity_cell_levels;
create policy connectivity_cell_levels_public_read
  on public.connectivity_cell_levels
  for select
  to anon, authenticated
  using (level = 'unknown' or (window_count >= 3 and observation_count >= 45));

drop policy if exists connectivity_cell_levels_service_all on public.connectivity_cell_levels;
create policy connectivity_cell_levels_service_all
  on public.connectivity_cell_levels
  for all
  to service_role
  using (true)
  with check (true);

create table if not exists public.connectivity_level_history (
  id bigserial primary key,
  snapshot_date date not null,
  cell_id text not null check (cell_id ~ '^[0-9b-hjkmnp-z]{5,7}$'),
  precision smallint not null check (precision in (5, 6, 7)),
  network_type text not null check (network_type in ('unknown', '2g', '3g', '4g', '5g', 'wifi')),
  operator_class text not null default '',
  level text not null check (level in ('weak', 'moderate', 'strong', 'unknown')),
  level_reason text not null,
  observation_count integer not null check (observation_count >= 0),
  window_count integer not null check (window_count >= 0),
  rsrp_median numeric,
  sinr_median numeric,
  drop_ratio_lower_bound numeric,
  rules_version text not null,
  recorded_at timestamptz not null default now(),

  constraint uq_connectivity_history_day unique (snapshot_date, cell_id, precision, network_type, operator_class)
);

alter table public.connectivity_level_history enable row level security;
revoke all on table public.connectivity_level_history from public, anon, authenticated;
grant select on table public.connectivity_level_history to anon, authenticated;
grant all on table public.connectivity_level_history to service_role;
grant usage, select on sequence public.connectivity_level_history_id_seq to service_role;

drop policy if exists connectivity_level_history_public_read on public.connectivity_level_history;
create policy connectivity_level_history_public_read
  on public.connectivity_level_history
  for select
  to anon, authenticated
  using (true);

drop policy if exists connectivity_level_history_service_all on public.connectivity_level_history;
create policy connectivity_level_history_service_all
  on public.connectivity_level_history
  for all
  to service_role
  using (true)
  with check (true);
