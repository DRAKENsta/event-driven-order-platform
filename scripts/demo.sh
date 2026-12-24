#!/usr/bin/env bash
set -euo pipefail

ORDER_URL="${ORDER_URL:-http://localhost:8081}"
INVENTORY_URL="${INVENTORY_URL:-http://localhost:8083}"
PAYMENT_URL="${PAYMENT_URL:-http://localhost:8082}"
NOTIFY_URL="${NOTIFY_URL:-http://localhost:8084}"
KEYCLOAK_URL="${KEYCLOAK_URL:-http://localhost:8180}"
KAFKA_CONTAINER="${KAFKA_CONTAINER:-}"
CUSTOMER_TOKEN=""
ADMIN_TOKEN=""

fetch_token() {
  local username="$1"
  local password="$2"
  curl -fsS -X POST "$KEYCLOAK_URL/realms/orders/protocol/openid-connect/token" \
    -H "Content-Type: application/x-www-form-urlencoded" \
    --data-urlencode "grant_type=password" \
    --data-urlencode "client_id=order-cli" \
    --data-urlencode "username=$username" \
    --data-urlencode "password=$password" \
    | python3 -c 'import json,sys; print(json.load(sys.stdin)["access_token"])'
}

auth_curl() {
  local token="$1"
  shift
  curl -fsS -H "Authorization: Bearer $token" "$@"
}

wait_for() {
  local url="$1"
  for _ in $(seq 1 60); do
    if curl -fsS "$url" >/dev/null 2>&1; then
      return 0
    fi
    sleep 2
  done
  echo "Timed out waiting for $url" >&2
  exit 1
}

poll_status() {
  local order_id="$1"
  local expected="$2"
  for _ in $(seq 1 40); do
    local body
    body="$(auth_curl "$CUSTOMER_TOKEN" "$ORDER_URL/api/v1/orders/$order_id")"
    local status
    status="$(python3 -c 'import json,sys; print(json.load(sys.stdin)["status"])' <<<"$body")"
    if [[ "$status" == "$expected" ]]; then
      echo "$body"
      return 0
    fi
    sleep 0.5
  done
  echo "Order $order_id did not reach $expected" >&2
  auth_curl "$CUSTOMER_TOKEN" "$ORDER_URL/api/v1/orders/$order_id" >&2 || true
  exit 1
}

poll_notification() {
  local order_id="$1"
  local template="$2"
  for _ in $(seq 1 40); do
    local body
    body="$(auth_curl "$CUSTOMER_TOKEN" "$NOTIFY_URL/api/v1/notifications?orderId=$order_id")"
    if python3 -c 'import json,sys; notes=json.load(sys.stdin); needle=sys.argv[1]; raise SystemExit(0 if any(n.get("template")==needle for n in notes) else 1)' "$template" <<<"$body"; then
      echo "$body"
      return 0
    fi
    sleep 0.25
  done
  echo "Notification $template for order $order_id did not arrive" >&2
  auth_curl "$CUSTOMER_TOKEN" "$NOTIFY_URL/api/v1/notifications?orderId=$order_id" >&2 || true
  exit 1
}

place_order() {
  local sku="$1"
  local key="$2"
  auth_curl "$CUSTOMER_TOKEN" -X POST "$ORDER_URL/api/v1/orders" \
    -H "Content-Type: application/json" \
    -H "Idempotency-Key: $key" \
    -d "{\"currency\":\"USD\",\"items\":[{\"sku\":\"$sku\",\"quantity\":1,\"unitPrice\":19.99}]}"
}

echo "Waiting for services..."
wait_for "$ORDER_URL/actuator/health"
wait_for "$PAYMENT_URL/actuator/health"
wait_for "$INVENTORY_URL/actuator/health"
wait_for "$NOTIFY_URL/actuator/health"
wait_for "$KEYCLOAK_URL/realms/orders"

echo "Fetching demo tokens..."
CUSTOMER_TOKEN="$(fetch_token customer 'Customer123!')"
ADMIN_TOKEN="$(fetch_token admin 'Admin123!')"

echo
echo "=== Happy path: reserve -> charge -> confirm ==="
HAPPY="$(place_order "SKU-WIDGET" "demo-happy-$(date +%s)")"
HAPPY_ID="$(python3 -c 'import json,sys; print(json.load(sys.stdin)["id"])' <<<"$HAPPY")"
echo "Created order $HAPPY_ID"
poll_status "$HAPPY_ID" "CONFIRMED"
echo
echo "Saga:"
auth_curl "$CUSTOMER_TOKEN" "$ORDER_URL/api/v1/orders/$HAPPY_ID/saga"
echo
echo "Notification:"
poll_notification "$HAPPY_ID" "ORDER_CONFIRMED"
echo

echo
echo "=== Compensation path: out of stock cancels without charging ==="
OOS="$(place_order "SKU-OUT-OF-STOCK" "demo-oos-$(date +%s)")"
OOS_ID="$(python3 -c 'import json,sys; print(json.load(sys.stdin)["id"])' <<<"$OOS")"
echo "Created order $OOS_ID"
poll_status "$OOS_ID" "CANCELLED"
echo
echo "Payment lookup (expect 404):"
curl -sS -o /tmp/oos-payment.json -w "HTTP %{http_code}\n" -H "Authorization: Bearer $CUSTOMER_TOKEN" "$PAYMENT_URL/api/v1/payments/by-order/$OOS_ID"
cat /tmp/oos-payment.json
echo

echo
echo "=== Compensation path: payment decline releases stock ==="
BEFORE="$(auth_curl "$CUSTOMER_TOKEN" "$INVENTORY_URL/api/v1/inventory/SKU-PAYMENT-DECLINE")"
echo "Stock before: $BEFORE"
FAIL="$(place_order "SKU-PAYMENT-DECLINE" "demo-fail-$(date +%s)")"
FAIL_ID="$(python3 -c 'import json,sys; print(json.load(sys.stdin)["id"])' <<<"$FAIL")"
echo "Created order $FAIL_ID"
poll_status "$FAIL_ID" "CANCELLED"
echo
AFTER="$(auth_curl "$CUSTOMER_TOKEN" "$INVENTORY_URL/api/v1/inventory/SKU-PAYMENT-DECLINE")"
echo "Stock after compensation: $AFTER"
echo
echo "Payment record:"
auth_curl "$CUSTOMER_TOKEN" "$PAYMENT_URL/api/v1/payments/by-order/$FAIL_ID"
echo

echo
echo "=== Dead-letter inspect ==="
if [[ -z "$KAFKA_CONTAINER" ]]; then
  KAFKA_CONTAINER="$(docker ps --format '{{.Names}}' | grep -E 'kafka-1$' | head -n1 || true)"
fi
if [[ -n "$KAFKA_CONTAINER" ]]; then
  docker exec -i "$KAFKA_CONTAINER" /opt/kafka/bin/kafka-console-producer.sh \
    --bootstrap-server localhost:9092 \
    --topic saga.inventory.commands >/dev/null <<'EOF'
{not-valid-json
EOF
  echo "Published poison message to saga.inventory.commands"
  for _ in $(seq 1 20); do
    DLT="$(auth_curl "$ADMIN_TOKEN" "$INVENTORY_URL/api/v1/admin/dlt")"
    if python3 -c 'import json,sys; msgs=json.load(sys.stdin); raise SystemExit(0 if any("not-valid-json" in (m.get("payload") or "") for m in msgs) else 1)' <<<"$DLT"; then
      echo "$DLT"
      break
    fi
    sleep 1
  done
else
  echo "Kafka container not found; skip DLT demo (set KAFKA_CONTAINER)."
fi

echo
echo "Demo complete."
