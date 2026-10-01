# NetSense - Rural Connectivity Intelligence

NetSense is a privacy-preserving starter repository for rural connectivity intelligence research and prototyping.

## Pitch
This project provides a structured foundation to collect anonymized network telemetry, analyze coverage risk, and generate evidence-informed infrastructure priorities.

## Architecture (placeholder)
```text
Android App -> Supabase Ingest -> Analytics Pipeline -> Dashboard
                    ^                   |
                    |                   v
                 Simulator --------> Evaluation
```

## Quickstart
1. Copy `.env.example` to `.env` and fill local non-production values.
2. Start local services: `make -C infra up`
3. Seed local database: `make -C infra seed`
4. Run analytics tests: `pytest analytics/tests`

> Status: scaffold only; replace placeholders before production use.
