#!/bin/bash
# Account compromise: 4 failed logins for "admin", then the right password, all from the same IP.
# 4 failures stay under BRUTE_FORCE (5), but the success after >= 3 failures fires SUSPICIOUS_LOGIN (CRITICAL).
# Usage: compromise [attacker-ip]     (default: 198.51.100.23)

AUTH=${AUTH_URL:-http://auth-service:8080}
ATTACKER=${1:-198.51.100.23}
CURL="curl -s -o /dev/null -w %{http_code} --connect-timeout 2 --max-time 10"

echo "[compromise] 4 wrong passwords, then the right one, for admin from $ATTACKER"
for pw in 123456 password admin2026 qwerty; do
  code=$($CURL -X POST "$AUTH/api/login" -H "X-Forwarded-For: $ATTACKER" -d "user=admin" -d "password=$pw")
  echo "  admin / $pw -> HTTP $code"
  sleep 1
done
# the success may meet a simulated 500 (about 3%): retry until it really succeeds
for try in 1 2 3; do
  code=$($CURL -X POST "$AUTH/api/login" -H "X-Forwarded-For: $ATTACKER" -d "user=admin" -d "password=secret")
  echo "  admin / (correct password) -> HTTP $code"
  [ "$code" = "200" ] && break
  sleep 1
done
echo "[compromise] done"
