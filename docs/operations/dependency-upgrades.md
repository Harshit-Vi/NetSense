# Dependency Upgrade Lane (`G1.2` / `OD-1`)

## Policy
- **Routine updates**: Managed monthly by `.github/dependabot.yml` with grouped PRs and `version-update:semver-major` ignored for core toolchains/frameworks.
- **Major upgrades**: Never auto-merged. Each major upgrade uses a dedicated branch covering **one ecosystem at a time** (`android`, `dashboard`, or `analytics`).

## Major-Upgrade Checklist
1. Read official peer-dependency / toolchain compatibility matrix before editing versions (e.g., AGP + Gradle + Kotlin + KSP + Compose BOM, or React + `@types/react` + TypeScript + Vite + Vitest).
2. Run the full local suite (`scripts/verify_all.ps1` or `scripts/verify_all.sh`) and confirm `npm ci` (not just `npm install`) succeeds cleanly.
3. Compare production dashboard bundle size (`dashboard/dist/assets/`) and Android `prodRelease` APK/AAB size against the previous baseline.
4. Record command outputs and artifact sizes in the PR description.
5. Never merge on a red CI check.
