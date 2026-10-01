# Privacy Policy (Project Placeholder)

## Data collected (intended)
- Coarse, anonymized connectivity telemetry.
- Time-bucketed, non-identifying signal and network metrics.
- Aggregated location cells (not precise GPS traces).

## Data never collected
- Raw personal identifiers (name, email, phone number).
- Exact long-term device identifiers.
- Precise location history linked to a person.

## k-Anonymity policy
- Analytics outputs should enforce a minimum crowd size `k` before publication.
- Default scaffold target: `k >= 10` (tunable by governance decision).
- Records below threshold must be suppressed or aggregated.

> This file is a non-legal placeholder and must be reviewed before deployment.
