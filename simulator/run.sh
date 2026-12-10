#!/bin/bash
# Runs one scenario of /sim/scenarios.
# Usage: run.sh <scenario> [arguments...]     (default scenario: normal)
# Example: docker compose run --rm --no-deps simulator brute-force 203.0.113.66 40

SCENARIO=${1:-normal}
[ $# -gt 0 ] && shift
SCRIPT="/sim/scenarios/${SCENARIO}.sh"

if [ ! -f "$SCRIPT" ]; then
  echo "Unknown scenario '$SCENARIO'. Available: $(ls /sim/scenarios | sed 's/\.sh$//' | tr '\n' ' ')"
  exit 1
fi

echo "[simulator] scenario=$SCENARIO arguments=$*"
exec bash "$SCRIPT" "$@"
