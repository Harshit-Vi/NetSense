# NetSense Data Contracts & Versioning

## 1. Canonical Schemas & Lockfile
All canonical schemas use JSON Schema Draft 2020-12 (`additionalProperties: false`) and are SHA-256 locked in [contract.lock.json](../../schemas/contract.lock.json):
- **Telemetry**: [telemetry_event.schema.json](../../schemas/telemetry_event.schema.json)
- **Diagnostics**: [diagnostic_result.schema.json](../../schemas/diagnostic_result.schema.json)
- **Connectivity Cell Summaries**: [connectivity_cell.schema.json](../../schemas/connectivity_cell.schema.json) (`contract_version: "1.0"`, levels `strong | moderate | weak | unknown`)
- **Community Reports**: [community_report.schema.json](../../schemas/community_report.schema.json) (`contract_version: "1.0"`, `period_days: 7 | 30 | 90`)
- **OpenAPI**: [openapi.yaml](../api/openapi.yaml) (`v0.2.0` covering `/ingest-events`, `/evidence-copilot`, `/cell-summaries`, and `/generate-report`).

## 2. Cross-Layer Parity
All five layers enforce identical field names, enums, nullability, 7-char geohash (`^[0-9b-hjkmnp-z]{7}$`), 15-min UTC boundary (`^\d{4}-\d{2}-\d{2}T\d{2}:(00|15|30|45):00Z$`), and `wifi` cellular-field exclusion:
1. **Android Kotlin**: `TelemetryEvent.kt`, `ConnectivityCellModels.kt`
2. **Simulator**: `simulator/scenarios/engine.py`
3. **Edge Ingestion & APIs**: `supabase/functions/ingest-events/validate.ts` (Ajv 2020), `cell-summaries/index.ts`, `generate-report/index.ts`
4. **PostgreSQL**: `20261001000000_telemetry_events_and_public_cell_stats.sql`, `20261101000000_cell_diagnostics_and_ml_outputs.sql`, `20261205000000_p3_connectivity_cell_levels.sql`, and `20261206000000_wp60_atomic_levels_and_regions.sql` (atomic `publish_analytics_run` RPC)
5. **Analytics & Dashboard**: `analytics/src/rci/preprocessing/validation.py`, `analytics/src/rci/reporting/diagnostics.py`, `dashboard/src/types.ts`, `dashboard/src/api/cellSummaries.ts`

## 3. Shared Fixtures & Version Identifiers
- Shared telemetry fixtures live in `schemas/examples/` (`valid_*.json`, `invalid_*.json`) and are executed in Python (`test_schema_contract.py`), Deno (`validate_test.ts`), and Android (`TelemetryFixtureParityTest.kt`).
- Connectivity summary fixtures live in `schemas/examples/connectivity_cell/` (`test_p4_cell_summary_contract.py`).
- Diagnostic outputs record `model_version` (`rules-v1`, `rules-v2`, `root-cause-xgb-v1`), `rules_version` (`conn-rules-v1`), and `evidence_source` (`observed_aggregate` vs `inferred_estimate`).
