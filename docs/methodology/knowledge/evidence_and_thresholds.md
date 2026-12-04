# Evidence Strength, Sessions, and Privacy Thresholds

- **Sessions are not people:** `distinct_session_count` counts rotating 60-minute pseudonymous session IDs, not unique human contributors or devices.
- **Minimum publication threshold (`k = 10`):** Aggregates and diagnostics are published only when `distinct_session_count >= 10` and `observation_count >= 15`.
- **Synthetic caveat:** Simulator-derived records validate pipeline behavior only, not real-world RF performance.
