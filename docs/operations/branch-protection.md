# Branch Protection & Required Status Checks (`G1.3` / `OA-18`)

Enable branch protection on `main` and `release/*` requiring pull requests and the following status checks before merge:

1. **Analytics CI** (`analytics-ci.yml`)
2. **Dashboard CI** (`dashboard-ci.yml`)
3. **Edge Functions CI** (`edge-functions-ci.yml`)
4. **Android CI** (`android-ci.yml`)
5. **DB Migrations CI** (`db-migrations.yml`)
6. **Unified Golden-Path Gate** (`golden-path.yml`)
7. **Security Scan** (`security-scan.yml`)

Also require:
- Dismiss stale pull request approvals when new commits are pushed.
- Require review from Code Owners (`.github/CODEOWNERS`) for `schemas/**` and `supabase/migrations/**`.
- Do not allow force-pushes or branch deletion on `main`.
