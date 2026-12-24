# Event-Driven Order Platform

Event-driven order and payments platform built as a single, interview-depth system: four Spring Boot services, Kafka in KRaft mode, an orchestrated saga with compensation, transactional outbox, idempotent consumers, dead-letter replay, OAuth2/JWT with Keycloak, an Angular dashboard, and a local observability stack.

The happy path is reserve inventory, charge payment, confirm the order. Failures release stock, refund a late charge when needed, and cancel the order.

## Architecture

```mermaid
flowchart LR
  Browser[Angular dashboard :4200] -->|OIDC code + PKCE| Keycloak[Keycloak :8180]
  Browser -->|Bearer JWT| Order[order-service :8081]
  Browser -->|Bearer JWT| Payment[payment-service :8082]
  Browser -->|Bearer JWT| Inventory[inventory-service :8083]
  Browser -->|Bearer JWT| Notify[notification-service :8084]
  Order --> OrdersDB[(orders)]
  Payment --> PaymentsDB[(payments)]
  Inventory --> InventoryDB[(inventory)]
  Notify --> NotifyDB[(notifications)]

  Order -->|outbox| Kafka[(Kafka KRaft)]
  Inventory -->|outbox| Kafka
  Payment -->|outbox| Kafka
  Kafka --> Order
  Kafka --> Inventory
  Kafka --> Payment
  Kafka --> Notify

  Order -.-> Prometheus
  Payment -.-> Prometheus
  Inventory -.-> Prometheus
  Notify -.-> Prometheus
  Kafka -.-> KafkaExporter[kafka-exporter]
  KafkaExporter -.-> Prometheus
  Prometheus --> Grafana
  Order -.-> Tempo
  Payment -.-> Tempo
  Inventory -.-> Tempo
  Notify -.-> Tempo
```

Each service owns its schema. Locally that is four PostgreSQL databases on one instance. Kafka topics are created with three partitions. Commands and events share a JSON envelope (`eventId`, `eventType`, `aggregateId`, `correlationId`, `causationId`, `schemaVersion`, `payload`).

| Component | Port | Responsibility |
| --- | --- | --- |
| dashboard | 4200 | Angular UI, nginx |
| Keycloak | 8180 | Realm `orders`, JWT issuer |
| order-service | 8081 | REST API, saga orchestrator, timeouts |
| payment-service | 8082 | Simulated gateway, charge/refund |
| inventory-service | 8083 | SKU stock, reservations |
| notification-service | 8084 | Confirmation and cancellation notices |

Local UIs: dashboard `http://localhost:4200`, Keycloak `http://localhost:8180`, Swagger `http://localhost:8081/swagger-ui.html`, Kafka UI `http://localhost:8088`, Prometheus `http://localhost:9090`, Grafana `http://localhost:3000` (anonymous admin), Tempo `http://localhost:3200`.

## Authentication

Keycloak issues the tokens. The dashboard is a public SPA client (`order-dashboard`) and uses the authorization code flow with PKCE (`S256`). CLI scripts and k6 use a second public client (`order-cli`) with the password grant, which is enabled only for local demos.

Each Spring service is an OAuth2 resource server. It validates the JWT signature against Keycloak's JWKS, checks the issuer `http://localhost:8180/realms/orders`, and maps realm roles from `realm_access.roles` to `ROLE_customer` and `ROLE_admin`. Method security then enforces the role:

| Caller | Allowed |
| --- | --- |
| anonymous | `GET /actuator/health`, `/actuator/prometheus`, `/actuator/info`, Swagger |
| `customer` | Place an order, list and read that customer's own orders and saga, read inventory, read that customer's payments and notifications |
| `admin` | Everything a customer can do, plus every customer's orders, the payment gateway settings, and DLT inspect/replay |

A customer token cannot choose another `customerId`. Order-service binds the order to the token's `preferred_username`. Admin tokens may supply a `customerId`. Missing or invalid tokens return 401. A valid token with the wrong role returns 403. Actuator health and Prometheus stay open so the monitoring stack does not need a client credential.

Realm import: [`docker/keycloak/orders-realm.json`](docker/keycloak/orders-realm.json).

| Username | Password | Roles |
| --- | --- | --- |
| `customer` | `Customer123!` | `customer` |
| `customer2` | `Customer123!` | `customer` |
| `admin` | `Admin123!` | `customer`, `admin` |

Keycloak admin console: `http://localhost:8180` (`admin` / `admin`). These passwords are for the local Compose stack only.

## Dashboard

The Angular app in [`dashboard/`](dashboard/) is served by nginx. After sign-in, a customer can place an order, list recent orders, and open the saga until it confirms or cancels. An admin also gets Operations: recent orders across customers, cancelled orders, and dead-letter messages with replay.

![Customer orders on the dashboard](docs/screenshots/dashboard-orders.png)

![Saga detail for a confirmed order](docs/screenshots/dashboard-saga.png)

![Admin view of failures and dead-letter replay](docs/screenshots/dashboard-admin.png)

## Saga

Order-service orchestrates the saga. Participants stay dumb: they execute commands and emit outcomes. That keeps compensation, timeouts, and state transitions in one place, which is easier to reason about than a choreography of implicit reactions.

```mermaid
sequenceDiagram
  participant C as Client
  participant O as order-service
  participant I as inventory-service
  participant P as payment-service
  participant N as notification-service

  C->>O: POST /api/v1/orders
  O->>O: persist order + saga + outbox
  O-->>I: ReserveInventory
  I-->>O: InventoryReserved
  O-->>P: ChargePayment
  P-->>O: PaymentCharged
  O->>O: confirm order
  O-->>N: OrderConfirmed
```

```mermaid
sequenceDiagram
  participant C as Client
  participant O as order-service
  participant I as inventory-service
  participant P as payment-service
  participant N as notification-service

  C->>O: POST /api/v1/orders (SKU-PAYMENT-DECLINE)
  O-->>I: ReserveInventory
  I-->>O: InventoryReserved
  O-->>P: ChargePayment
  P-->>O: PaymentFailed
  O-->>I: ReleaseInventory
  I-->>O: InventoryReleased
  O->>O: cancel order
  O-->>N: OrderCancelled
```

Saga states: `AWAITING_INVENTORY` → `AWAITING_PAYMENT` → `COMPLETED`, or `COMPENSATING_INVENTORY` → `CANCELLED`. A 60s sweeper times out stale sagas, releases inventory, and refunds if a charge landed after the orchestrator had already moved on.

Out-of-stock (`SKU-OUT-OF-STOCK`) cancels before payment. Payment decline (`SKU-PAYMENT-DECLINE`) releases the reservation and restores available stock.

## Event catalog

| Topic | Type | Producer | Consumers |
| --- | --- | --- | --- |
| `order.events` | `OrderCreated` | order | (audit) |
| `order.events` | `OrderConfirmed` | order | notification |
| `order.events` | `OrderCancelled` | order | notification |
| `saga.inventory.commands` | `ReserveInventory` | order | inventory |
| `saga.inventory.commands` | `ReleaseInventory` | order | inventory |
| `inventory.events` | `InventoryReserved` | inventory | order |
| `inventory.events` | `InventoryReservationFailed` | inventory | order |
| `inventory.events` | `InventoryReleased` | inventory | order |
| `saga.payment.commands` | `ChargePayment` | order | payment |
| `saga.payment.commands` | `RefundPayment` | order | payment |
| `payment.events` | `PaymentCharged` | payment | order |
| `payment.events` | `PaymentFailed` | payment | order |
| `payment.events` | `PaymentRefunded` | payment | order |

Every topic has a `.DLT` twin. Envelope JSON Schema: [`contracts/event-envelope.schema.json`](contracts/event-envelope.schema.json).

## Design decisions

**Maven multi-module.** The reactor matches how most Java shops still build services: one parent, shared library, independently packaged apps. Gradle would also work; Maven keeps the CI and Docker builds boring.

**JSON envelopes rather than Avro + Schema Registry.** Local Compose stays to Kafka + Postgres. Contracts live as Java records plus a JSON Schema file. The tradeoff is weaker compatibility enforcement: a producer can ship a field rename without a registry rejecting it. Schema Registry is the next production step.

**Orchestration rather than choreography.** Payment and inventory never decide the next saga step. Order-service stores saga state, issues commands, and runs compensations. Choreography would reduce orchestrator coupling, but timeouts and dual-write recovery would be scattered.

**Polling outbox rather than Debezium.** Each service writes domain rows and an `outbox_events` row in one transaction. A relay locks unpublished rows with `FOR UPDATE SKIP LOCKED`, publishes a batch, and marks successes. Debezium would remove the poller, at the cost of Kafka Connect in every environment.

**Idempotency at two layers.** `POST /orders` requires `Idempotency-Key` and stores the original response. Consumers insert `processed_events.event_id` with `ON CONFLICT DO NOTHING` before applying a command. Duplicate Kafka deliveries do not double-reserve or double-charge.

**Retries and DLT.** Listeners use exponential backoff. Poison payloads (`IllegalArgumentException`, malformed JSON) skip retries and go to the DLT. Each service stores DLT rows and exposes `GET /api/v1/admin/dlt` plus `POST /api/v1/admin/dlt/{id}/replay`. Both routes require the `admin` role.

**Keycloak as the token issuer, services as resource servers.** The dashboard never sees a client secret. PKCE protects the public SPA client. Services trust Keycloak's JWKS and do not call Keycloak on each request after the keys are cached. The tradeoff is an extra container locally, and the issuer URL is the browser-facing `http://localhost:8180` while JWKS is fetched on the Compose network at `http://keycloak:8080`. A production deploy would put Keycloak (or another OIDC provider) behind TLS and a stable hostname, and would turn off the password grant.

**Customer identity from the token.** Binding `customerId` to `preferred_username` stops a customer from reading or creating another customer's orders by changing the request body. The cost is that the local demo users are the customer ids. A real directory would use a stable subject claim and a customer profile service.

**Security tests use a local HMAC decoder.** `OrderApiSecurityIT` signs tokens with a test secret so the suite does not start Keycloak. The running Compose stack and the dashboard use Keycloak RS256 tokens. Saga end-to-end tests still start the four services with `platform.security.enabled=false` so they can focus on compensation; the security IT covers 401, 403, and 200 on the order API.

**ECS Fargate rather than EKS.** Four services, one ALB, RDS, and MSK do not need a control plane. Fargate keeps the Terraform readable. EKS would pay off with a larger mesh, custom operators, or a platform team already on Kubernetes. The current Terraform does not yet deploy Keycloak or the dashboard.

**Simulated payment gateway.** Latency, timeout, and failure rate are configurable (`PAYMENT_LATENCY_MS`, `PAYMENT_FAILURE_RATE`, `PUT /api/v1/admin/gateway`). Resilience4j wraps the gateway with a circuit breaker. Gateway reads and writes require `admin`.

## Run locally

Requirements: Docker Compose, and for tests JDK 21 + Maven. Dashboard unit tests need Node 22.

```bash
docker compose up --build
```

Wait until Keycloak, the four services, and the dashboard are up, then open `http://localhost:4200` and sign in as `customer` or `admin`. The same stack can be exercised from the shell:

```bash
./scripts/demo.sh
```

The demo fetches tokens, places a confirmed widget order, an out-of-stock cancellation, a payment-decline compensation that restores stock, and a poison inventory command that lands in the DLT inbox.

Manual happy path:

```bash
TOKEN=$(curl -sS -X POST http://localhost:8180/realms/orders/protocol/openid-connect/token \
  -H 'Content-Type: application/x-www-form-urlencoded' \
  -d 'grant_type=password' \
  -d 'client_id=order-cli' \
  -d 'username=customer' \
  -d 'password=Customer123!' | python3 -c 'import json,sys; print(json.load(sys.stdin)["access_token"])')

curl -sS -X POST http://localhost:8081/api/v1/orders \
  -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' \
  -H 'Idempotency-Key: demo-1' \
  -d '{"currency":"USD","items":[{"sku":"SKU-WIDGET","quantity":1,"unitPrice":19.99}]}'
```

Seed SKUs: `SKU-WIDGET` (10000), `SKU-GADGET` (5000), `SKU-OUT-OF-STOCK` (0), `SKU-PAYMENT-DECLINE` (10000, gateway always declines).

## Demo failures

Payment decline and stock compensation:

```bash
curl -sS -H "Authorization: Bearer $TOKEN" http://localhost:8083/api/v1/inventory/SKU-PAYMENT-DECLINE
# place an order for SKU-PAYMENT-DECLINE, poll until CANCELLED
curl -sS -H "Authorization: Bearer $TOKEN" http://localhost:8083/api/v1/inventory/SKU-PAYMENT-DECLINE
```

Raise the simulated decline rate for ordinary SKUs. This call needs an admin token:

```bash
ADMIN=$(curl -sS -X POST http://localhost:8180/realms/orders/protocol/openid-connect/token \
  -H 'Content-Type: application/x-www-form-urlencoded' \
  -d 'grant_type=password' \
  -d 'client_id=order-cli' \
  -d 'username=admin' \
  -d 'password=Admin123!' | python3 -c 'import json,sys; print(json.load(sys.stdin)["access_token"])')

curl -sS -X PUT http://localhost:8082/api/v1/admin/gateway \
  -H "Authorization: Bearer $ADMIN" \
  -H 'Content-Type: application/json' \
  -d '{"failureRate":1.0,"latencyMs":40}'
```

Inspect and replay dead letters with the admin token:

```bash
curl -sS -H "Authorization: Bearer $ADMIN" http://localhost:8083/api/v1/admin/dlt
curl -sS -X POST -H "Authorization: Bearer $ADMIN" http://localhost:8083/api/v1/admin/dlt/<id>/replay
```

Problem responses use RFC 7807 (`application/problem+json`) and echo `X-Correlation-Id`.

## Observability

Micrometer exports Prometheus metrics. Grafana is provisioned with throughput, HTTP p50/p95/p99, consumer lag, saga outcomes, DLT volume, saga duration, and unpublished outbox rows.

![Grafana dashboard after the k6 run](docs/screenshots/grafana-dashboard.png)

Logs are JSON with `correlationId`, `traceId`, `spanId`, and `orderId`. Traces export over OTLP to Tempo. Kafka UI shows the KRaft cluster and topics:

![Kafka UI](docs/screenshots/kafka-ui.png)

Order API:

![Order service Swagger UI](docs/screenshots/swagger-orders.png)

## Tests

```bash
mvn verify
cd dashboard && npm ci && npm test -- --watch=false && npm run build
```

Current suite: 21 Java tests and 6 Angular tests, all passing.

| Suite | Count | Coverage |
| --- | --- | --- |
| Unit | 10 | envelope codec, Keycloak role mapping, request validation, gateway decline/approve, notification templates, SKU constants |
| OrderApiSecurityIT | 5 | 401 without a token, 403 when a customer calls DLT, 200 when an admin calls DLT, customer create and list, open actuator health and Prometheus |
| InventoryMessagingIT | 2 | duplicate reserve is applied once; poison message lands in the DLT store |
| OrderSagaIT | 4 | happy path + notification, inventory failure without charge, payment failure restores stock, Idempotency-Key replay |
| Dashboard | 6 | app shell, anonymous sign-in prompt, realm roles from the access token, terminal order statuses |

CI (`.github/workflows/ci.yml`) runs Spotless, `mvn verify`, `terraform fmt/validate`, and the dashboard unit tests plus production build.

## Load test

Measured against the Compose stack on this machine with JWT validation on the order API. k6 fetches a customer token from Keycloak before the scenarios start.

**Machine:** 4 vCPU Intel Xeon (KVM), 15 GiB RAM, Linux. Stack: Docker Compose with Kafka 3.9.1 KRaft, Postgres 16, Keycloak 26.2.5, four JVM services. Payment gateway latency 40 ms, failure rate 0.

**Script:** [`load-tests/orders.js`](load-tests/orders.js)

- Setup: password grant for `customer` against client `order-cli`
- Accept phase: 40 `POST /api/v1/orders` per second for 30s (1201 accepted)
- Saga phase: 4 VUs placing orders and polling until `CONFIRMED` or `CANCELLED` for 45s (774 sagas)

| Metric | Result |
| --- | --- |
| POST accept rate | 40 orders/s |
| POST latency p50 / p95 / p99 | 7.88 ms / 77.53 ms / 117.03 ms |
| HTTP error rate | 0.00% (0 / 4435 requests) |
| Saga completion p50 / p95 / p99 | 214 ms / 321 ms / 331 ms |
| Saga failures | 0 / 774 |
| Saga min / avg / max | 209 ms / 233 ms / 345 ms |

POST latency is higher than the earlier unauthenticated run (p50 2.79 ms) because every request now validates a JWT. An earlier 8-VU flood (~450 accepts/s) filled the outbox faster than a sequential relay could drain it; sagas then hit the 60s timeout. The relay now flushes a batch of up to 200 rows every 50 ms. Reproduce with:

```bash
k6 run --summary-export=load-tests/results/summary.json load-tests/orders.js
```

Drop `setup_data` from the exported summary before committing it. The export includes the access token that `setup()` returns.

These figures describe this laptop-class VM and the simulated 40 ms gateway. They are not a production capacity claim.

## AWS

Terraform in [`infra/terraform`](infra/terraform) defines VPC (public/private subnets, NAT), ALB, ECS Fargate services, ECR repos, RDS PostgreSQL 16, Amazon MSK (KRaft), Secrets Manager, CloudWatch log groups, and IAM roles.

It has been `terraform fmt` and `terraform validate` checked. It has **not** been applied. It does not yet provision Keycloak or the dashboard.

```bash
cd infra/terraform
cp terraform.tfvars.example terraform.tfvars   # set a real db_password
terraform init
terraform plan
```

After apply:

1. Build and push each service image to the ECR URLs in `ecr_repositories`.
2. Create the extra RDS databases (`payments`, `inventory`, `notifications`). RDS is created with `orders` only.
3. Point `SPRING_KAFKA_BOOTSTRAP_SERVERS` at `msk_bootstrap_brokers`. The cluster allows plaintext and TLS; lock this down before any real traffic.
4. Hit `alb_dns_name` for the order API. Only order-service is on the ALB; the other services stay private and talk over Kafka.

MSK, NAT, and RDS are the cost drivers. Tear the stack down when the demo is finished.

## What I would do next

- Avro contracts and Schema Registry with compatibility checks in CI
- Debezium CDC instead of the polling relay
- Separate RDS instances (or at least separate credentials) per service
- MSK IAM auth, TLS-only listeners, and private admin endpoints
- Commit inventory on confirm so reserved stock becomes sold stock
- Run Keycloak in production mode with TLS, and put the dashboard and issuer on the public hostname
- Extend the Terraform stack with Keycloak and the dashboard
- Per-service horizontal scaling with consumer concurrency matched to partition count
- Chaos tests that kill a consumer mid-saga and assert timeout compensation

## Repository layout

```
platform-common/          events, outbox, inbox, Kafka errors, DLT admin, JWT resource server
order-service/            REST API and saga orchestrator
payment-service/          simulated gateway
inventory-service/        stock and reservations
notification-service/     confirmation / cancellation notices
dashboard/                Angular UI, Keycloak login, nginx image
e2e-tests/                Testcontainers Kafka + Postgres, four service processes
infra/terraform/          ECS, RDS, MSK, VPC, ALB
docker/                   Keycloak realm, Prometheus, Grafana, Tempo, Postgres init
load-tests/orders.js      k6 script, fetches a Keycloak token first
scripts/demo.sh           happy path, compensations, DLT
```
