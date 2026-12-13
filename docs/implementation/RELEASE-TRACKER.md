# NetSense Release Tracker

> **Last updated:** 2026-12-14 | **Branch:** `perfect/remaining`  
> **Plan:** [REMAINING-AND-PERFECTION-PLAN.md](REMAINING-AND-PERFECTION-PLAN.md) | **Archived trackers:** [archive/](archive/)  
> **Scoring:** Computed by `scripts/score.py` (v3) from checked `[x]` items whose **named checks** (`| checks: ...`) all passed in `docs/implementation/evidence/results/checks.json` at `HEAD`.

### R — Integrity and last stabilization (weight 10)
- [x] R1 | checks: R1.scorer
- [x] R2 | checks: R2.no_ref_literal
- [x] R3 | checks: R3.deno_lint
- [x] R4 | checks: R4.android_and_deno

### A — Android: perfect what exists (weight 26)
- [x] A1 | checks: A1.vm_state_rendered
- [ ] A2 | checks: A2.states.all
- [ ] A3 | checks: A3.a11y.all
- [x] A4 | checks: A4.strings_and_lint
- [ ] A5 | checks: A5.migration_1_2
- [ ] A6 | checks: A6.resilience_matrix
- [ ] A7 | checks: A7.coverage_gate
- [ ] A8 | checks: A8.target_api
- [ ] A9 | checks: A9.screenshots
- [x] A10 | checks: A10.no_dead_classes

### D — Dashboard: perfect what exists (weight 20)
- [ ] D1 | checks: D1.coverage_gate
- [ ] D2 | checks: D2.axe
- [ ] D3 | checks: D3.no_literals
- [x] D4 | checks: D4.multi_prefix
- [x] D5 | checks: D5.max_age, D5.headers, D5.manifest_icons
- [ ] D6 | checks: D6.csv
- [x] D7 | checks: D7.bundle_budget
- [ ] D8 | checks: D8.responsive

### B — Backend, analytics and operations (weight 10)
- [x] B1 | checks: B1.edge_contracts
- [x] B2 | checks: B2.alerts
- [ ] B3 | checks: B3.docker
- [x] B4 | checks: B4.db_migrations

### S — Security and release (weight 8)
- [ ] S1 | checks: S1.pinned
- [x] S2 | checks: S2.privacy_golden_path
- [ ] S3 | checks: S3.screenshots
- [x] S4 | checks: S4.drafts_match_manifest
- [x] S5 | checks: S5.signing_wired
- [x] S6 | checks: S6.personal_data_hygiene

### V — Verification and scoring (weight 14)
- [x] V1 | checks: V1.per_check
- [x] V2 | checks: V2.scorer
- [ ] V3 | checks: V3.no_double_backed
- [x] V4 | checks: V4.handoff

### P — Process and documentation (weight 12)
- [x] P1 | checks: P1.tracker
- [x] P2 | checks: P2.adrs
- [ ] P3 | checks: P3.cleanup_bundle
- [x] P4 | checks: P4.docs_sync
