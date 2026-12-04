-- WP12.B: Pipeline observability (analytics_runs), last-publication view, and atomic publication RPC.

create table if not exists public.analytics_runs (
  id bigserial primary key,
  started_at timestamptz not null default now(),
  finished_at timestamptz not null default now(),
  status text not null check (status in ('running', 'succeeded', 'failed')),
  method text not null check (method in ('rules', 'ml_model', 'ml')),
  model_version text,
  input_events integer not null default 0 check (input_events >= 0),
  published_stats integer not null default 0 check (published_stats >= 0),
  published_diagnostics integer not null default 0 check (published_diagnostics >= 0),
  retracted_slices integer not null default 0 check (retracted_slices >= 0),
  error_type text
);

alter table public.analytics_runs enable row level security;
revoke all on table public.analytics_runs from public, anon, authenticated;
grant all on table public.analytics_runs to service_role;
grant usage, select on sequence public.analytics_runs_id_seq to service_role;

drop policy if exists analytics_runs_service_role_all on public.analytics_runs;
create policy analytics_runs_service_role_all
  on public.analytics_runs
  for all
  to service_role
  using (true)
  with check (true);

create or replace view public.analytics_last_publication_v
with (security_invoker = false)
as
select
  max(finished_at) as last_successful_at,
  count(*) filter (where status = 'succeeded') as succeeded_runs,
  count(*) filter (where status = 'failed') as failed_runs
from public.analytics_runs;

revoke all on public.analytics_last_publication_v from public;
grant select on public.analytics_last_publication_v to anon, authenticated, service_role;

create or replace function public.publish_analytics_run(
  p_stats jsonb,
  p_diagnostics jsonb,
  p_method text,
  p_model_version text,
  p_input_events integer
)
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
declare
  v_stats_count integer := 0;
  v_diag_count integer := 0;
begin
  if jsonb_typeof(p_stats) = 'array' and jsonb_array_length(p_stats) > 0 then
    insert into public.public_cell_stats (
      coarse_cell_id,
      geohash_precision,
      window_start,
      window_end,
      network_type,
      operator_class,
      cell_geom,
      observation_count,
      distinct_session_count,
      rsrp_median,
      sinr_median,
      signal_failure_ratio,
      download_speed_median_mbps,
      latency_median_ms
    )
    select
      r.coarse_cell_id,
      r.geohash_precision,
      r.window_start,
      r.window_end,
      r.network_type,
      coalesce(r.operator_class, ''),
      st_geomfromewkt(r.cell_geom),
      r.observation_count,
      r.distinct_session_count,
      r.rsrp_median,
      r.sinr_median,
      r.signal_failure_ratio,
      r.download_speed_median_mbps,
      r.latency_median_ms
    from jsonb_to_recordset(p_stats) as r(
      coarse_cell_id text,
      geohash_precision smallint,
      window_start timestamptz,
      window_end timestamptz,
      network_type text,
      operator_class text,
      cell_geom text,
      observation_count integer,
      distinct_session_count integer,
      rsrp_median numeric,
      sinr_median numeric,
      signal_failure_ratio numeric,
      download_speed_median_mbps numeric,
      latency_median_ms numeric
    )
    on conflict (coarse_cell_id, window_start, window_end, network_type, operator_class)
    do update set
      geohash_precision = excluded.geohash_precision,
      cell_geom = excluded.cell_geom,
      observation_count = excluded.observation_count,
      distinct_session_count = excluded.distinct_session_count,
      rsrp_median = excluded.rsrp_median,
      sinr_median = excluded.sinr_median,
      signal_failure_ratio = excluded.signal_failure_ratio,
      download_speed_median_mbps = excluded.download_speed_median_mbps,
      latency_median_ms = excluded.latency_median_ms,
      updated_at = now();

    get diagnostics v_stats_count = row_count;
  end if;

  if jsonb_typeof(p_diagnostics) = 'array' and jsonb_array_length(p_diagnostics) > 0 then
    insert into public.cell_diagnostics (
      diagnostic_id,
      coarse_cell_id,
      analysis_window_start,
      analysis_window_end,
      classification,
      classification_method,
      evidence_strength,
      prediction_confidence,
      supporting_evidence,
      alternative_explanations,
      observation_count,
      distinct_session_count,
      privacy_threshold_met,
      evidence_source,
      model_version,
      requires_verification,
      generated_at
    )
    select
      d.diagnostic_id,
      d.coarse_cell_id,
      d.analysis_window_start,
      d.analysis_window_end,
      d.classification,
      d.classification_method,
      d.evidence_strength,
      d.prediction_confidence,
      coalesce(d.supporting_evidence, '[]'::jsonb),
      coalesce(d.alternative_explanations, '[]'::jsonb),
      d.observation_count,
      d.distinct_session_count,
      d.privacy_threshold_met,
      d.evidence_source,
      d.model_version,
      d.requires_verification,
      coalesce(d.generated_at, now())
    from jsonb_to_recordset(p_diagnostics) as d(
      diagnostic_id text,
      coarse_cell_id text,
      analysis_window_start timestamptz,
      analysis_window_end timestamptz,
      classification text,
      classification_method text,
      evidence_strength text,
      prediction_confidence numeric,
      supporting_evidence jsonb,
      alternative_explanations jsonb,
      observation_count integer,
      distinct_session_count integer,
      privacy_threshold_met boolean,
      evidence_source text,
      model_version text,
      requires_verification boolean,
      generated_at timestamptz
    )
    on conflict (diagnostic_id)
    do update set
      classification = excluded.classification,
      evidence_strength = excluded.evidence_strength,
      prediction_confidence = excluded.prediction_confidence,
      supporting_evidence = excluded.supporting_evidence,
      alternative_explanations = excluded.alternative_explanations,
      observation_count = excluded.observation_count,
      distinct_session_count = excluded.distinct_session_count,
      privacy_threshold_met = excluded.privacy_threshold_met,
      evidence_source = excluded.evidence_source,
      model_version = excluded.model_version,
      requires_verification = excluded.requires_verification,
      generated_at = excluded.generated_at;

    get diagnostics v_diag_count = row_count;
  end if;

  insert into public.analytics_runs (
    status,
    method,
    model_version,
    input_events,
    published_stats,
    published_diagnostics,
    retracted_slices
  ) values (
    'succeeded',
    p_method,
    p_model_version,
    p_input_events,
    v_stats_count,
    v_diag_count,
    0
  );

  return jsonb_build_object(
    'published_stats', v_stats_count,
    'published_diagnostics', v_diag_count
  );
end
$$;

revoke all on function public.publish_analytics_run(jsonb, jsonb, text, text, integer) from public, anon, authenticated;
grant execute on function public.publish_analytics_run(jsonb, jsonb, text, text, integer) to service_role;
