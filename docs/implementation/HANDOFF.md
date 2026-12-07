# NetSense Release Handoff Pack (`OA-01`–`OA-17`)

> **Owner Evidence Folder:** `docs/implementation/evidence/owner/` (use [OA-TEMPLATE.md](evidence/owner/OA-TEMPLATE.md))  
> **Scoring Script:** `.venv\Scripts\python.exe scripts/score.py` (refuses to count owner points without an `OA-nn-*.md` file)

## Ordered Owner Actions

1. **OA-01 / OA-02 / OA-03 / OA-04 (Staging & Hosted Supabase):** Confirm staging/production Supabase project, run `scripts/deploy/db-push.ps1 -ProjectRef <ref> -DryRun:$false`, deploy Edge Functions via `scripts/deploy/functions-deploy.ps1`, set function secrets (`COPILOT_MODE=rule_based`), and run `supabase/scripts/verify_*.sql` against staging.
2. **OA-05 / OA-14 (Analytics Schedule & Backup/Restore):** Enable hourly refresh schedule (`.github/workflows/analytics-scheduled.yml`) after verifying `analytics_runs` + staleness alerts, and run a staging backup/restore drill.
3. **OA-06 / OA-07 / OA-16 (Device & Field Validation):** Execute [device-validation.md](../operations/device-validation.md) (`Gate G1` real-device upload proof, 1-hour `batterystats` comparison, TalkBack/200%-font check, and closed pilot).
4. **OA-08 / OA-09 (Android Release Signing & Play Console):** Copy `android/keystore.properties.template` to `android/keystore.properties` (outside git), run `scripts/release/build-aab.ps1`, verify `targetSdk` (API 35 if required by Play), and submit [play-console-pack.md](../release/play-console-pack.md) declarations.
5. **OA-10 / OA-11 / OA-13 / OA-17 (Governance, Translations & Brand):** Complete legal/DPDP review ([dpdp-and-legal-checklist.md](../privacy/dpdp-and-legal-checklist.md)), supply reviewed Hindi strings if desired (`OD-2`), ratify `OD-6`/`OD-10`, and approve final Terrain N lockup (`OD-1`).
6. **OA-12 / OA-15 (Hosted CI & Dashboard Hosting):** Push `release/final-completion` (owner action), confirm GitHub Actions workflows pass, and host `dashboard/dist/` with `dashboard/public/_headers` (CSP/HSTS).
