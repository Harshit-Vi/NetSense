# ADR-005: Final Architecture, Offline Snapshot, Node 22, Toolchain, Cleanup & Scoring

- **Status:** Accepted
- **Date:** 2026-12-14

## Decisions
1. **Android MVVM (`A1`)**: All screen ViewModels (`MonitorViewModel`, `MapViewModel`, `InsightsViewModel`, `SettingsViewModel`, `InspectorViewModel`) are instantiated via `ViewModelProvider` using `AppContainer.viewModelFactory` and `SavedStateHandle`, with `MainActivity.kt` kept concise (`<= 150` lines) and screens rendering ViewModel state directly.
2. **Dashboard Offline Snapshot (`OD-1`, `D5`)**: Service worker (`/sw.js`) registers in production only, caches same-origin shell assets with versioned `activate` cleanup, and `snapshotCache.ts` stores per-prefix snapshots with wholesale replacement and a strict **7-day (`MAX_SNAPSHOT_AGE_MS`)** max age.
3. **Dashboard Node 22 (`OD-2`, `H2`)**: CI workflows and `.nvmrc` / `package.json` standardize on Node `>= 22.22.0` to match `jsdom 31`.
4. **Toolchain & Dependabot (`OD-3`, `H4`)**: Toolchain-coupled Gradle and npm dependencies ignore both `semver-major` and `semver-minor` in `.github/dependabot.yml`; upgrades occur deliberately on ecosystem-isolated branches.
5. **Strict Cleanup (`Part IV`)**: Zero-reference dead files (Tier A) are deleted only after reference verification; Tier C packaging/compliance/ops files are preserved.
6. **Criterion-Specific Scoring (`R1`, `V2`)**: `scripts/score.py` v3 gates ticks on named checks (`| checks: ...`) in `docs/implementation/evidence/results/checks.json` matching the current `HEAD` SHA.
