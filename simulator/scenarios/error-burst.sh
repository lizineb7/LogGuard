#!/bin/bash
# Error burst: api-service fails 60% of its requests for 45 s (chaos incident), and we send orders meanwhile.
# Each failure gives INTERNAL_ERROR + HTTP_REQUEST 500 -> ERROR_BURST (>= 10 errors in 30 s) within seconds.
# Usage: error-burst [durationSec] [errorRate]     (defaults: 45 0.6)

API=${API_URL:-http://api-service:8080}
DURATION=${1:-45}
RATE=${2:-0.6}

echo "[error-burst] incident on api-service: errorRate=$RATE for ${DURATION}s"
curl -s -X POST "$API/sim/incident?errorRate=$RATE&durationSec=$DURATION"
echo
ok=0; failed=0
for i in $(seq 1 60); do
  code=$(curl -s -o /dev/null -w "%{http_code}" --connect-timeout 2 --max-time 10 \
         -H "X-Forwarded-For: 10.0.1.$((RANDOM % 20 + 1))" -H "Content-Type: application/json" \
         -d "{\"user\":\"alice\",\"productId\":$((RANDOM % 6 + 1)),\"quantity\":1}" "$API/api/orders")
  if [ "$code" = "201" ]; then ok=$((ok + 1)); else failed=$((failed + 1)); fi
  sleep 0.5
done
echo "[error-burst] 60 orders sent: $ok accepted, $failed failed (the incident ends by itself after ${DURATION}s)"
