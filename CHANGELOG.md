# Changelog

All notable changes to NetSense are documented in this file.

## [0.1.0] - 2026-12-07
### Added
- Privacy-preserving Android telemetry collection (`prod`/`demo` flavors, R8 release shrink, network security config, string-resource localization, 2.5D/2D connectivity map, Insights, Inspector, Contribution, Settings, Share).
- Supabase ingestion (`ingest-events`), Evidence Copilot (`evidence-copilot`, rule-based default + grounded RAG), `cell-summaries` (regions + trend modes), and deterministic `generate-report`.
- PostgreSQL + PostGIS migrations with `k >= 10` RLS/CHECK constraints, atomic `publish_analytics_run` RPC, daily `connectivity_level_history`, and `connectivity_region_counts_v`.
- Python analytics engine (`rules-v2`, `conn-rules-v1`, 30-day history merge, level aging/retraction lifecycle, experimental `--method ml`).
- React + TypeScript dashboard (`ConnectivityLevelsPanel`, history trends, glossary, CSV/print reports, CSP `_headers`, `privacy.html`).
- Approved Terrain N visual identity (`assets/netsense-approved-app-icon.jpg`, `design/tokens.json`, SVG/monochrome/wordmark assets).
