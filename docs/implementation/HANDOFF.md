# NetSense Release Handoff Pack (`OA-01`–`OA-21`)

> **Owner Evidence Folder:** `docs/implementation/evidence/owner/` (use [OA-TEMPLATE.md](evidence/owner/OA-TEMPLATE.md))  
> **Scoring Script:** `.venv\Scripts\python.exe scripts/score.py` (evidence-gated; empty `OA-*.md` files score `0`)

## Current Hosted State (`G4.7`)
- **Production DB**: 10 of 11 migrations applied (`20261207000000_f1_level_lifecycle_and_trends.sql` pending; requires staging verification first).
- **Edge Functions**: Not yet deployed to staging/production.
- **OD-10**: Retroactive written approval for the earlier production `db push` to be recorded as `OA-20`.

## Ordered Owner Actions

1. **OA-18 / OA-19 (Branch Protection & Incident Capture):** Enable branch protection with required checks ([branch-protection.md](../operations/branch-protection.md)), and paste `gh run list` / `gh pr list` outputs into `docs/implementation/evidence/incident/`.
2. **OA-21 / OA-01 / OA-02 / OA-03 / OA-04 (Staging First):** Create a separate staging Supabase project (`SUPABASE_PROJECT_REF_STAGING`), run `scripts/deploy/db-push.{sh,ps1}` (`-Environment staging -DryRun:$false`) to apply `20261207000000_f1_level_lifecycle_and_trends.sql`, deploy all 4 Edge Functions via `scripts/deploy/functions-deploy.{sh,ps1}`, set `COPILOT_MODE=rule_based`, and run `supabase/scripts/verify_*.sql` + `scripts/ops/smoke-test.{sh,ps1}`.
3. **OA-20 / OA-10 / OA-13 (Governance & Legal):** Record retroactive approval for the prior production `db push` (`OD-10`), complete legal/DPDP review ([dpdp-and-legal-checklist.md](../privacy/dpdp-and-legal-checklist.md)), and ratify defaults (`OD-1`–`OD-10`).
4. **OA-05 / OA-14 (Operations):** Enable hourly analytics schedule (`.github/workflows/analytics-scheduled.yml`) after verifying `analytics_runs` + staleness alerts, and run a staging backup/restore drill ([environment-promotion.md](../operations/environment-promotion.md)).
5. **OA-06 / OA-07 / OA-16 (Device & Field Validation):** Execute [device-validation.md](../operations/device-validation.md) (`Gate G1` real-device upload proof on **mobile data and Wi-Fi**, 1-hour `batterystats` comparison, TalkBack/200%-font check, closed pilot).
6. **OA-08 / OA-09 (Android Release Signing & Play Console):** Supply `android/keystore.properties` (outside git), run `scripts/release/build-aab.{sh,ps1}` + `scripts/release/verify-aab.{sh,ps1}`, verify Play target-API compliance, and submit [play-console-pack.md](../release/play-console-pack.md).
7. **OA-11 / OA-12 / OA-15 / OA-17 (Translations, Hosted CI, Hosting & Brand):** Supply reviewed Hindi strings if desired (`OD-6`), confirm all GitHub Actions workflows pass after push, host `dashboard/dist/` with `dashboard/public/_headers`, and sign off on Terrain N store graphics.
