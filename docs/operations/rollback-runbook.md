# Rollback & Incident Runbook (`G4.3` / `G4.5`)

1. **Edge Functions**: Re-deploy the previous known-good commit SHA via `scripts/deploy/functions-deploy.{sh,ps1}` with `-DryRun:$false`.
2. **Database Migrations**: Never edit an already-applied migration. Restore from the pre-migration snapshot taken per `environment-promotion.md`, or author a new forward compensating migration tested on local PostGIS + `staging` first.
3. **Android Release**: Halt staged rollout in Google Play Console; revert to the previous signed `versionCode` track.
4. **Dashboard**: Re-publish the previous `dashboard/dist/` build artifact with `dashboard/public/_headers`.
