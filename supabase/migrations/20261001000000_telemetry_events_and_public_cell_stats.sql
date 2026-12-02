-- NetSense Phase 1 Initial Migration
-- Creates PostGIS extension, raw telemetry_events table (strictly private),
-- and protected public_cell_stats table with Row-Level Security (RLS).

create extension if not exists postgis;

do $$
begin
  if not exists (select 1 from pg_roles where rolname = 'anon') then
    create role anon nologin;
  end if;
  if not exists (select 1 from pg_roles where rolname = 'authenticated') then
    create role authenticated nologin;
  end if;
  if not exists (select 1 from pg_roles where rolname = 'service_role') then
    create role service_role nologin;
  end if;
end
$$;

create table if not exists public.telemetry_events (
  id bigserial primary key,
  event_id uuid not null unique,
  event_time_bucket timestamptz not null,
  coarse_cell_id text not null,
  event_type text not null,
  network_type text not null,
  operator_class text,
  device_session_id text,
  signal_dbm numeric,
  rsrp integer,
  rssi integer,
  sinr integer,
  download_speed_mbps numeric,
  upload_speed_mbps numeric,
  latency_ms numeric,
  packet_loss_pct numeric,
  jitter_ms numeric,
  measurement_duration_ms integer,
  measurement_method text,
  measurement_quality text,
  ingested_at timestamptz not null default now(),

  constraint chk_event_time_bucket_15m_utc check (
    extract(second from (event_time_bucket at time zone 'UTC')) = 0
    and extract(minute from (event_time_bucket at time zone 'UTC'))::int in (0, 15, 30, 45)
  ),
  constraint chk_coarse_cell_id_geohash7 check (
    coarse_cell_id ~ '^[0-9b-hjkmnp-z]{7}$'
  ),
  constraint chk_event_type check (
    event_type in ('signal_sample', 'network_loss', 'no_service', 'network_transition', 'performance_sample')
  ),
  constraint chk_network_type check (
    network_type in ('unknown', '2g', '3g', '4g', '5g', 'wifi')
  ),
  constraint chk_operator_class check (
    operator_class is null or operator_class ~ '^[a-z0-9_]{1,32}$'
  ),
  constraint chk_device_session_id check (
    device_session_id is null or device_session_id ~ '^[A-Za-z0-9_-]{8,64}$'
  ),
  constraint chk_signal_dbm_range check (
    signal_dbm is null or (signal_dbm >= -140 and signal_dbm <= 0)
  ),
  constraint chk_rsrp_range check (
    rsrp is null or (rsrp >= -140 and rsrp <= -40)
  ),
  constraint chk_rssi_range check (
    rssi is null or (rssi >= -140 and rssi <= 0)
  ),
  constraint chk_sinr_range check (
    sinr is null or (sinr >= -30 and sinr <= 50)
  ),
  constraint chk_wifi_no_cellular_radio check (
    network_type <> 'wifi' or (rsrp is null and rssi is null and sinr is null)
  ),
  constraint chk_download_speed_range check (
    download_speed_mbps is null or (download_speed_mbps >= 0 and download_speed_mbps <= 10000)
  ),
  constraint chk_upload_speed_range check (
    upload_speed_mbps is null or (upload_speed_mbps >= 0 and upload_speed_mbps <= 10000)
  ),
  constraint chk_latency_range check (
    latency_ms is null or (latency_ms >= 0 and latency_ms <= 60000)
  ),
  constraint chk_packet_loss_range check (
    packet_loss_pct is null or (packet_loss_pct >= 0 and packet_loss_pct <= 100)
  ),
  constraint chk_jitter_range check (
    jitter_ms is null or (jitter_ms >= 0 and jitter_ms <= 10000)
  ),
  constraint chk_measurement_duration_range check (
    measurement_duration_ms is null or (measurement_duration_ms >= 1 and measurement_duration_ms <= 300000)
  ),
  constraint chk_measurement_method check (
    measurement_method is null or measurement_method in ('passive', 'active')
  ),
  constraint chk_measurement_quality check (
    measurement_quality is null or measurement_quality in ('low', 'medium', 'high')
  )
);

create index if not exists idx_telemetry_events_cell_time
  on public.telemetry_events (coarse_cell_id, event_time_bucket);

create index if not exists idx_telemetry_events_time
  on public.telemetry_events (event_time_bucket);

create index if not exists idx_telemetry_events_network_event
  on public.telemetry_events (network_type, event_type);

-- Strictly protect raw telemetry: never readable by anon or authenticated roles.
alter table public.telemetry_events enable row level security;
revoke all on table public.telemetry_events from public, anon, authenticated;
grant select, insert on table public.telemetry_events to service_role;
grant usage, select on sequence public.telemetry_events_id_seq to service_role;

drop policy if exists telemetry_events_service_role_all on public.telemetry_events;
create policy telemetry_events_service_role_all
  on public.telemetry_events
  for all
  to service_role
  using (true)
  with check (true);

create table if not exists public.public_cell_stats (
  id bigserial primary key,
  coarse_cell_id text not null,
  geohash_precision smallint not null check (geohash_precision in (5, 6, 7)),
  window_start timestamptz not null,
  window_end timestamptz not null,
  network_type text not null check (network_type in ('unknown', '2g', '3g', '4g', '5g', 'wifi')),
  operator_class text,
  cell_geom geometry(Polygon, 4326),
  observation_count integer not null check (observation_count >= 1),
  distinct_session_count integer not null check (distinct_session_count >= 10),
  rsrp_median numeric,
  sinr_median numeric,
  signal_failure_ratio numeric check (signal_failure_ratio is null or (signal_failure_ratio >= 0 and signal_failure_ratio <= 1)),
  download_speed_median_mbps numeric check (download_speed_median_mbps is null or download_speed_median_mbps >= 0),
  latency_median_ms numeric check (latency_median_ms is null or latency_median_ms >= 0),
  updated_at timestamptz not null default now(),

  constraint chk_public_cell_id_geohash check (
    coarse_cell_id ~ '^[0-9b-hjkmnp-z]{5,7}$'
    and char_length(coarse_cell_id) = geohash_precision
  ),
  constraint chk_window_order check (window_end > window_start)
);

create unique index if not exists uq_public_cell_stats_slice
  on public.public_cell_stats (coarse_cell_id, window_start, window_end, network_type, coalesce(operator_class, ''));

create index if not exists idx_public_cell_stats_geom
  on public.public_cell_stats using gist (cell_geom);

create index if not exists idx_public_cell_stats_window
  on public.public_cell_stats (window_start, window_end);

alter table public.public_cell_stats enable row level security;
revoke all on table public.public_cell_stats from public, anon, authenticated;
grant select on table public.public_cell_stats to anon, authenticated;
grant all on table public.public_cell_stats to service_role;
grant usage, select on sequence public.public_cell_stats_id_seq to service_role;

drop policy if exists public_cell_stats_read_threshold on public.public_cell_stats;
create policy public_cell_stats_read_threshold
  on public.public_cell_stats
  for select
  to anon, authenticated
  using (distinct_session_count >= 10);

drop policy if exists public_cell_stats_service_role_all on public.public_cell_stats;
create policy public_cell_stats_service_role_all
  on public.public_cell_stats
  for all
  to service_role
  using (true)
  with check (true);
