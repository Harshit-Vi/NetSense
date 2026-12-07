-- Behavioral privacy & constraint verification (rolled-back transaction).
-- Covers Appendix C checks: CHECK constraints, anon RLS/grants, ON CONFLICT upsert, and aggregate purge.

begin;

-- Seed one raw event and one eligible stats row as owner
insert into public.telemetry_events (
  event_id,
  event_time_bucket,
  coarse_cell_id,
  event_type,
  network_type,
  device_session_id
) values (
  '11111111-1111-4111-8111-111111111111',
  '2026-10-03T10:00:00Z',
  'tv2nz4z',
  'signal_sample',
  '4g',
  'sess_verify_001'
);

insert into public.public_cell_stats (
  coarse_cell_id,
  geohash_precision,
  window_start,
  window_end,
  network_type,
  operator_class,
  observation_count,
  distinct_session_count
) values (
  'tv2nz4z',
  7,
  '2026-10-03T10:00:00Z',
  '2026-10-03T11:00:00Z',
  '4g',
  '',
  20,
  12
);

-- 1, 2, 3: Sub-threshold / privacy_threshold_met=false inserts must fail CHECK constraints
do $$
begin
  begin
    insert into public.public_cell_stats (
      coarse_cell_id, geohash_precision, window_start, window_end,
      network_type, operator_class, observation_count, distinct_session_count
    ) values (
      'tv2nz4a', 7, '2026-10-03T10:00:00Z', '2026-10-03T11:00:00Z',
      '4g', '', 20, 3
    );
    raise exception 'Check 1 failed: sub-k public_cell_stats row was accepted';
  exception when check_violation then
    null;
  end;

  begin
    insert into public.cell_diagnostics (
      diagnostic_id, coarse_cell_id, analysis_window_start, analysis_window_end,
      classification, classification_method, evidence_strength, prediction_confidence,
      observation_count, distinct_session_count, privacy_threshold_met,
      evidence_source, requires_verification
    ) values (
      'diag_bad_k3', 'tv2nz4a', '2026-10-03T10:00:00Z', '2026-10-03T11:00:00Z',
      'coverage_dead_zone', 'rules', 'low', 0.5,
      20, 3, true, 'observed_aggregate', true
    );
    raise exception 'Check 2 failed: sub-k cell_diagnostics row was accepted';
  exception when check_violation then
    null;
  end;

  begin
    insert into public.cell_diagnostics (
      diagnostic_id, coarse_cell_id, analysis_window_start, analysis_window_end,
      classification, classification_method, evidence_strength, prediction_confidence,
      observation_count, distinct_session_count, privacy_threshold_met,
      evidence_source, requires_verification
    ) values (
      'diag_bad_flag', 'tv2nz4a', '2026-10-03T10:00:00Z', '2026-10-03T11:00:00Z',
      'coverage_dead_zone', 'rules', 'low', 0.5,
      20, 12, false, 'observed_aggregate', true
    );
    raise exception 'Check 3 failed: privacy_threshold_met=false row was accepted';
  exception when check_violation then
    null;
  end;

  -- 11: non-unknown connectivity_level_history row without evidence minimums must fail CHECK (F1.1)
  begin
    insert into public.connectivity_level_history (
      snapshot_date, cell_id, precision, network_type, operator_class,
      level, level_reason, observation_count, window_count, rules_version
    ) values (
      current_date, 'tsnek9', 6, '4g', '', 'strong', 'x', 1, 0, 'v1'
    );
    raise exception 'Check 11 failed: sub-evidence non-unknown history row accepted';
  exception when check_violation then
    null;
  end;
end
$$;

-- 4, 5, 6, 7: Verify anon role permissions and RLS visibility
set local role anon;

do $$
declare
  stats_visible integer;
begin
  begin
    perform count(*) from public.telemetry_events;
    raise exception 'Check 4 failed: anon was able to read telemetry_events';
  exception when insufficient_privilege then
    null;
  end;

  select count(*) into stats_visible from public.public_cell_stats;
  if stats_visible < 1 then
    raise exception 'Check 5 failed: anon saw % eligible public_cell_stats rows', stats_visible;
  end if;

  begin
    perform public.purge_expired_telemetry_events(1);
    raise exception 'Check 6 failed: anon was able to call purge_expired_telemetry_events';
  exception when insufficient_privilege then
    null;
  end;

  begin
    insert into public.public_cell_stats (
      coarse_cell_id, geohash_precision, window_start, window_end,
      network_type, operator_class, observation_count, distinct_session_count
    ) values (
      'tv2nz4b', 7, '2026-10-03T10:00:00Z', '2026-10-03T11:00:00Z',
      '4g', '', 20, 12
    );
    raise exception 'Check 7 failed: anon was able to insert into public_cell_stats';
  exception when insufficient_privilege then
    null;
  end;
end
$$;

reset role;

-- 8: PostgREST-style ON CONFLICT upsert updates in place
insert into public.public_cell_stats (
  coarse_cell_id, geohash_precision, window_start, window_end,
  network_type, operator_class, observation_count, distinct_session_count
) values (
  'tv2nz4z', 7, '2026-10-03T10:00:00Z', '2026-10-03T11:00:00Z',
  '4g', '', 25, 13
)
on conflict (coarse_cell_id, window_start, window_end, network_type, operator_class)
do update set
  observation_count = excluded.observation_count,
  distinct_session_count = excluded.distinct_session_count;

do $$
declare
  obs_count integer;
  purged_count integer;
begin
  select observation_count into obs_count
  from public.public_cell_stats
  where coarse_cell_id = 'tv2nz4z'
    and window_start = '2026-10-03T10:00:00Z'
    and window_end = '2026-10-03T11:00:00Z'
    and network_type = '4g'
    and operator_class = '';

  if obs_count <> 25 then
    raise exception 'Check 8 failed: expected updated observation_count=25, got %', obs_count;
  end if;

  -- 9: purge_expired_aggregates(24) on fresh rows (window_end is 2026-10-03, within 24 months of 2026-12)
  select public.purge_expired_aggregates(24) into purged_count;
  if purged_count <> 0 then
    raise exception 'Check 9 failed: expected 0 purged fresh aggregate rows, got %', purged_count;
  end if;

  -- 10: non-unknown connectivity_cell_levels row without evidence minimums must fail CHECK
  begin
    insert into public.connectivity_cell_levels (
      cell_id, precision, network_type, operator_class, level, level_reason,
      evidence_strength, observation_count, window_count, period_start, period_end,
      last_window_end, rules_version
    ) values (
      'tv2nz4z', 7, '4g', '', 'strong', 'strong_signal', 'low', 10, 1,
      '2026-09-05T12:00:00Z', '2026-10-05T12:00:00Z', '2026-10-01T03:00:00Z', 'conn-rules-v1'
    );
    raise exception 'Check 10 failed: sub-evidence non-unknown connectivity row accepted';
  exception when check_violation then
    null;
  end;

  -- 11: non-unknown connectivity_level_history row without evidence minimums must fail CHECK (F1.1)
  begin
    insert into public.connectivity_level_history (
      snapshot_date, cell_id, precision, network_type, operator_class,
      level, level_reason, observation_count, window_count, rules_version
    ) values (
      current_date, 'tsnek9', 6, '4g', '', 'strong', 'x', 1, 0, 'v1'
    );
    raise exception 'Check 11 failed: sub-evidence non-unknown history row accepted';
  exception when check_violation then
    null;
  end;
end
$$;

rollback;
