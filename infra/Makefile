.PHONY: up down test test-analytics test-edge-functions test-dashboard test-android verify-db check-all

PYTHON ?= $(if $(wildcard ../.venv/bin/python),../.venv/bin/python,$(if $(wildcard ../.venv/Scripts/python.exe),../.venv/Scripts/python.exe,python3))
PYTEST ?= $(if $(wildcard ../.venv/bin/pytest),../.venv/bin/pytest,$(if $(wildcard ../.venv/Scripts/pytest.exe),../.venv/Scripts/pytest.exe,pytest))
RUFF ?= $(if $(wildcard ../.venv/bin/ruff),../.venv/bin/ruff,$(if $(wildcard ../.venv/Scripts/ruff.exe),../.venv/Scripts/ruff.exe,ruff))

up:
	docker compose up -d --wait

down:
	docker compose down

test: test-analytics

test-analytics:
	$(RUFF) check ../analytics/src ../analytics/tests ../simulator
	$(PYTEST) -c ../analytics/pyproject.toml ../analytics/tests

test-edge-functions:
	cd ../supabase/functions/ingest-events && deno check index.ts http_test.ts && deno test --allow-env --allow-read --allow-net=127.0.0.1 http_test.ts
	cd ../supabase/functions/evidence-copilot && deno check index.ts copilot_test.ts && deno test --allow-env --allow-read copilot_test.ts

test-dashboard:
	npm --prefix ../dashboard run typecheck
	npm --prefix ../dashboard test
	npm --prefix ../dashboard run build

test-android:
	cd ../android && ./gradlew test --no-daemon

verify-db:
	docker exec -i infra-postgres-1 psql -U postgres -d postgres -v ON_ERROR_STOP=1 < ../supabase/scripts/verify_deployment_privacy.sql

check-all: test-analytics test-edge-functions test-dashboard verify-db
