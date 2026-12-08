# Incident Evidence (`G0.1` / `OA-19`)

- Captured locally (read-only):
  - `git-log-60.txt`
  - `git-branches.txt`
  - `git-reflog-40.txt`
- **Blocked (owner — `OA-19`)**: `gh run list --limit 20`, `gh run view <id> --log-failed`, and `gh pr list --state merged --limit 40 --search "author:app/dependabot"` failed locally with `x509: certificate signed by unknown authority` against `api.github.com`.
