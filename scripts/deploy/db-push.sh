#!/usr/bin/env bash
set -euo pipefail
ENV_NAME="${1:-staging}"
DRY_RUN="${DRY_RUN:-true}"

case "$ENV_NAME" in
  staging) REF="${SUPABASE_PROJECT_REF_STAGING:-}" ;;
  production) REF="${SUPABASE_PROJECT_REF_PRODUCTION:-}" ;;
  *) echo "Usage: $0 <staging|production>" >&2; exit 1 ;;
esac

if [ "$DRY_RUN" = "true" ]; then
  echo "[DRY RUN] Target environment: $ENV_NAME (${REF:-<unset>})"
  echo "[DRY RUN] Would run: supabase link --project-ref <ref> && supabase db push --yes"
  exit 0
fi

if [ -z "$REF" ]; then
  echo "Refusing deploy: SUPABASE_PROJECT_REF for $ENV_NAME is not set." >&2
  exit 1
fi
supabase link --project-ref "$REF"
supabase db push --yes
