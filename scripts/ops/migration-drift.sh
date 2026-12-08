#!/usr/bin/env bash
set -euo pipefail
# Read-only migration drift detector (never writes to hosted DB).
REMOTE_LIST_FILE="${1:-}"
LOCAL_FILES=$(ls -1 supabase/migrations/*.sql | xargs -n1 basename | sed 's/_.*//' | sort)
echo "Local migrations ($(echo "$LOCAL_FILES" | wc -l | tr -d ' ')):"
echo "$LOCAL_FILES"

if [ -n "$REMOTE_LIST_FILE" ] && [ -f "$REMOTE_LIST_FILE" ]; then
  REMOTE_VERSIONS=$(grep -oE '[0-9]{14}' "$REMOTE_LIST_FILE" | sort -u || true)
  echo "Pending (local minus remote):"
  comm -23 <(echo "$LOCAL_FILES") <(echo "$REMOTE_VERSIONS") || true
else
  echo "No remote migration list file supplied; run 'supabase migration list > remote.txt' and pass it as arg 1."
fi
