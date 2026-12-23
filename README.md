# Event-Driven Order Platform

Event-driven order and payments platform built as a single, interview-depth backend system: four Spring Boot services, Kafka in KRaft mode, an orchestrated saga with compensation, transactional outbox, idempotent consumers, dead-letter replay, and a local observability stack.

The happy path is reserve inventory, charge payment, confirm the order. Failures release stock, refund a late charge when needed, and cancel the order.

## Architecture

```mermaid
flowchart LR
  Client -->|REST + Idempotency-Key| Order[order-service :8081]
  Order --> OrdersDB[(orders)]
  Payment[payment-service :8082] --> PaymentsDB[(payments)]
  Inventory[inventory-service :8083] --> InventoryDB[(inventory)]
  Notify[notification-service :8084] --> NotifyDB[(notifications)]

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

| Service | Port | Responsibility |
| --- | --- | --- |
| order-service | 8081 | REST API, saga orchestrator, timeouts |
| payment-service | 8082 | Simulated gateway, charge/refund |
| inventory-service | 8083 | SKU stock, reservations |
| notification-service | 8084 | Confirmation and cancellation notices |

Local UIs: Swagger `http://localhost:8081/swagger-ui.html`, Kafka UI `http://localhost:8088`, Prometheus `http://localhost:9090`, Grafana `http://localhost:3000` (anonymous admin), Tempo `http://localhost:3200`.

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

**Retries and DLT.** Listeners use exponential backoff. Poison payloads (`IllegalArgumentException`, malformed JSON) skip retries and go to the DLT. Each service stores DLT rows and exposes `GET /api/v1/admin/dlt` plus `POST /api/v1/admin/dlt/{id}/replay`.

**ECS Fargate rather than EKS.** Four services, one ALB, RDS, and MSK do not need a control plane. Fargate keeps the Terraform readable. EKS would pay off with a larger mesh, custom operators, or a platform team already on Kubernetes.

**Simulated payment gateway.** Latency, timeout, and failure rate are configurable (`PAYMENT_LATENCY_MS`, `PAYMENT_FAILURE_RATE`, `PUT /api/v1/admin/gateway`). Resilience4j wraps the gateway with a circuit breaker.

## Run locally

Requirements: Docker Compose, and for tests JDK 21 + Maven.

```bash
docker compose up --build
```

Wait until the four services are healthy, then:

```bash
./scripts/demo.sh
```

The demo places a confirmed widget order, an out-of-stock cancellation, a payment-decline compensation that restores stock, and a poison inventory command that lands in the DLT inbox.

Manual happy path:

```bash
curl -sS -X POST http://localhost:8081/api/v1/orders \
  -H 'Content-Type: application/json' \
  -H 'Idempotency-Key: demo-1' \
  -d '{"customerId":"cust-1","currency":"USD","items":[{"sku":"SKU-WIDGET","quantity":1,"unitPrice":19.99}]}'
```

Seed SKUs: `SKU-WIDGET` (10000), `SKU-GADGET` (5000), `SKU-OUT-OF-STOCK` (0), `SKU-PAYMENT-DECLINE` (10000, gateway always declines).

## Demo failures

Payment decline and stock compensation:

```bash
curl -sS http://localhost:8083/api/v1/inventory/SKU-PAYMENT-DECLINE
# place an order for SKU-PAYMENT-DECLINE, poll until CANCELLED
curl -sS http://localhost:8083/api/v1/inventory/SKU-PAYMENT-DECLINE
```

Raise the simulated decline rate for ordinary SKUs:

```bash
curl -sS -X PUT http://localhost:8082/api/v1/admin/gateway \
  -H 'Content-Type: application/json' \
  -d '{"failureRate":1.0,"latencyMs":40}'
```

Inspect and replay dead letters:

```bash
curl -sS http://localhost:8083/api/v1/admin/dlt
curl -sS -X POST http://localhost:8083/api/v1/admin/dlt/<id>/replay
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
```

Current suite: 14 tests, all passing.

| Suite | Count | Coverage |
| --- | --- | --- |
| Unit | 8 | envelope codec, request validation, gateway decline/approve, notification templates, SKU constants |
| InventoryMessagingIT | 2 | duplicate reserve is applied once; poison message lands in the DLT store |
| OrderSagaIT | 4 | happy path + notification, inventory failure without charge, payment failure restores stock, Idempotency-Key replay |

CI (`.github/workflows/ci.yml`) runs Spotless, `mvn verify`, and `terraform fmt/validate`.

## Load test

Measured against the Compose stack on this machine after the outbox relay published Kafka batches instead of one synchronous send at a time.

**Machine:** 4 vCPU Intel Xeon (KVM), 15 GiB RAM, Linux. Stack: Docker Compose with Kafka 3.9.1 KRaft, Postgres 16, four JVM services. Payment gateway latency 40 ms, failure rate 0.

**Script:** [`load-tests/orders.js`](load-tests/orders.js)

- Accept phase: 40 `POST /api/v1/orders` per second for 30s (1200 orders)
- Saga phase: 4 VUs placing orders and polling until `CONFIRMED` or `CANCELLED` for 45s (809 sagas)

| Metric | Result |
| --- | --- |
| POST accept rate | 40 orders/s |
| POST latency p50 / p95 / p99 | 2.79 ms / 6.44 ms / 10.73 ms |
| HTTP error rate | 0.00% (0 / 4552 requests) |
| Saga completion p50 / p95 / p99 | 208 ms / 312 ms / 316 ms |
| Saga failures | 0 / 809 |
| Saga min / avg / max | 205 ms / 223 ms / 413 ms |

An earlier 8-VU flood (~450 accepts/s) filled the outbox faster than a sequential relay could drain it; sagas then hit the 60s timeout. The relay now flushes a batch of up to 200 rows every 50 ms. The numbers above are from the post-fix run. Reproduce with:

```bash
k6 run load-tests/orders.js
```

These figures describe this laptop-class VM and the simulated 40 ms gateway. They are not a production capacity claim.

## AWS

Terraform in [`infra/terraform`](infra/terraform) defines VPC (public/private subnets, NAT), ALB, ECS Fargate services, ECR repos, RDS PostgreSQL 16, Amazon MSK (KRaft), Secrets Manager, CloudWatch log groups, and IAM roles.

It has been `terraform fmt` and `terraform validate` checked. It has **not** been applied.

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
- Authentication on the order API and DLT admin routes
- Per-service horizontal scaling with consumer concurrency matched to partition count
- Chaos tests that kill a consumer mid-saga and assert timeout compensation

## Repository layout

```
platform-common/          events, outbox, inbox, Kafka errors, DLT admin
order-service/            REST API and saga orchestrator
payment-service/          simulated gateway
inventory-service/        stock and reservations
notification-service/     confirmation / cancellation notices
e2e-tests/                Testcontainers Kafka + Postgres, four service processes
infra/terraform/          ECS, RDS, MSK, VPC, ALB
docker/                   Prometheus, Grafana, Tempo, Postgres init
load-tests/orders.js      k6 script
scripts/demo.sh           happy path, compensations, DLT
```
