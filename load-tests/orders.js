import http from "k6/http";
import { check, sleep } from "k6";
import { Trend, Rate, Counter } from "k6/metrics";

const sagaDuration = new Trend("saga_completion_ms", true);
const sagaFailures = new Rate("saga_failures");
const ordersAccepted = new Counter("orders_accepted");
const postDuration = new Trend("order_post_ms", true);

export const options = {
  scenarios: {
    accept_orders: {
      executor: "constant-arrival-rate",
      rate: 40,
      timeUnit: "1s",
      duration: "30s",
      preAllocatedVUs: 20,
      maxVUs: 40,
      exec: "acceptOrder",
    },
    complete_sagas: {
      executor: "constant-vus",
      vus: 4,
      duration: "45s",
      startTime: "35s",
      exec: "completeSaga",
    },
  },
  thresholds: {
    http_req_failed: ["rate<0.05"],
    saga_failures: ["rate<0.05"],
  },
  summaryTrendStats: ["avg", "min", "med", "max", "p(50)", "p(90)", "p(95)", "p(99)"],
};

const BASE = __ENV.ORDER_URL || "http://localhost:8081";
const KEYCLOAK = __ENV.KEYCLOAK_URL || "http://localhost:8180";
const CLIENT_ID = __ENV.KEYCLOAK_CLIENT_ID || "order-cli";
const USERNAME = __ENV.KEYCLOAK_USERNAME || "customer";
const PASSWORD = __ENV.KEYCLOAK_PASSWORD || "Customer123!";

export function setup() {
  const tokenResponse = http.post(
    `${KEYCLOAK}/realms/orders/protocol/openid-connect/token`,
    {
      grant_type: "password",
      client_id: CLIENT_ID,
      username: USERNAME,
      password: PASSWORD,
    },
    { tags: { name: "POST /realms/orders/protocol/openid-connect/token" } },
  );
  const ok = check(tokenResponse, {
    "token issued": (r) => r.status === 200 && !!r.json("access_token"),
  });
  if (!ok) {
    throw new Error(`Keycloak token request failed: HTTP ${tokenResponse.status} ${tokenResponse.body}`);
  }
  return { token: tokenResponse.json("access_token") };
}

function authHeaders(token, extra) {
  return Object.assign(
    {
      Authorization: `Bearer ${token}`,
    },
    extra || {},
  );
}

function placeOrder(tag, token) {
  const key = `k6-${tag}-${__VU}-${__ITER}-${Date.now()}`;
  const payload = JSON.stringify({
    currency: "USD",
    items: [{ sku: "SKU-WIDGET", quantity: 1, unitPrice: 19.99 }],
  });
  return http.post(`${BASE}/api/v1/orders`, payload, {
    headers: authHeaders(token, {
      "Content-Type": "application/json",
      "Idempotency-Key": key,
    }),
    tags: { name: "POST /api/v1/orders" },
  });
}

export function acceptOrder(data) {
  const created = placeOrder("accept", data.token);
  postDuration.add(created.timings.duration);
  const accepted = check(created, {
    "order accepted": (r) => r.status === 201 || r.status === 200,
  });
  if (accepted) {
    ordersAccepted.add(1);
  }
}

export function completeSaga(data) {
  const started = Date.now();
  const created = placeOrder("saga", data.token);
  postDuration.add(created.timings.duration);
  const accepted = check(created, {
    "order accepted": (r) => r.status === 201 || r.status === 200,
  });
  if (!accepted) {
    sagaFailures.add(1);
    return;
  }

  const orderId = created.json("id");
  let status = "PENDING";
  for (let i = 0; i < 80; i++) {
    const current = http.get(`${BASE}/api/v1/orders/${orderId}`, {
      headers: authHeaders(data.token),
      tags: { name: "GET /api/v1/orders/{id}" },
    });
    status = current.json("status");
    if (status === "CONFIRMED" || status === "CANCELLED") {
      break;
    }
    sleep(0.1);
  }

  sagaDuration.add(Date.now() - started);
  sagaFailures.add(status !== "CONFIRMED");
  check(null, { "saga confirmed": () => status === "CONFIRMED" });
}
