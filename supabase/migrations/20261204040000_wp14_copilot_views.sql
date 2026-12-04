-- WP14 & WP14.B: Approved read-only Copilot views (structured SQL retrieval, latest non-superseded per slice).

create or replace view public.copilot_diagnostics_v
with (security_invoker = true)
as
select distinct on (
  coarse_cell_id,
  analysis_window_start,
  analysis_window_end,
  classification_method
)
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
from public.cell_diagnostics
where privacy_threshold_met = true
  and distinct_session_count >= 10
order by
  coarse_cell_id,
  analysis_window_start,
  analysis_window_end,
  classification_method,
  generated_at desc;

create or replace view public.copilot_cell_stats_v
with (security_invoker = true)
as
select
  coarse_cell_id,
  geohash_precision,
  window_start,
  window_end,
  network_type,
  observation_count,
  distinct_session_count,
  rsrp_median,
  sinr_median,
  signal_failure_ratio,
  download_speed_median_mbps,
  latency_median_ms,
  updated_at
from public.public_cell_stats
where distinct_session_count >= 10
  and observation_count >= 15;

revoke all on public.copilot_diagnostics_v from public;
revoke all on public.copilot_cell_stats_v from public;
grant select on public.copilot_diagnostics_v to anon, authenticated, service_role;
grant select on public.copilot_cell_stats_v to anon, authenticated, service_role;
