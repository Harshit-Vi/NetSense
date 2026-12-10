# PR Merge Checklist (`H0.2` / `OA-18`)

> Owner action only: the agent never pushes, merges, or enables branch protection.

## Proposed PR: `perfect/final-polish` -> `main`
- **What changed**:
  - Restored compatible Dashboard (`react 18.3`, `typescript 5.6`, `vite 5.4`, `vitest 2.1`) and Android (`AGP 8.5.2`, `Gradle 8.7`, `Kotlin 1.9.25`, `Compose BOM 2024.09.03`, `Room 2.6.1`, `appcompat 1.7.0`) dependency matrices.
  - Hardened `scripts/verify_all.py`, `scripts/score.py` (v3 evidence-gated), Dependabot governance (including `@types/react` / `@types/react-dom`), Android architecture/a11y/tests, Dashboard a11y/i18n/offline/perf, Edge Functions lint/tests, and release/store assets.
- **Pre-merge gates**:
  - [ ] All GitHub Actions workflows (`Analytics CI`, `Dashboard CI`, `Edge Functions CI`, `Android CI`, `DB Migrations CI`, `Unified Golden-Path Gate`, `Security Scan`) are green on the PR.
  - [ ] Branch protection is enabled on `main` and `release/*` per `docs/operations/branch-protection.md`.
- **Rollback**: Revert the merge commit on `main` if any post-merge regression is discovered.
