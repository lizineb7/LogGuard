#!/bin/bash
# Password guessing: many failed logins for "admin" from ONE IP, 5 per second.
# Triggers the BRUTE_FORCE rule (>= 5 LOGIN_FAILED from the same IP in 60 s).
# Usage: brute-force [attacker-ip] [attempts]     (defaults: 203.0.113.66 30)

AUTH=${AUTH_URL:-http://auth-service:8080}
ATTACKER=${1:-203.0.113.66}
COUNT=${2:-30}

echo "[brute-force] $COUNT failed logins for admin from $ATTACKER"
for i in $(seq 1 "$COUNT"); do
  code=$(curl -s -o /dev/null -w "%{http_code}" --connect-timeout 2 --max-time 10 \
         -X POST "$AUTH/api/login" -H "X-Forwarded-For: $ATTACKER" \
         -d "user=admin" -d "password=wrong$i")
  echo "  attempt $i -> HTTP $code"
  sleep 0.2
done
echo "[brute-force] done"
