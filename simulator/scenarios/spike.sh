#!/bin/bash
# Traffic spike: 500 page views of the shop by 20 parallel visitors, as fast as possible.
# Shows a jump on the "requests per minute" dashboard. Not an attack: no rule should fire.
# Usage: spike [requests] [parallel]     (defaults: 500 20)

WEB=${WEB_URL:-http://web-service:8080}
TOTAL=${1:-500}
PARALLEL=${2:-20}
PER_WORKER=$(( (TOTAL + PARALLEL - 1) / PARALLEL ))

echo "[spike] $TOTAL requests on $WEB/products with $PARALLEL parallel visitors"
start=$(date +%s)
for worker in $(seq 1 "$PARALLEL"); do
  ( for i in $(seq 1 "$PER_WORKER"); do
      curl -s -o /dev/null --connect-timeout 2 --max-time 10 -H "X-Forwarded-For: 10.0.2.$worker" "$WEB/products"
    done ) &
done
wait
echo "[spike] done in $(( $(date +%s) - start ))s"
