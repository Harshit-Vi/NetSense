# Branch Cleanup Commands (`H0.5` / `OA-22`)

> **Owner-executed only** (read-only listing first; delete stale remote branches only after verifying PRs are merged/superseded).

## 1. List stale remote branches (read-only)
```bash
git fetch --prune
git branch -r --list "origin/dependabot/*"
git branch -r --list "origin/copilot/*"
```

## 2. Delete stale Dependabot & empty Copilot branches (after review)
```bash
# Example: delete merged/superseded remote branches one by one
git push origin --delete <branch-name>
```
