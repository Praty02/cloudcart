#!/usr/bin/env bash
# End-to-end test against a running stack (docker compose up). Used by CI and handy for demos.
#   ./scripts/smoke-test.sh [http://localhost:8080]
set -euo pipefail

BASE="${1:-http://localhost:8080}"
EMAIL="smoke-$(date +%s)@example.com"
pass() { printf '\033[32m✔\033[0m %s\n' "$1"; }
fail() { printf '\033[31m✘ %s\033[0m\n' "$1"; exit 1; }

echo "Waiting for gateway at $BASE ..."
for _ in $(seq 1 60); do
  curl -fs "$BASE/actuator/health" >/dev/null && break
  sleep 2
done
curl -fs "$BASE/actuator/health" | grep -q UP || fail "gateway not healthy"
pass "gateway healthy"

PRODUCTS=$(curl -fs "$BASE/api/products?size=50")
PRODUCT_ID=$(echo "$PRODUCTS" | jq '[.content[] | select(.stock >= 5)][0].id')
STOCK_BEFORE=$(echo "$PRODUCTS" | jq "[.content[] | select(.id == $PRODUCT_ID)][0].stock")
[ "$PRODUCT_ID" != "null" ] || fail "no products in catalogue"
pass "catalogue is public (product $PRODUCT_ID, stock $STOCK_BEFORE)"

CODE=$(curl -s -o /dev/null -w '%{http_code}' "$BASE/api/orders")
[ "$CODE" = "401" ] || fail "orders without token should be 401, got $CODE"
pass "protected routes reject anonymous requests"

TOKEN=$(curl -fs -X POST "$BASE/api/auth/register" -H 'Content-Type: application/json' \
  -d "{\"name\":\"Smoke Test\",\"email\":\"$EMAIL\",\"password\":\"Smoke@12345\"}" | jq -r .accessToken)
[ -n "$TOKEN" ] && [ "$TOKEN" != "null" ] || fail "registration failed"
TOKEN=$(curl -fs -X POST "$BASE/api/auth/login" -H 'Content-Type: application/json' \
  -d "{\"email\":\"$EMAIL\",\"password\":\"Smoke@12345\"}" | jq -r .accessToken)
AUTH="Authorization: Bearer $TOKEN"
pass "register + login"

ME=$(curl -fs "$BASE/api/users/me" -H "$AUTH" | jq -r .email)
[ "$ME" = "$EMAIL" ] || fail "/api/users/me returned $ME"
pass "gateway forwards identity to user-service"

CODE=$(curl -s -o /dev/null -w '%{http_code}' -X POST "$BASE/api/products" -H "$AUTH" -H 'X-User-Role: ADMIN' \
  -H 'Content-Type: application/json' -d '{"name":"Hack","category":"x","price":1,"stock":1}')
[ "$CODE" = "403" ] || fail "spoofed X-User-Role header should be ignored (got $CODE)"
pass "spoofed role header is stripped by the gateway"

ORDER=$(curl -fs -X POST "$BASE/api/orders" -H "$AUTH" -H 'Content-Type: application/json' \
  -d "{\"items\":[{\"productId\":$PRODUCT_ID,\"quantity\":2}],\"shippingAddress\":\"Mohali\"}")
ORDER_ID=$(echo "$ORDER" | jq .id)
[ "$(echo "$ORDER" | jq -r .status)" = "CONFIRMED" ] || fail "order not confirmed: $ORDER"
STOCK_NOW=$(curl -fs "$BASE/api/products/$PRODUCT_ID" | jq .stock)
[ "$STOCK_NOW" -eq $((STOCK_BEFORE - 2)) ] || fail "stock should be $((STOCK_BEFORE - 2)), is $STOCK_NOW"
pass "order $ORDER_ID placed, stock reserved ($STOCK_BEFORE → $STOCK_NOW)"

curl -fs -X POST "$BASE/api/orders/$ORDER_ID/cancel" -H "$AUTH" | jq -e '.status == "CANCELLED"' >/dev/null \
  || fail "cancel failed"
STOCK_NOW=$(curl -fs "$BASE/api/products/$PRODUCT_ID" | jq .stock)
[ "$STOCK_NOW" -eq "$STOCK_BEFORE" ] || fail "stock not restored after cancel ($STOCK_NOW)"
pass "order cancelled, stock released"

CODE=$(curl -s -o /dev/null -w '%{http_code}' -X POST "$BASE/api/orders" -H "$AUTH" -H 'Content-Type: application/json' \
  -d "{\"items\":[{\"productId\":$PRODUCT_ID,\"quantity\":$((STOCK_BEFORE + 1))}]}")
[ "$CODE" = "409" ] || [ "$CODE" = "400" ] || fail "overselling should be rejected (got $CODE)"
pass "overselling rejected ($CODE)"

ADMIN=$(curl -fs -X POST "$BASE/api/auth/login" -H 'Content-Type: application/json' \
  -d '{"email":"admin@cloudcart.dev","password":"Admin@12345"}' | jq -r .accessToken)
curl -fs -X POST "$BASE/api/products" -H "Authorization: Bearer $ADMIN" -H 'Content-Type: application/json' \
  -d '{"name":"Smoke Product","category":"Test","price":99.5,"stock":3}' | jq -e '.id' >/dev/null || fail "admin create"
pass "admin can manage the catalogue"

echo -e "\n\033[32mAll smoke tests passed.\033[0m"
