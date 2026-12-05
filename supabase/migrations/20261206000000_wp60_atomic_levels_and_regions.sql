-- WP6.0: Atomic publication of connectivity_cell_levels & connectivity_level_history,
-- hardened history RLS, and server-side connectivity_region_counts_v.

-- 1. Enforce evidence floor on connectivity_level_history public reads (same as connectivity_cell_levels).
drop policy if exists connectivity_level_history_public_read on public.connectivity_level_history;
create policy connectivity_level_history_public_read
  on public.connectivity_level_history
  for select
  to anon, authenticated
  using (level = 'unknown' or (window_count >= 3 and observation_count >= 45));

-- 2. Server-side region counts view to eliminate 1,000-row client truncation.
create or replace view public.connectivity_region_counts_v
with (security_invoker = false)
as
select
  substr(cell_id, 1, 4) as prefix,
  count(*)::integer as cell_count,
  max(last_window_end) as last_window_end
from public.connectivity_cell_levels
where level = 'unknown' or (window_count >= 3 and observation_count >= 45)
group by substr(cell_id, 1, 4)
order by count(*) desc, substr(cell_id, 1, 4) asc;

revoke all on public.connectivity_region_counts_v from public;
grant select on public.connectivity_region_counts_v to anon, authenticated, service_role;

-- 3. Extend publish_analytics_run to atomically publish connectivity_cell_levels and daily history.
create or replace function public.publish_analytics_run(
  p_stats jsonb,
  p_diagnostics jsonb,
  p_method text,
  p_model_version text,
  p_input_events integer,
  p_levels jsonb,
  p_snapshot_date date default ((now() at time zone 'utc')::date)
)
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
declare
  v_stats_count integer := 0;
  v_diag_count integer := 0;
  v_levels_count integer := 0;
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

  if jsonb_typeof(p_levels) = 'array' and jsonb_array_length(p_levels) > 0 then
    insert into public.connectivity_cell_levels (
      cell_id,
      precision,
      network_type,
      operator_class,
      level,
      level_reason,
      evidence_strength,
      observation_count,
      window_count,
      period_start,
      period_end,
      last_window_end,
      rsrp_median,
      rsrq_median,
      sinr_median,
      drop_ratio,
      drop_ratio_lower_bound,
      rules_version,
      generated_at
    )
    select
      l.cell_id,
      l.precision,
      l.network_type,
      coalesce(l.operator_class, ''),
      l.level,
      l.level_reason,
      l.evidence_strength,
      l.observation_count,
      l.window_count,
      l.period_start,
      l.period_end,
      l.last_window_end,
      l.rsrp_median,
      l.rsrq_median,
      l.sinr_median,
      l.drop_ratio,
      l.drop_ratio_lower_bound,
      l.rules_version,
      coalesce(l.generated_at, now())
    from jsonb_to_recordset(p_levels) as l(
      cell_id text,
      precision smallint,
      network_type text,
      operator_class text,
      level text,
      level_reason text,
      evidence_strength text,
      observation_count integer,
      window_count integer,
      period_start timestamptz,
      period_end timestamptz,
      last_window_end timestamptz,
      rsrp_median numeric,
      rsrq_median numeric,
      sinr_median numeric,
      drop_ratio numeric,
      drop_ratio_lower_bound numeric,
      rules_version text,
      generated_at timestamptz
    )
    on conflict (cell_id, precision, network_type, operator_class)
    do update set
      level = excluded.level,
      level_reason = excluded.level_reason,
      evidence_strength = excluded.evidence_strength,
      observation_count = excluded.observation_count,
      window_count = excluded.window_count,
      period_start = excluded.period_start,
      period_end = excluded.period_end,
      last_window_end = excluded.last_window_end,
      rsrp_median = excluded.rsrp_median,
      rsrq_median = excluded.rsrq_median,
      sinr_median = excluded.sinr_median,
      drop_ratio = excluded.drop_ratio,
      drop_ratio_lower_bound = excluded.drop_ratio_lower_bound,
      rules_version = excluded.rules_version,
      generated_at = excluded.generated_at;

    get diagnostics v_levels_count = row_count;

    insert into public.connectivity_level_history (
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
    )
    select
      p_snapshot_date,
      l.cell_id,
      l.precision,
      l.network_type,
      coalesce(l.operator_class, ''),
      l.level,
      l.level_reason,
      l.observation_count,
      l.window_count,
      l.rsrp_median,
      l.sinr_median,
      l.drop_ratio_lower_bound,
      l.rules_version
    from jsonb_to_recordset(p_levels) as l(
      cell_id text,
      precision smallint,
      network_type text,
      operator_class text,
      level text,
      level_reason text,
      observation_count integer,
      window_count integer,
      rsrp_median numeric,
      sinr_median numeric,
      drop_ratio_lower_bound numeric,
      rules_version text
    )
    on conflict (snapshot_date, cell_id, precision, network_type, operator_class)
    do update set
      level = excluded.level,
      level_reason = excluded.level_reason,
      observation_count = excluded.observation_count,
      window_count = excluded.window_count,
      rsrp_median = excluded.rsrp_median,
      sinr_median = excluded.sinr_median,
      drop_ratio_lower_bound = excluded.drop_ratio_lower_bound,
      rules_version = excluded.rules_version,
      recorded_at = now();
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
    'published_diagnostics', v_diag_count,
    'published_levels', v_levels_count
  );
end
$$;

revoke all on function public.publish_analytics_run(jsonb, jsonb, text, text, integer, jsonb, date) from public, anon, authenticated;
grant execute on function public.publish_analytics_run(jsonb, jsonb, text, text, integer, jsonb, date) to service_role;

-- Keep 5-arg overload delegating to 7-arg function for backward compatibility.
create or replace function public.publish_analytics_run(
  p_stats jsonb,
  p_diagnostics jsonb,
  p_method text,
  p_model_version text,
  p_input_events integer
)
returns jsonb
language sql
security definer
set search_path = public
as $$
  select public.publish_analytics_run(p_stats, p_diagnostics, p_method, p_model_version, p_input_events, '[]'::jsonb);
$$;

revoke all on function public.publish_analytics_run(jsonb, jsonb, text, text, integer) from public, anon, authenticated;
grant execute on function public.publish_analytics_run(jsonb, jsonb, text, text, integer) to service_role;
