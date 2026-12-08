#!/usr/bin/env bash
set -euo pipefail
ARTIFACT="${1:-}"
if [ -z "$ARTIFACT" ] || [ ! -f "$ARTIFACT" ]; then
  echo "Usage: $0 <path-to-aab-or-apk>" >&2
  exit 1
fi
jarsigner -verify -verbose -certs "$ARTIFACT" | tail -n 20
keytool -printcert -jarfile "$ARTIFACT" | grep -E "Owner:|SHA256:" || true
