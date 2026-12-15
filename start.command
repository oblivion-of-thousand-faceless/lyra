#!/bin/bash
# Runs LYRA locally on macOS: PostgreSQL in Docker plus Spring Boot. Double-click to start.
cd "$(dirname "$0")" || exit 1

if ! docker info >/dev/null 2>&1; then
  echo "Starting Docker Desktop..."; open -a Docker; sleep 15
fi
docker compose -f docker-compose.dev.yml up -d

PORT=${KABINET_PORT:-8810}
if lsof -i ":$PORT" >/dev/null 2>&1; then
  echo "LYRA is already running on port $PORT"
else
  (cd backend && nohup ./mvnw -q spring-boot:run >> ../.kabinet.log 2>&1 &)
  disown
  echo "Starting... (log: .kabinet.log)"; sleep 12
fi
open "http://localhost:$PORT/"
echo "  LYRA: http://localhost:$PORT/"
