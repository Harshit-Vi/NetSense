# NetSense Threat Model (`G7.4`)

## Trust Boundaries
1. **Android Edge -> `ingest-events`**: Untrusted client payloads. Enforced by JSON Schema (`additionalProperties: false`), `MAX_PAYLOAD_BYTES`, 15-minute UTC bucketing, coarse geohash (5–7 chars), rotating pseudonymous session IDs, and rate limiting.
2. **Public Dashboard / Android Map -> `cell-summaries` & `generate-report`**: Public read-only endpoints. Enforced by `k >= 10` distinct sessions, `observation_count >= 15` (`>= 45` / `>= 3` windows for non-`unknown` levels), `chk_connectivity_history_non_unknown_requires_evidence`, `Cache-Control: no-store`, and CSP/HSTS headers (`dashboard/public/_headers`).
3. **`evidence-copilot`**: Rule-based default (`COPILOT_MODE=rule_based`), NFKC/zero-width normalization against restricted-data requests, citation grounding, and no-store cache headers.
4. **CI / Deploy Workflows**: Read-only `contents: read` by default; production deploy requires `environment: production`, `SUPABASE_PROJECT_REF_PRODUCTION` env var match, and explicit `dry_run=false`.
