# Canonical Telemetry Contract Fixtures (`schemas/examples/`)

Every consumer (Android Kotlin, Supabase Edge `ingest-events`, PostgreSQL, Python `rci.preprocessing.validation`, Dashboard) validates against these shared fixtures.

| Fixture | Category | Android (`TelemetryFixtureParityTest`) | Edge (`validate_test.ts`) | PostgreSQL (`verify_contract_fixtures.sql`) | Python (`validate_events`) |
| :--- | :--- | :---: | :---: | :---: | :---: |
| `valid_minimum_event.json` | 1. Valid minimum | Accept | Accept | Accept | Accept |
| `valid_signal_sample.json` | 2. Valid w/ radio metrics | Accept | Accept | Accept | Accept |
| `valid_missing_optional.json` | 3. Valid w/ missing optional (`null`) | Accept | Accept | Accept | Accept |
| `valid_network_loss.json` | Valid network loss | Accept | Accept | Accept | Accept |
| `valid_performance_sample.json` | Valid performance sample | Accept | Accept | Accept | Accept |
| `invalid_exact_timestamp.json` | 4. Invalid timestamp | Reject | Reject | Reject (`chk_event_time_bucket_15m_utc`) | Reject |
| `invalid_coarse_cell_id.json` | 5. Invalid coarse cell ID | Reject | Reject | Reject (`chk_coarse_cell_id_geohash7`) | Reject |
| `invalid_event_type.json` | 6. Unsupported event type | Reject | Reject | Reject (`chk_event_type`) | Reject |
| `invalid_network_type.json` | 7. Unsupported network type | Reject | Reject | Reject (`chk_network_type`) | Reject |
| `invalid_rsrp_out_of_range.json` | 8. Out-of-range signal | Reject | Reject | Reject (`chk_rsrp_range`) | Reject |
| `batch_duplicate_event_id.json` | 9. Duplicate `event_id` | Room `IGNORE` | Deduplicate (`duplicateCount`) | `ON CONFLICT DO NOTHING` | `deduplicate_events` |
| `invalid_missing_required.json` | 10a. Missing required field | Reject | Reject | Reject (`NOT NULL`) | Reject |
| `invalid_malformed_json.txt` | 10b. Malformed JSON | Reject | Reject (`400`) | N/A (not valid JSON) | Reject |
| `invalid_raw_coordinates.json` | Raw coordinates | Reject | Reject (`additionalProperties`) | Ignored by `jsonb_populate_record` | Reject |
| `invalid_unknown_field.json` | Unknown property | Reject | Reject (`additionalProperties`) | Ignored by `jsonb_populate_record` | Reject |
