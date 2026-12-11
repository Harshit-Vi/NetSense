# Branch Protection & Required Status Checks (`H3` / `OA-18`)

Enable branch protection on `main` and `release/*` requiring pull requests and the exact unique job names below (no `paths:` filters on `pull_request` so every PR reports all required checks):

1. `analytics-test` (`.github/workflows/analytics-ci.yml`)
2. `dashboard-build` (`.github/workflows/dashboard-ci.yml`)
3. `edge-functions-test` (`.github/workflows/edge-functions-ci.yml`)
4. `android-build` (`.github/workflows/android-ci.yml`)
5. `db-validate` (`.github/workflows/db-migrations.yml`)
6. `golden-path` (`.github/workflows/golden-path.yml`)
7. `secrets-and-deps` (`.github/workflows/security-scan.yml`)

Also require:
- Dismiss stale pull request approvals when new commits are pushed.
- Require review from Code Owners (`.github/CODEOWNERS`) for `schemas/**` and `supabase/migrations/**`.
- Do not allow force-pushes or branch deletion on `main`.
