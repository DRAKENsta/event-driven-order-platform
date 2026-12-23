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

function placeOrder(tag) {
  const key = `k6-${tag}-${__VU}-${__ITER}-${Date.now()}`;
  const payload = JSON.stringify({
    customerId: `cust-${__VU}`,
    currency: "USD",
    items: [{ sku: "SKU-WIDGET", quantity: 1, unitPrice: 19.99 }],
  });
  return http.post(`${BASE}/api/v1/orders`, payload, {
    headers: {
      "Content-Type": "application/json",
      "Idempotency-Key": key,
    },
    tags: { name: "POST /api/v1/orders" },
  });
}

export function acceptOrder() {
  const created = placeOrder("accept");
  postDuration.add(created.timings.duration);
  const accepted = check(created, {
    "order accepted": (r) => r.status === 201 || r.status === 200,
  });
  if (accepted) {
    ordersAccepted.add(1);
  }
}

export function completeSaga() {
  const started = Date.now();
  const created = placeOrder("saga");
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
