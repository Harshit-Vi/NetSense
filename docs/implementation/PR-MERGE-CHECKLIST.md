# PR Merge Checklist (`H0.2` / `B2` / `OA-18`)

> Owner action only: the agent never pushes, merges, or enables branch protection.

## Proposed PR: `perfect/clean-final` -> `main`
- **What changed**:
  - Restored compatible Dashboard (`react 18.3`, `typescript 5.6`, `vite 5.4`, `vitest 2.1`, `Node >= 22.22.0`) and Android (`AGP 8.5.2`, `Gradle 8.7`, `Kotlin 1.9.25`, `Compose BOM 2024.09.03`, `Room 2.6.1`, `Work 2.9.1`, `Navigation 2.8.1`, `serialization 1.6.3`, `appcompat 1.7.0`) dependency matrices.
  - Wired all 4 Android ViewModels (`MonitorViewModel`, `MapViewModel`, `SettingsViewModel`, `InspectorViewModel`) via `ViewModelProvider`, kept `MainActivity` <= 150 lines, implemented `values-night/themes.xml`, and added Compose UI tests in `androidTest`.
  - Wired dashboard production service worker (`public/sw.js`), retract-safe per-prefix offline snapshot cache, PNG manifest icons, `ErrorBoundary`, skip link, `aria-live`, and code splitting.
  - Configured branch-protection prerequisites (unique job names, no `paths:` filters on required `pull_request` workflows) and sanitized `verify_all.py` outputs.
- **Required Status Checks (exact job names per `docs/operations/branch-protection.md`)**:
  - [ ] `analytics-test`
  - [ ] `dashboard-build`
  - [ ] `edge-functions-test`
  - [ ] `android-build`
  - [ ] `db-validate`
  - [ ] `golden-path`
  - [ ] `secrets-and-deps`
- **Rollback**: Revert the merge commit on `main` if any post-merge regression is discovered.
