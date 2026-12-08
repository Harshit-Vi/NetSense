# Environment Promotion & Backup Runbook (`G4.4` / `G4.5`)

## Promotion Path
`local` → `CI (PostGIS + tests)` → **`staging`** → `production`

Never apply unverified migrations or Edge Functions directly to `production`. Every change must first pass on `staging` (`SUPABASE_PROJECT_REF_STAGING`).

## Pre-Migration Backup Requirement (`G4.4`)
1. Before running `scripts/deploy/db-push.{sh,ps1}` on `staging` or `production`, take a database snapshot/backup in the Supabase Dashboard (or `pg_dump --schema-only` / logical backup).
2. Run `scripts/ops/migration-drift.{sh,ps1}` (read-only) to list pending migrations.
3. For any destructive migration, attach the preflight SQL output (`preflight_destructive_cleanup.sql`) to the owner approval record.
4. Apply on `staging` first, run `supabase/scripts/verify_*.sql` and `scripts/ops/smoke-test.{sh,ps1}`, and record evidence in `docs/implementation/evidence/owner/`.
5. Only after `staging` is green, promote the exact tested commit SHA to `production`.
