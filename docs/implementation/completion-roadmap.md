# NetSense Completion Roadmap

Ordered by dependencies from the AI Coding Agent Implementation Playbook.

## Priority 1 — Contract, Privacy & UI Integrity Fixes (Next)
1. **Dashboard explicit demo/live/error states (Section 6.2 & 6.6)**:
   - Remove silent fallback to `DEMO_CELL_STATS` / `DEMO_DIAGNOSTICS` when `fetch` fails (`!res.ok` or network error).
   - Gate demo mode behind explicit `VITE_DEMO_MODE=true` (or unconfigured env) with a visible banner, and show loading, empty, error, and retry states in `App.tsx`.
   - Add Vitest unit tests covering success, loading, empty, error, and explicit demo mode.
2. **Evidence Copilot hardening & evaluation (Section 7)**:
   - Label the service accurately in UI/docs as a **rule-based query/summary service** (not full LLM/RAG).
   - Add Deno tests for prompt injection, restricted-table (`telemetry_events`) refusal, insufficient evidence, and fabricated-source traps.
3. **Android consent persistence & resilient uploader (Section 5.2, 5.6, 5.8)**:
   - Persist `monitoringConsented`, `activeTestsOptIn`, and `dailyActiveDataCapMb` in `SharedPreferences` so pause/withdrawal survives app restart/reboot.
   - Add exponential backoff + jitter and permanent-4xx vs transient-5xx handling in `BatchUploader.kt`.
   - Build consent/status/opt-out UI in `MainActivity.kt` with accessibility labels.

## Priority 2 — End-to-End Integration & Packaging (Section 3.4, 4.7, 8.2, 9.4)
4. **End-to-end synthetic scenario suite (Section 8.2)**:
   - Automated E2E test covering the 14 playbook scenarios across simulator → validation → aggregation → diagnostics → copilot.
5. **Containerized Python analytics worker (Section 9.4)**:
   - Add `analytics/Dockerfile` (non-root, pinned deps, no baked secrets) and documented batch schedule.
6. **Complete canonical docs (Section 11)**:
   - `docs/architecture/data-contracts.md`, `docs/privacy/data-lifecycle.md`, `docs/architecture/deployment-architecture.md`, `docs/implementation/deployment-guide.md`, `docs/implementation/release-checklist.md`, `docs/operations/runbook.md`.

## Priority 3 — Hardware, Staging & Production Gate (External / Owner-Gated)
7. **Physical Android device & `batterystats`/Perfetto benchmark (Section 5.9, 8.4)**.
8. **Hosted `pg_cron` + gateway log verification & backup/restore test (Section 2.5, 9.3, 9.11)**.
9. **Staging E2E test, Android release signing, and legal/privacy sign-off (Section 9.6, 9.12–9.14)**.
