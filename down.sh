#!/bin/bash
# Stops the whole LogGuard lab and DELETES its data (guide 14.4): -v removes the PostgreSQL and Elasticsearch
# volumes, so the next ./up.sh starts from a clean state (default rules and users are seeded again).
# Usage:  ./down.sh     or   make down
set -euo pipefail
cd "$(dirname "$0")"
docker compose -f deploy/docker-compose.yml down -v --remove-orphans
