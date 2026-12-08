#!/usr/bin/env bash
set -euo pipefail
ENV_NAME="${1:-staging}"
DRY_RUN="${DRY_RUN:-true}"

case "$ENV_NAME" in
  staging) REF="${SUPABASE_PROJECT_REF_STAGING:-}" ;;
  production) REF="${SUPABASE_PROJECT_REF_PRODUCTION:-}" ;;
  *) echo "Usage: $0 <staging|production>" >&2; exit 1 ;;
esac

FUNCTIONS=(ingest-events evidence-copilot cell-summaries generate-report)
if [ "$DRY_RUN" = "true" ]; then
  for fn in "${FUNCTIONS[@]}"; do
    echo "[DRY RUN] Would deploy Edge Function '$fn' to $ENV_NAME (${REF:-<unset>})"
  done
  exit 0
fi

if [ -z "$REF" ]; then
  echo "Refusing deploy: SUPABASE_PROJECT_REF for $ENV_NAME is not set." >&2
  exit 1
fi
for fn in "${FUNCTIONS[@]}"; do
  supabase functions deploy "$fn" --project-ref "$REF"
done
