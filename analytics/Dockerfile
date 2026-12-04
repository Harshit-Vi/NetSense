FROM python:3.11.11-slim

ENV PYTHONDONTWRITEBYTECODE=1 \
    PYTHONUNBUFFERED=1

WORKDIR /app

# Create non-root user for batch execution
RUN useradd --create-home --shell /bin/bash rciuser

COPY analytics/pyproject.toml /app/analytics/pyproject.toml
COPY analytics/constraints.txt /app/analytics/constraints.txt
COPY analytics/src /app/analytics/src

RUN pip install --no-cache-dir --upgrade pip \
    && pip install --no-cache-dir -c /app/analytics/constraints.txt "/app/analytics[ml]"

USER rciuser

ENTRYPOINT ["python", "-m", "rci.reporting.diagnostics"]
