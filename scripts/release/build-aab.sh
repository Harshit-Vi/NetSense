#!/usr/bin/env bash
set -euo pipefail
VERIFY_ONLY=false
if [ "${1:-}" = "--verify-only" ]; then VERIFY_ONLY=true; fi

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$SCRIPT_DIR/../../android"

if [ "$VERIFY_ONLY" = "false" ]; then
  ./gradlew bundleProdRelease --no-daemon
fi

AAB=$(find app/build/outputs/bundle/prodRelease -name '*.aab' | head -n 1 || true)
if [ -z "$AAB" ]; then
  echo "No prodRelease AAB found." >&2
  exit 1
fi
SIZE=$(stat -c%s "$AAB" 2>/dev/null || wc -c < "$AAB")
SHA=$(sha256sum "$AAB" 2>/dev/null | awk '{print $1}' || shasum -a 256 "$AAB" | awk '{print $1}')
echo "AAB: $AAB"
echo "Size: $SIZE bytes"
echo "SHA256: $SHA"
