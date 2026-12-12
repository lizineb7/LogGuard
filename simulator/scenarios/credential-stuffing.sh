#!/bin/bash
# Credential stuffing: one IP tries many DIFFERENT user names (a leaked list), each once, 4 per second.
# Every attempt fails, so the BRUTE_FORCE rule fires (it counts LOGIN_FAILED per IP, whatever the user).
# Usage: credential-stuffing [attacker-ip] [attempts]     (defaults: 203.0.113.77 20)

AUTH=${AUTH_URL:-http://auth-service:8080}
ATTACKER=${1:-203.0.113.77}
COUNT=${2:-20}
USERS=(root admin test guest alice bob oracle support info user demo operator backup postgres ftp www)

echo "[credential-stuffing] $COUNT logins with different user names from $ATTACKER"
for i in $(seq 1 "$COUNT"); do
  USER_NAME=${USERS[$(( (i - 1) % ${#USERS[@]} ))]}
  code=$(curl -s -o /dev/null -w "%{http_code}" --connect-timeout 2 --max-time 10 \
         -X POST "$AUTH/api/login" -H "X-Forwarded-For: $ATTACKER" \
         -d "user=$USER_NAME" -d "password=Winter2026!")
  echo "  $USER_NAME -> HTTP $code"
  sleep 0.25
done
echo "[credential-stuffing] done"
