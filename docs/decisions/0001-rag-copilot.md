# ADR 0001: Grounded RAG Evidence Copilot

- **Status:** Accepted (default `COPILOT_MODE=rule_based` until owner enables `rag` with D-9/D-11 approvals)
- **Date:** 2026-12-04

## 1. Context & Architecture
NetSense's Evidence Copilot answers operator and community questions over a small, structured dataset (`copilot_diagnostics_v` and `copilot_cell_stats_v`) plus a fixed set of methodology definitions. Because the corpus is structured and small, **v1 uses deterministic structured SQL retrieval over PostgREST views — no vector database or embeddings**.

## 2. Data Sent to an External LLM Provider (When `COPILOT_MODE=rag`)
- **Sent:** Approved aggregate/diagnostic rows (`diagnostic_id`, `coarse_cell_id`, UTC window, `classification`, `evidence_strength`, `prediction_confidence`, `supporting_evidence`, `alternative_explanations`, `observation_count`, `distinct_session_count`, `evidence_source`, `model_version`, `requires_verification`), methodology knowledge cards, and the normalized user question (max 500 chars).
- **Never sent:** Raw `telemetry_events`, GPS coordinates, `device_session_id`, IP addresses, user-agents, or sub-`k` (`< 10` sessions) records.

## 3. Privacy, Retention & Cost Controls
- **Zero-retention / no-training (D-9):** Owner must select a provider/tier with contractual zero-retention and no-training guarantees before enabling `COPILOT_MODE=rag`.
- **Logging (D-12):** Copilot logs metadata only (mode, latency, token counts, validation code); questions, answers, and retrieved records are not stored.
- **Cost & abuse (D-11):** Max 10 retrieved records per request, per-origin rate limiting, circuit breaker, and env-configured daily token budget.
- **Secret handling:** `LLM_API_KEY` lives exclusively in Supabase Edge Function secrets; never in `dashboard/dist/`, git, logs, or fixtures.

## 4. Kill Switch & Deterministic Guardrails
- `COPILOT_MODE=rule_based` (default) disables all LLM calls immediately.
- Every LLM response must pass deterministic server-side validators (JSON schema, 100% citation membership, 100% numeric grounding, cell ID membership, temporal grounding, PII/coordinate denylist, and policy lint). Any failure falls back to the deterministic rule-based answer (`grounding.status = "fallback"`).
