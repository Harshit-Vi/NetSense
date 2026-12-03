-- WP1 Privacy Constraints Migration
-- Enforces k = 10 and minimum observation count at the database layer,
-- and adds a plain unique constraint on public_cell_stats for batch PostgREST upserts.

delete from public.cell_diagnostics
where privacy_threshold_met = false or distinct_session_count < 10;

alter table public.cell_diagnostics
  drop constraint if exists chk_diag_privacy_enforced;

alter table public.cell_diagnostics
  add constraint chk_diag_privacy_enforced
  check (privacy_threshold_met = true and distinct_session_count >= 10);

delete from public.public_cell_stats
where observation_count < 15 or distinct_session_count < 10;

alter table public.public_cell_stats
  drop constraint if exists chk_public_min_observations;

alter table public.public_cell_stats
  add constraint chk_public_min_observations
  check (observation_count >= 15);

update public.public_cell_stats
set operator_class = ''
where operator_class is null;

alter table public.public_cell_stats
  alter column operator_class set default '';

alter table public.public_cell_stats
  alter column operator_class set not null;

drop index if exists public.uq_public_cell_stats_slice;

alter table public.public_cell_stats
  drop constraint if exists uq_public_cell_stats_plain;

alter table public.public_cell_stats
  add constraint uq_public_cell_stats_plain
  unique (coarse_cell_id, window_start, window_end, network_type, operator_class);
