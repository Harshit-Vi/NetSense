-- Deployment privacy & retention assertion script
-- Raises an exception on any privacy, RLS, grant, or retention-function violation.

do $$
declare
  rls_count integer;
  bad_grants integer;
  purge_count integer;
begin
  select count(*) into rls_count
  from pg_class c
  join pg_namespace n on n.oid = c.relnamespace
  where n.nspname = 'public'
    and c.relname in ('telemetry_events', 'public_cell_stats', 'cell_diagnostics')
    and c.relrowsecurity = true;

  if rls_count <> 3 then
    raise exception 'Expected RLS enabled on 3 tables, found %', rls_count;
  end if;

  select count(*) into bad_grants
  from information_schema.role_table_grants
  where table_schema = 'public'
    and table_name = 'telemetry_events'
    and grantee in ('PUBLIC', 'anon', 'authenticated');

  if bad_grants <> 0 then
    raise exception 'Found % unauthorized grants on telemetry_events', bad_grants;
  end if;

  select count(*) into purge_count
  from information_schema.routines
  where routine_schema = 'public'
    and routine_name in ('purge_expired_telemetry_events', 'purge_expired_aggregates')
    and security_type = 'DEFINER';

  if purge_count <> 2 then
    raise exception 'Expected 2 SECURITY DEFINER purge functions, found %', purge_count;
  end if;
end
$$;
