# NetSense Release Tracker

> **Last updated:** 2026-12-08 | **Branch:** `recovery/green-baseline`  
> **Plan:** [RECOVERY-AND-COMPLETION-PLAN.md](RECOVERY-AND-COMPLETION-PLAN.md) | **Archived trackers:** [archive/](archive/)  
> **Scoring:** Computed by `scripts/score.py` from checked `[x]` items whose `evidence:` file exists and (for `evidence/results/*.json`) matches the current `HEAD` SHA with `status: PASS`.

### G0 — Stabilize and restore green (weight 10)
- [x] G0.1 | evidence: docs/implementation/evidence/incident/README.md
- [x] G0.2 | evidence: dashboard/package.json
- [x] G0.3 | evidence: docs/implementation/evidence/results/dashboard.json
- [x] G0.4 | evidence: android/README.md
- [x] G0.5 | evidence: analytics/constraints.txt
- [x] G0.6 | evidence: docs/implementation/RELEASE-TRACKER.md

### G1 — Dependency governance and merge safety (weight 6)
- [x] G1.1 | evidence: .github/dependabot.yml
- [x] G1.2 | evidence: docs/operations/dependency-upgrades.md
- [x] G1.3 | evidence: docs/operations/branch-protection.md
- [x] G1.4 | evidence: scripts/prepush.ps1
- [x] G1.5 | evidence: .github/workflows/dashboard-ci.yml

### G2 — Truth and scoring integrity (weight 8)
- [x] G2.1 | evidence: scripts/verify_all.py
- [x] G2.2 | evidence: scripts/score.py
- [x] G2.3 | evidence: analytics/tests/test_g2_scorer.py
- [x] G2.4 | evidence: docs/implementation/regression-matrix.md
- [x] G2.5 | evidence: docs/implementation/RELEASE-TRACKER.md

### G3 — Android release-critical completion (weight 16)
- [x] G3.1 | evidence: android/app/src/main/java/com/netsense/rci/settings/SettingsStore.kt
- [x] G3.2 | evidence: android/app/build.gradle.kts
- [x] G3.3 | evidence: CHANGELOG.md
- [ ] G3.4 | evidence: android/app/build.gradle.kts
- [x] G3.5 | evidence: android/app/src/main/java/com/netsense/rci/ui/InsightsAndSettingsScreens.kt
- [x] G3.6 | evidence: .github/workflows/android-ci.yml
- [x] G3.7 | evidence: android/app/src/test/java/com/netsense/rci/battery/ConsentAndUploaderTest.kt
- [x] G3.8 | evidence: docs/implementation/evidence/results/android.json

### G4 — Hosted environment safety and deployment (weight 14)
- [x] G4.1 | evidence: scripts/deploy/db-push.sh
- [x] G4.2 | evidence: scripts/ops/migration-drift.sh
- [x] G4.3 | evidence: scripts/ops/smoke-test.sh
- [x] G4.4 | evidence: docs/operations/environment-promotion.md
- [x] G4.5 | evidence: docs/operations/rollback-runbook.md
- [x] G4.6 | evidence: docs/implementation/HANDOFF.md
- [x] G4.7 | evidence: docs/implementation/HANDOFF.md

### G5 — Backend/API remaining work (weight 8)
- [x] G5.1 | evidence: docs/implementation/evidence/results/edge_functions.json
- [x] G5.2 | evidence: supabase/functions/ingest-events/index.ts
- [x] G5.3 | evidence: docs/api/openapi.yaml
- [x] G5.4 | evidence: scripts/ops/load-test-local.mjs
- [x] G5.5 | evidence: docs/api/openapi.yaml

### G6 — Analytics operations and ML compatibility (weight 8)
- [x] G6.1 | evidence: analytics/tests/test_g6_ml_compat.py
- [x] G6.2 | evidence: analytics/src/rci/classification/artifact_meta.py
- [x] G6.3 | evidence: analytics/tests/test_f1_level_lifecycle.py
- [ ] G6.4 | evidence: docs/implementation/evidence/results/docker_analytics.json
- [x] G6.5 | evidence: .github/workflows/analytics-scheduled.yml

### G7 — Security automation that actually enforces (weight 8)
- [x] G7.1 | evidence: .github/workflows/security-scan.yml
- [x] G7.2 | evidence: .github/workflows/security-scan.yml
- [x] G7.3 | evidence: .gitleaks.toml
- [x] G7.4 | evidence: docs/security/threat-model.md
- [x] G7.5 | evidence: docs/implementation/evidence/results/security_hygiene.json

### G8 — Brand, store assets and localization completion (weight 10)
- [x] G8.1 | evidence: scripts/brand/export_assets.py
- [x] G8.2 | evidence: design/visual-fidelity.md
- [x] G8.3 | evidence: scripts/ci/check_localization.py
- [x] G8.4 | evidence: docs/release/play-console-pack.md

### G9 — Integration, evidence intake and final scoring (weight 12)
- [x] G9.1 | evidence: .github/workflows/golden-path.yml
- [x] G9.2 | evidence: docs/implementation/evidence/results/golden_path.json
- [x] G9.3 | evidence: analytics/tests/test_g2_scorer.py
- [x] G9.4 | evidence: docs/implementation/HANDOFF.md
- [x] G9.5 | evidence: docs/implementation/RELEASE-TRACKER.md
