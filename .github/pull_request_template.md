## Summary
<!-- Describe what changed and why. -->

## Verification Checklist (`G1.3`)
- [ ] Relevant CI checks are green (no merging on red).
- [ ] If `dashboard/package.json` or `dashboard/package-lock.json` changed: `npm ci && npm run typecheck && npm test -- --run && npm run build` passed.
- [ ] If `supabase/migrations/` changed: fresh local PostGIS 17 migration replay + `verify_*.sql` passed.
- [ ] If `schemas/` or contracts changed: Android, Edge Functions, Analytics, Dashboard, and OpenAPI parity verified.
- [ ] No secrets, raw coordinates, or production project refs added.
