-- Local development seed data aligned with schemas/telemetry_event.schema.json
-- Do not include real user data or raw coordinates.

insert into public.telemetry_events (
  event_id,
  event_time_bucket,
  coarse_cell_id,
  event_type,
  network_type,
  operator_class,
  device_session_id,
  signal_dbm,
  rsrp,
  rssi,
  sinr,
  measurement_method,
  measurement_quality
)
values (
  '1a2b3c4d-1111-4222-8333-444455556666',
  '2026-10-03T10:00:00Z',
  'tv2nz4y',
  'signal_sample',
  '4g',
  'operator_a',
  'sess_demo0001',
  -102,
  -102,
  -91,
  6,
  'passive',
  'high'
)
on conflict (event_id) do nothing;
