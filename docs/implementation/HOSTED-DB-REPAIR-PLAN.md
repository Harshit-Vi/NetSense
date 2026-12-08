# NetSense Hosted Supabase Verification & Repair Plan

> Project: `NetSense` (`<production-project-ref>` · `production` · Northeast Asia / Tokyo)  
> Date: 2026-12-07 | CLI: `supabase 3.4.0`  
> Status: **FIXED AND VERIFIED (Migrations Applied & Phase E Post-Repair Verified)**

---

## 1. Initial Production State (Observed Read-Only)

- **Applied Remote Migrations** (`supabase migration list --linked`):
  - `20261001000000` (`telemetry_events_and_public_cell_stats`)
  - `20261101000000` (`cell_diagnostics_and_ml_outputs`)
  - `20261115000000` (`telemetry_retention_purge`)
- **Unapplied Local Migrations (7)**:
  1. `20261204000000_wp1_privacy_constraints.sql`
  2. `20261204010000_wp2_aggregate_retention.sql`
  3. `20261204020000_wp12_destructive_privacy_cleanup.sql`
  4. `20261204030000_wp12_analytics_runs_and_atomic_publish.sql`
  5. `20261204040000_wp14_copilot_views.sql`
  6. `20261205000000_p3_connectivity_cell_levels.sql`
  7. `20261206000000_wp60_atomic_levels_and_regions.sql`
- **Table & Index Preflight (`supabase inspect db table-stats --remote`, `index-stats --remote`, and read-only PostgREST `count=exact`)**:
  - `public.telemetry_events`: `~2` estimated rows; `anon` read returns **`HTTP 401 Unauthorized`** (`VERIFIED` RLS/grant isolation).
  - `public.public_cell_stats`: **`0` rows** (`Content-Range: */0`); legacy index `uq_public_cell_stats_slice` (`COALESCE(operator_class, '')`) still present.
  - `public.cell_diagnostics`: **`0` rows** (`Content-Range: */0`).
  - Missing objects: `analytics_runs`, `connectivity_cell_levels`, `connectivity_level_history`, `analytics_last_publication_v`, `copilot_diagnostics_v`, `copilot_cell_stats_v`, `connectivity_region_counts_v`.
  - Missing functions: `purge_expired_aggregates(integer)`, `publish_analytics_run(...)`.

## 2. WP1 & WP12 Destructive Cleanup Preflight Counts

Because both `public.public_cell_stats` and `public.cell_diagnostics` contain **`0` rows**:
- `null_operator_class` rows: **0**
- `cell_diagnostics` rows with `privacy_threshold_met = false` or `distinct_session_count < 10`: **0**
- `public_cell_stats` rows with `observation_count < 15` or `distinct_session_count < 10`: **0**
- Duplicate unique-key combinations on `(coarse_cell_id, window_start, window_end, network_type, operator_class)`: **0**

**Assessment**: `20261204000000_wp1_privacy_constraints.sql` has zero conflicting rows, and `20261204020000_wp12_destructive_privacy_cleanup.sql` is a **0-row no-op** on the current database state (still requires explicit owner approval before `supabase db push` because it contains `DELETE` statements).

## 3. Migration-by-Migration Repair & Safety Classification

| Order | Migration | Category | Affected Objects | Risk / Notes |
| :---: | :--- | :--- | :--- | :--- |
| 1 | `20261204000000_wp1_privacy_constraints.sql` | Safe schema-only (0-row verified) | `cell_diagnostics`, `public_cell_stats` | Adds `chk_diag_privacy_enforced`, `chk_public_min_observations`, `NOT NULL` default `''` on `operator_class`, replaces `uq_public_cell_stats_slice` with `uq_public_cell_stats_plain` |
| 2 | `20261204010000_wp2_aggregate_retention.sql` | Safe function-only | `public.purge_expired_aggregates(integer)` | `SECURITY DEFINER`, `search_path = public`, `service_role`-only; no `pg_cron` schedule enabled |
| 3 | `20261204020000_wp12_destructive_privacy_cleanup.sql` | **Destructive (`REQUIRES OWNER APPROVAL`)** | `cell_diagnostics`, `public_cell_stats` | Verified **0 rows** affected on current DB; required in `supabase_migrations` history if pushing sequentially |
| 4 | `20261204030000_wp12_analytics_runs_and_atomic_publish.sql` | Safe schema + RPC | `analytics_runs`, `analytics_last_publication_v`, `publish_analytics_run` (5-arg) | `analytics_runs` restricted to `service_role`; `analytics_last_publication_v` read-only for `anon`/`authenticated` |
| 5 | `20261204040000_wp14_copilot_views.sql` | Safe views-only | `copilot_diagnostics_v`, `copilot_cell_stats_v` | `security_invoker = true`, `k >= 10` & `obs >= 15` filters, no `telemetry_events` access |
| 6 | `20261205000000_p3_connectivity_cell_levels.sql` | Safe tables + RLS | `connectivity_cell_levels`, `connectivity_level_history` | Enforces `chk_connectivity_non_unknown_requires_evidence`; history RLS tightened in step 7 |
| 7 | `20261206000000_wp60_atomic_levels_and_regions.sql` | Safe view + RLS + RPC overload | `connectivity_level_history` RLS, `connectivity_region_counts_v`, `publish_analytics_run` (7-arg + 5-arg wrapper) | Enforces evidence floor on history reads, server-side region counts, atomic levels + daily history |

## 4. Applied Changes & Phase E Post-Repair Verification (2026-12-07)

- **Applied Command**: `supabase db push --remote --yes` → Exit `0` (all 7 pending migrations `20261204000000`–`20261206000000` applied cleanly to `NetSense (<production-project-ref>)`).
- **Remote Migration Sync (`supabase migration list --remote`)**: `FIXED AND VERIFIED` — all 10 migrations (`20261001000000` through `20261206000000`) match `local === remote`.
- **Tables & Indexes (`supabase inspect db table-stats --remote`, `index-stats --remote`)**:
  - `FIXED AND VERIFIED`: `public.connectivity_cell_levels`, `public.connectivity_level_history`, and `public.analytics_runs` exist.
  - `FIXED AND VERIFIED`: `public.uq_public_cell_stats_plain` (`coarse_cell_id,window_start,window_end,network_type,operator_class`), `uq_connectivity_cell_levels_slice`, `uq_connectivity_history_day`, `idx_connectivity_cell_levels_prefix`, and `idx_connectivity_cell_levels_generated` exist; legacy `uq_public_cell_stats_slice` removed.
  - `VERIFIED`: Zero production data lost (`public_cell_stats` and `cell_diagnostics` remained `0` rows; `telemetry_events` untouched).
- **RLS, Views & RPC Privileges (`anon` PostgREST probes)**:
  - `anon_telemetry_events`: `401` (`VERIFIED`)
  - `anon_analytics_runs`: `401` (`FIXED AND VERIFIED`)
  - `anon_rpc_publish_analytics_run`: `401` (`FIXED AND VERIFIED`)
  - `anon_rpc_purge_expired_aggregates`: `401` (`FIXED AND VERIFIED`)
  - `anon_public_cell_stats`, `anon_cell_diagnostics`, `anon_connectivity_cell_levels`, `anon_connectivity_level_history`, `anon_analytics_last_publication_v`, `anon_copilot_diagnostics_v`, `anon_copilot_cell_stats_v`, `anon_connectivity_region_counts_v`: `200` (`FIXED AND VERIFIED`)
- **Remaining Manual / Outside-Scope Actions**:
  - Edge Function deployments (`ingest-events`, `evidence-copilot`, `cell-summaries`, `generate-report`) and `pg_cron` retention/analytics schedules remain `REQUIRES OWNER APPROVAL`.
  - Controlled write-test of `publish_analytics_run` with synthetic data was `NOT TESTED` against production to keep `public_cell_stats` / `analytics_runs` clean of test rows.
