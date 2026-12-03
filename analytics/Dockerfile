FROM python:3.11-slim

ENV PYTHONDONTWRITEBYTECODE=1 \
    PYTHONUNBUFFERED=1

WORKDIR /app

# Create non-root user for batch execution
RUN useradd --create-home --shell /bin/bash rciuser

COPY analytics/pyproject.toml /app/analytics/pyproject.toml
COPY analytics/src /app/analytics/src
COPY schemas /app/schemas
COPY simulator /app/simulator

RUN pip install --no-cache-dir --upgrade pip \
    && pip install --no-cache-dir "/app/analytics[ml]"

USER rciuser

ENTRYPOINT ["python", "-m", "rci.reporting.diagnostics"]
