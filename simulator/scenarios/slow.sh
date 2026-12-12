#!/bin/bash
# Slowness: one service answers slowly for 90 s (80% of requests get +1.5 s), and we send traffic meanwhile.
# Average latency goes from ~200 ms to ~1250 ms -> LATENCY_SPIKE (average >= 1000 ms over 60 s, >= 10 requests).
# Usage: slow [service] [durationSec]     service = api-service (default), auth-service or web-service

SERVICE=${1:-api-service}
DURATION=${2:-90}
case "$SERVICE" in
  api-service)  URL=${API_URL:-http://api-service:8080} ;;
  auth-service) URL=${AUTH_URL:-http://auth-service:8080} ;;
  web-service)  URL=${WEB_URL:-http://web-service:8080} ;;
  *) echo "Unknown service '$SERVICE' (api-service, auth-service or web-service)"; exit 1 ;;
esac
[ -z "$URL" ] && URL="http://$SERVICE:8080"

request() {
  local ip="10.0.1.$((RANDOM % 20 + 1))"
  case "$SERVICE" in
    api-service)  curl -s -o /dev/null --max-time 15 -H "X-Forwarded-For: $ip" -H "Content-Type: application/json" \
                       -d "{\"user\":\"bob\",\"productId\":2,\"quantity\":1}" "$URL/api/orders" ;;
    auth-service) curl -s -o /dev/null --max-time 15 -H "X-Forwarded-For: $ip" -X POST "$URL/api/login" \
                       -d "user=bob" -d "password=bob123" ;;
    web-service)  curl -s -o /dev/null --max-time 15 -H "X-Forwarded-For: $ip" "$URL/products" ;;
  esac
}

echo "[slow] incident on $SERVICE: slowRate=0.8 for ${DURATION}s"
curl -s -X POST "$URL/sim/incident?slowRate=0.8&durationSec=$DURATION"
echo
# 3 visitors in parallel, 15 requests each: about 45 slow requests in ~25 s
for worker in 1 2 3; do
  ( for i in $(seq 1 15); do request; done ) &
done
wait
echo "[slow] done: 45 requests sent (the incident ends by itself after ${DURATION}s)"
