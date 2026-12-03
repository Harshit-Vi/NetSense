# NetSense Data Contracts & Versioning

## 1. Canonical Schemas
- **Telemetry**: [telemetry_event.schema.json](file:///c:/Users/rishu/GitHub/NetSense/schemas/telemetry_event.schema.json) (JSON Schema Draft 2020-12, `additionalProperties: false`).
- **Diagnostics**: [diagnostic_result.schema.json](file:///c:/Users/rishu/GitHub/NetSense/schemas/diagnostic_result.schema.json) (JSON Schema Draft 2020-12, `additionalProperties: false`).
- **OpenAPI**: [openapi.yaml](file:///c:/Users/rishu/GitHub/NetSense/docs/api/openapi.yaml) (`v0.2.0`).

## 2. Cross-Layer Parity
All five layers enforce identical field names, enums, nullability, 7-char geohash (`^[0-9b-hjkmnp-z]{7}$`), 15-min UTC boundary (`^\d{4}-\d{2}-\d{2}T\d{2}:(00|15|30|45):00Z$`), and `wifi` cellular-field exclusion:
1. **Android Kotlin**: `TelemetryEvent.kt`
2. **Simulator**: `simulator/scenarios/engine.py`
3. **Edge Ingestion**: `supabase/functions/ingest-events/validate.ts` (Ajv 2020)
4. **PostgreSQL**: `20261001000000_telemetry_events_and_public_cell_stats.sql` & `20261101000000_cell_diagnostics_and_ml_outputs.sql`
5. **Analytics & Dashboard**: `analytics/src/rci/preprocessing/validation.py` & `dashboard/src/types.ts`

## 3. Shared Fixtures & Version Identifiers
- Shared fixtures live in `schemas/examples/` (`valid_*.json`, `invalid_*.json`) and are executed in both Python (`test_schema_contract.py`) and Deno (`validate_test.ts`).
- Diagnostic outputs record `model_version` (`rules-v1`, `root-cause-xgb-v1`) and `evidence_source` (`observed_aggregate` vs `inferred_estimate`).
