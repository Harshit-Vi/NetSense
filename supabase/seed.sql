-- Placeholder seed data for local development only
-- Do not include real user data.

create table if not exists public.telemetry_events (
  id bigserial primary key,
  event_time_bucket timestamptz not null,
  coarse_cell_id text not null,
  network_type text not null,
  signal_dbm numeric,
  created_at timestamptz not null default now()
);

insert into public.telemetry_events (event_time_bucket, coarse_cell_id, network_type, signal_dbm)
values (date_trunc('hour', now()), 'cell-demo-1', '4g', -95)
on conflict do nothing;
