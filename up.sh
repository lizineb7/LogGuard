#!/bin/bash
# Starts the whole LogGuard lab with one command (guide 14.4): builds the images, starts every container,
# then waits until the platform answers and prints the URLs.
# Usage (Git Bash, WSL, Linux, macOS):  ./up.sh        or   make up
set -euo pipefail
cd "$(dirname "$0")"
COMPOSE="docker compose -f deploy/docker-compose.yml"

$COMPOSE up -d --build

echo "Waiting for the LogGuard platform on http://localhost:8080 (first start: 1 to 3 minutes) ..."
for _ in $(seq 1 60); do
  if curl -sf -o /dev/null http://localhost:8080/login.html; then
    echo
    echo "LogGuard is up:"
    echo "  LogGuard UI        http://localhost:8080          admin / admin123    analyst / analyst123"
    echo "  Shop website       http://localhost:8081          admin / secret"
    echo "  Grafana            http://localhost:3000/d/loguard-traffic"
    echo "  MailHog (emails)   http://localhost:8025"
    echo "  Elasticsearch      http://localhost:9200/logs-*/_count"
    exit 0
  fi
  printf '.'
  sleep 5
done
echo
echo "The platform did not answer within 5 minutes. Check: $COMPOSE logs loguard"
exit 1
