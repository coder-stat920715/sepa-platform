#!/usr/bin/env bash
# End-to-end smoke test through the API gateway. Creates its own accounts, so it can be re-run at any time.
# Needs: curl, jq, python3.  Stack running with the "local" profile on gateway (token endpoint) and fraud (demo sanctions).
#   GATEWAY=http://localhost:8080 ./scripts/smoke-test.sh
set -uo pipefail
GATEWAY="${GATEWAY:-http://localhost:8080}"
PASS=0; FAIL=0

newkey()  { python3 -c 'import uuid;print(uuid.uuid4())'; }
newiban() { python3 - <<'PY'
import random
bban = "ABNA%010d" % random.randint(0, 10**10 - 1)
n = int("".join(str(int(c, 36)) for c in bban + "NL00"))
print("NL%02d%s" % (98 - n % 97, bban))
PY
}
check() { # description expected actual
  if [ "$2" = "$3" ]; then PASS=$((PASS+1)); printf '  \033[32mPASS\033[0m %s\n' "$1"
  else FAIL=$((FAIL+1)); printf '  \033[31mFAIL\033[0m %s (expected: %s, got: %s)\n' "$1" "$2" "$3"; fi
}
api() { # method path [json] [extra curl args...]   uses $TOKEN
  local method="$1" path="$2" body="${3:-}"; shift 3 2>/dev/null || shift $#
  if [ -n "$body" ]; then
    curl -sS -X "$method" "$GATEWAY$path" -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' -d "$body" "$@"
  else
    curl -sS -X "$method" "$GATEWAY$path" -H "Authorization: Bearer $TOKEN" "$@"
  fi
}
code() { curl -s -o /dev/null -w '%{http_code}' "$@"; }
create_account() { # iban [deposit]
  api POST /api/v1/accounts "{\"iban\":\"$1\",\"ownerName\":\"Smoke Test\"}" >/dev/null
  [ -n "${2:-}" ] && api POST "/api/v1/accounts/$1/deposits" "{\"amount\":\"$2\"}" >/dev/null
  return 0
}
balance() { api GET "/api/v1/accounts/$1" | jq -r '.balance'; }
pay() { # debtor creditor amount [key] [extra curl args...]  -> payment json
  local d="$1" c="$2" a="$3" k="${4:-$(newkey)}"; shift 4 2>/dev/null || shift $#
  api POST /api/v1/payments "{\"debtorIban\":\"$d\",\"creditorIban\":\"$c\",\"amount\":\"$a\",\"reference\":\"smoke\"}" \
      -H "Idempotency-Key: $k" "$@"
}
wait_final() { # paymentId -> final status json
  local out
  for _ in $(seq 1 40); do
    out="$(api GET "/api/v1/payments/$1")"
    [ "$(jq -r .status <<<"$out")" != "PENDING" ] && { echo "$out"; return; }
    sleep 1
  done
  echo "$out"
}

echo "== token"
TOKEN="$(curl -fsS "$GATEWAY/dev/token" | jq -r .access_token)" || { echo "cannot get a dev token: run the gateway with SPRING_PROFILES_ACTIVE=local"; exit 2; }
READ_TOKEN="$(curl -fsS "$GATEWAY/dev/token?scope=accounts:read" | jq -r .access_token)"

echo "== 1. happy path: 125.00 moves from debtor to creditor"
D=$(newiban); C=$(newiban); create_account "$D" 1000.00; create_account "$C"
P=$(pay "$D" "$C" 125.00); ID=$(jq -r .paymentId <<<"$P")
check "payment accepted as PENDING" PENDING "$(jq -r .status <<<"$P")"
F=$(wait_final "$ID")
check "payment COMPLETED" COMPLETED "$(jq -r .status <<<"$F")"
check "debtor balance 875" 875 "$(balance "$D")"
check "creditor balance 125" 125 "$(balance "$C")"

echo "== 2. idempotency: same key replays, different body is refused"
KEY=$(newkey)
H1=$(pay "$D" "$C" 5.00 "$KEY" -D /tmp/smoke-h1.txt); ID1=$(jq -r .paymentId <<<"$H1")
H2=$(pay "$D" "$C" 5.00 "$KEY" -D /tmp/smoke-h2.txt); ID2=$(jq -r .paymentId <<<"$H2")
check "replay returns the same payment id" "$ID1" "$ID2"
check "replay header set" yes "$(grep -qi '^idempotent-replayed: true' /tmp/smoke-h2.txt && echo yes || echo no)"
check "different body with same key -> 422" 422 "$(code -X POST "$GATEWAY/api/v1/payments" -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' -H "Idempotency-Key: $KEY" -d "{\"debtorIban\":\"$D\",\"creditorIban\":\"$C\",\"amount\":\"6.00\"}")"
wait_final "$ID1" >/dev/null
check "payment charged once (875 - 5 = 870)" 870 "$(balance "$D")"

echo "== 3. fraud: boundary and high value"
RICH=$(newiban); create_account "$RICH" 20000.00
B=$(pay "$RICH" "$C" 10000.00); BF=$(wait_final "$(jq -r .paymentId <<<"$B")")
check "exactly 10000.00 is allowed" COMPLETED "$(jq -r .status <<<"$BF")"
H=$(pay "$RICH" "$C" 10000.01); HF=$(wait_final "$(jq -r .paymentId <<<"$H")")
check "10000.01 rejected" REJECTED "$(jq -r .status <<<"$HF")"
check "reason HIGH_VALUE" HIGH_VALUE "$(jq -r .failureReason <<<"$HF")"

echo "== 4. fraud: sanctioned creditor"
S=$(pay "$RICH" NL02ABNA0123456789 10.00); SF=$(wait_final "$(jq -r .paymentId <<<"$S")")
check "sanctioned creditor rejected" REJECTED "$(jq -r .status <<<"$SF")"
check "reason SANCTIONED_IBAN" SANCTIONED_IBAN "$(jq -r .failureReason <<<"$SF")"

echo "== 5. saga: ledger refuses (insufficient funds) -> FAILED, nothing moved"
POOR=$(newiban); create_account "$POOR" 50.00
Q=$(pay "$POOR" "$C" 75.00); QF=$(wait_final "$(jq -r .paymentId <<<"$Q")")
check "payment FAILED" FAILED "$(jq -r .status <<<"$QF")"
check "reason insufficient-funds" insufficient-funds "$(jq -r .failureReason <<<"$QF")"
check "poor balance unchanged" 50 "$(balance "$POOR")"

echo "== 6. velocity: 6 payments in a burst, exactly one rejected"
VD=$(newiban); create_account "$VD" 100.00
IDS=()
for i in 1 2 3 4 5 6; do
  ( pay "$VD" "$C" 1.00 | jq -r .paymentId > "/tmp/smoke-vel-$i.txt" ) &
done
wait
for i in 1 2 3 4 5 6; do IDS+=("$(cat /tmp/smoke-vel-$i.txt)"); done
REJ=0; DONE=0; REASON=""
for id in "${IDS[@]}"; do
  R=$(wait_final "$id"); S=$(jq -r .status <<<"$R")
  [ "$S" = REJECTED ] && { REJ=$((REJ+1)); REASON=$(jq -r .failureReason <<<"$R"); }
  [ "$S" = COMPLETED ] && DONE=$((DONE+1))
done
check "one payment rejected" 1 "$REJ"; check "reason VELOCITY" VELOCITY "$REASON"; check "five completed" 5 "$DONE"

echo "== 7. gateway security"
check "no token -> 401" 401 "$(code "$GATEWAY/api/v1/accounts/$D")"
check "read-only token cannot pay -> 403" 403 "$(code -X POST "$GATEWAY/api/v1/payments" -H "Authorization: Bearer $READ_TOKEN" -H 'Content-Type: application/json' -H 'Idempotency-Key: x1' -d '{}')"
check "internal transfers endpoint not exposed -> 403" 403 "$(code -X POST "$GATEWAY/api/v1/transfers" -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' -d '{}')"
check "missing Idempotency-Key -> 400" 400 "$(code -X POST "$GATEWAY/api/v1/payments" -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' -d "{\"debtorIban\":\"$D\",\"creditorIban\":\"$C\",\"amount\":\"1.00\"}")"
check "invalid IBAN -> 400" 400 "$(code -X POST "$GATEWAY/api/v1/payments" -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' -H 'Idempotency-Key: x2' -d "{\"debtorIban\":\"NL00BAD\",\"creditorIban\":\"$C\",\"amount\":\"1.00\"}")"
check "correlation id echoed" smoke-corr-1 "$(curl -s -D - -o /dev/null "$GATEWAY/api/v1/accounts/$D" -H "Authorization: Bearer $TOKEN" -H 'X-Correlation-ID: smoke-corr-1' | tr -d '\r' | awk -F': ' 'tolower($1)=="x-correlation-id"{print $2}')"

echo "== 8. rate limiting (payments: 10 req/s, burst 20)"
THROTTLED=0
for i in $(seq 1 60); do
  c=$(code "$GATEWAY/api/v1/payments/00000000-0000-0000-0000-00000000beef" -H "Authorization: Bearer $TOKEN")
  [ "$c" = 429 ] && THROTTLED=$((THROTTLED+1))
done
check "some requests throttled with 429" yes "$([ "$THROTTLED" -gt 0 ] && echo yes || echo no)"

echo
printf 'Result: %d passed, %d failed\n' "$PASS" "$FAIL"
[ "$FAIL" -eq 0 ]
