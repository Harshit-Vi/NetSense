-- WP17.B: Verify canonical telemetry contract fixtures directly against public.telemetry_events CHECKs.
-- Runs inside a rolled-back transaction. Valid fixtures must insert; SQL-expressible invalid fixtures must fail.

begin;

do $$
declare
  v_rec public.telemetry_events;
begin
  -- Valid 1: minimum event
  v_rec := jsonb_populate_record(null::public.telemetry_events, '{
    "event_id": "22222222-2222-4222-8222-222222222201",
    "event_time_bucket": "2026-10-03T10:00:00Z",
    "coarse_cell_id": "tv2nz4y",
    "event_type": "signal_sample",
    "network_type": "4g"
  }'::jsonb);
  insert into public.telemetry_events (event_id, event_time_bucket, coarse_cell_id, event_type, network_type)
  values (v_rec.event_id, v_rec.event_time_bucket, v_rec.coarse_cell_id, v_rec.event_type, v_rec.network_type);

  -- Valid 2: missing optional measurements stay NULL
  v_rec := jsonb_populate_record(null::public.telemetry_events, '{
    "event_id": "22222222-2222-4222-8222-222222222202",
    "event_time_bucket": "2026-10-03T10:15:00Z",
    "coarse_cell_id": "tv2nz4y",
    "event_type": "signal_sample",
    "network_type": "4g",
    "rsrp": null
  }'::jsonb);
  if v_rec.rsrp is not null then
    raise exception 'Expected NULL rsrp for missing optional fixture';
  end if;
  insert into public.telemetry_events (event_id, event_time_bucket, coarse_cell_id, event_type, network_type, rsrp)
  values (v_rec.event_id, v_rec.event_time_bucket, v_rec.coarse_cell_id, v_rec.event_type, v_rec.network_type, v_rec.rsrp);

  -- Invalid: exact timestamp
  begin
    insert into public.telemetry_events (event_id, event_time_bucket, coarse_cell_id, event_type, network_type)
    values ('33333333-3333-4333-8333-333333333300', '2026-10-03T10:14:52Z', 'tv2nz4y', 'signal_sample', '4g');
    raise exception 'Expected chk_event_time_bucket_15m_utc failure';
  exception when check_violation then null;
  end;

  -- Invalid: coarse_cell_id
  begin
    insert into public.telemetry_events (event_id, event_time_bucket, coarse_cell_id, event_type, network_type)
    values ('33333333-3333-4333-8333-333333333301', '2026-10-03T10:00:00Z', 'bad_cell!', 'signal_sample', '4g');
    raise exception 'Expected chk_coarse_cell_id_geohash7 failure';
  exception when check_violation then null;
  end;

  -- Invalid: event_type
  begin
    insert into public.telemetry_events (event_id, event_time_bucket, coarse_cell_id, event_type, network_type)
    values ('33333333-3333-4333-8333-333333333302', '2026-10-03T10:00:00Z', 'tv2nz4y', 'unsupported_event', '4g');
    raise exception 'Expected chk_event_type failure';
  exception when check_violation then null;
  end;

  -- Invalid: network_type
  begin
    insert into public.telemetry_events (event_id, event_time_bucket, coarse_cell_id, event_type, network_type)
    values ('33333333-3333-4333-8333-333333333303', '2026-10-03T10:00:00Z', 'tv2nz4y', 'signal_sample', 'lte_advanced');
    raise exception 'Expected chk_network_type failure';
  exception when check_violation then null;
  end;

  -- Invalid: rsrp out of range
  begin
    insert into public.telemetry_events (event_id, event_time_bucket, coarse_cell_id, event_type, network_type, rsrp)
    values ('33333333-3333-4333-8333-333333333304', '2026-10-03T10:00:00Z', 'tv2nz4y', 'signal_sample', '4g', -10);
    raise exception 'Expected chk_rsrp_range failure';
  exception when check_violation then null;
  end;
end
$$;

rollback;
