-- NetSense Phase 2 Migration: Diagnostic Outputs
-- Stores cell-level diagnostic conclusions separately from raw telemetry_events.

create table if not exists public.cell_diagnostics (
  id bigserial primary key,
  diagnostic_id text not null unique,
  coarse_cell_id text not null,
  analysis_window_start timestamptz not null,
  analysis_window_end timestamptz not null,
  classification text not null,
  classification_method text not null,
  evidence_strength text not null,
  prediction_confidence numeric not null,
  supporting_evidence jsonb not null default '[]'::jsonb,
  alternative_explanations jsonb not null default '[]'::jsonb,
  observation_count integer not null,
  distinct_session_count integer not null,
  privacy_threshold_met boolean not null,
  evidence_source text not null,
  model_version text,
  requires_verification boolean not null,
  generated_at timestamptz not null default now(),

  constraint chk_diag_cell_id_geohash check (
    coarse_cell_id ~ '^[0-9b-hjkmnp-z]{5,7}$'
  ),
  constraint chk_diag_window_order check (
    analysis_window_end > analysis_window_start
  ),
  constraint chk_diag_classification check (
    classification in (
      'healthy_coverage',
      'coverage_dead_zone',
      'congestion_like_degradation',
      'handover_instability',
      'service_outage',
      'interference_suspected',
      'unclassified_degradation'
    )
  ),
  constraint chk_diag_method check (
    classification_method in ('rules', 'ml_model')
  ),
  constraint chk_diag_strength check (
    evidence_strength in ('low', 'medium', 'high')
  ),
  constraint chk_diag_confidence check (
    prediction_confidence >= 0 and prediction_confidence <= 1
  ),
  constraint chk_diag_counts check (
    observation_count >= 0 and distinct_session_count >= 0
  ),
  constraint chk_diag_evidence_source check (
    evidence_source in ('observed_aggregate', 'inferred_estimate')
  )
);

create index if not exists idx_cell_diagnostics_cell_window
  on public.cell_diagnostics (coarse_cell_id, analysis_window_start, analysis_window_end);

create index if not exists idx_cell_diagnostics_classification
  on public.cell_diagnostics (classification, evidence_source);

alter table public.cell_diagnostics enable row level security;
revoke all on table public.cell_diagnostics from public, anon, authenticated;
grant select on table public.cell_diagnostics to anon, authenticated;
grant all on table public.cell_diagnostics to service_role;
grant usage, select on sequence public.cell_diagnostics_id_seq to service_role;

drop policy if exists cell_diagnostics_public_read on public.cell_diagnostics;
create policy cell_diagnostics_public_read
  on public.cell_diagnostics
  for select
  to anon, authenticated
  using (privacy_threshold_met = true and distinct_session_count >= 10);

drop policy if exists cell_diagnostics_service_role_all on public.cell_diagnostics;
create policy cell_diagnostics_service_role_all
  on public.cell_diagnostics
  for all
  to service_role
  using (true)
  with check (true);
