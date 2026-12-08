#!/usr/bin/env bash
set -euo pipefail
ENV_NAME="${1:-staging}"
DRY_RUN="${DRY_RUN:-true}"
BASE_URL="${SUPABASE_URL:-https://<project-ref>.supabase.co}"

if [ "$DRY_RUN" = "true" ]; then
  echo "[DRY RUN] Smoke test ($ENV_NAME): would probe GET $BASE_URL/functions/v1/cell-summaries?mode=regions and OPTIONS $BASE_URL/functions/v1/ingest-events"
  exit 0
fi

curl -fsS -o /dev/null -w "cell-summaries regions HTTP %{http_code}\n" "$BASE_URL/functions/v1/cell-summaries?mode=regions"
curl -fsS -X OPTIONS -o /dev/null -w "ingest-events OPTIONS HTTP %{http_code}\n" "$BASE_URL/functions/v1/ingest-events"
