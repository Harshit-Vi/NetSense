-- NetSense Retention & Purge Migration
-- Implements 90-day rolling purge for raw telemetry_events and schedules it
-- via pg_cron when running on a pg_cron-enabled PostgreSQL/Supabase host.

create or replace function public.purge_expired_telemetry_events(retention_days integer default 90)
returns integer
language plpgsql
security definer
set search_path = public
as $$
declare
  deleted_count integer;
begin
  if retention_days < 1 then
    raise exception 'retention_days must be >= 1';
  end if;

  delete from public.telemetry_events
  where event_time_bucket < now() - make_interval(days => retention_days);

  get diagnostics deleted_count = row_count;
  return deleted_count;
end;
$$;

revoke all on function public.purge_expired_telemetry_events(integer) from public, anon, authenticated;
grant execute on function public.purge_expired_telemetry_events(integer) to service_role;

do $$
begin
  if exists (select 1 from pg_available_extensions where name = 'pg_cron') then
    create extension if not exists pg_cron;
    perform cron.unschedule('netsense-purge-telemetry-90d')
    where exists (
      select 1 from cron.job where jobname = 'netsense-purge-telemetry-90d'
    );
    perform cron.schedule(
      'netsense-purge-telemetry-90d',
      '0 3 * * *',
      $cron$select public.purge_expired_telemetry_events(90);$cron$
    );
  end if;
exception
  when others then
    raise notice 'pg_cron scheduling skipped on this host: %', sqlerrm;
end
$$;
