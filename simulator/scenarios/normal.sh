#!/bin/bash
# Baseline traffic, runs forever: what a normal day looks like on the dashboards.
# Each round, one visitor (random IP from a pool of 20) browses the shop, logs in correctly,
# places an order, and sometimes logs out. No attack: this must never trigger an alert.

WEB=${WEB_URL-http://web-service:8080}   # WEB_URL="" skips the website
AUTH=${AUTH_URL:-http://auth-service:8080}
API=${API_URL:-http://api-service:8080}
CURL="curl -s -o /dev/null --connect-timeout 2 --max-time 10"

USERS=(admin alice bob)
PASSWORDS=(secret alice123 bob123)

echo "[normal] baseline traffic: web=${WEB:-off} auth=$AUTH api=$API"
while true; do
  IP="10.0.1.$((RANDOM % 20 + 1))"
  i=$((RANDOM % 3))
  LOGIN=${USERS[$i]}
  PRODUCT=$((RANDOM % 6 + 1))

  if [ -n "$WEB" ]; then
    $CURL -H "X-Forwarded-For: $IP" "$WEB/products"
    $CURL -H "X-Forwarded-For: $IP" "$WEB/product?id=$PRODUCT"
    if [ $((RANDOM % 5)) -eq 0 ]; then
      # sometimes through the website's login form (web-service -> auth-service, visitor IP forwarded)
      $CURL -H "X-Forwarded-For: $IP" -X POST "$WEB/login" -d "user=$LOGIN" -d "password=${PASSWORDS[$i]}"
    fi
  fi
  $CURL -H "X-Forwarded-For: $IP" -X POST "$AUTH/api/login" -d "user=$LOGIN" -d "password=${PASSWORDS[$i]}"
  $CURL -H "X-Forwarded-For: $IP" -H "Content-Type: application/json" \
        -d "{\"user\":\"$LOGIN\",\"productId\":$PRODUCT,\"quantity\":$((RANDOM % 3 + 1))}" \
        "$API/api/orders"
  if [ $((RANDOM % 4)) -eq 0 ]; then
    $CURL -H "X-Forwarded-For: $IP" -X POST "$AUTH/api/logout" -d "user=$LOGIN"
  fi

  sleep 0.5
done
