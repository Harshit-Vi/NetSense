# NetSense — AI Coding Agent Completion Plan (v2, audit-based)

> Canonical v2 execution plan. Root `AGENTS.md` remains the standing rulebook; where the two differ, follow the stricter rule.

## Work Package Dependency Order
`WP0 → WP1 → {WP2, WP3, WP5}`; `WP4` starts after WP0 and aligns with WP1 window length (D-1); `WP6 → WP7` after WP1; `WP8` closes last; `WP9` is owner-gated.

- **WP0**: Baseline and hygiene (F-20)
- **WP1**: Privacy-critical aggregation and publishing (F-01, F-02, F-03)
- **WP2**: Backend ingestion and database (F-10, F-11)
- **WP3**: Analytics packaging and worker (F-14)
- **WP4**: Android collection pipeline (F-04–F-09)
- **WP5**: Classification honesty and ML integration (F-15, F-16)
- **WP6**: Evidence Copilot (F-12, F-13)
- **WP7**: Dashboard (F-17)
- **WP8**: Regression, CI, docs, and status (F-18, F-19)
- **WP9**: Owner-gated handoff (physical device, hosted verification, signing, legal review)

## Operating Rules
1. Fix P0 findings (`F-01–F-05, F-10, F-12, F-14`) before adding new features.
2. Red → green: write a failing test first for every defect, then implement the minimal fix.
3. Never invent results, field accuracy, or deployment status; keep `Implemented`, `Tested`, `Integrated`, `Deployed`, `Blocked/Unverified` separate.
4. No production mutations (`db push`, `functions deploy`, key rotation) without explicit owner approval.
