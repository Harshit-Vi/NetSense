.PHONY: up down seed pipeline test

up:
	docker compose up -d

down:
	docker compose down

seed:
	@echo "TODO: apply supabase/seed.sql to local database"

pipeline:
	@echo "TODO: run analytics pipeline"

test:
	pytest -c ../analytics/pyproject.toml ../analytics/tests
