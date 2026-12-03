# NetSense Deployment Architecture

## 1. Component Topology
- **Mobile Client (`android/`)**: Native Kotlin app (APK for controlled testing, AAB for Play Store) uploading batches via HTTPS to `ingest-events` using the Supabase `anon` key.
- **Backend & Database (`supabase/`)**: Hosted Supabase PostgreSQL + PostGIS (`mclsqtozlkyhqgrbxolt`), RLS-enforced tables, and Deno Edge Functions (`ingest-events`, `evidence-copilot`).
- **Analytics Worker (`analytics/Dockerfile`)**: Non-root Python 3.11 container running `python -m rci.reporting.diagnostics` on a trusted schedule with `SUPABASE_SERVICE_ROLE_KEY` injected at runtime.
- **Web Dashboard (`dashboard/`)**: Static React + TypeScript + Vite bundle served over HTTPS with only `VITE_SUPABASE_URL` and `VITE_SUPABASE_ANON_KEY`.

## 2. Environment Isolation
- **Development**: Local Docker PostGIS (`infra/docker-compose.yml`), local `.env`, and explicit demo mode (`VITE_DEMO_MODE=true`).
- **Staging / Production**: Separate Supabase projects and credentials; `VITE_DEMO_MODE` disabled in production; `SUPABASE_SERVICE_ROLE_KEY` restricted strictly to server-side analytics and Edge Functions.
