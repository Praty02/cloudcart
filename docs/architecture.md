# CloudCart Architecture

## Request flow: placing an order

```mermaid
sequenceDiagram
    autonumber
    participant C as Client
    participant G as API Gateway
    participant O as order-service
    participant P as product-service
    participant DB as orders_db

    C->>G: POST /api/orders (Bearer JWT)
    G->>G: verify signature, expiry, issuer<br/>strip X-User-* headers, add verified ones
    G->>O: POST /api/orders + X-User-Id, X-User-Role
    O->>P: POST /internal/stock/reserve (circuit breaker, 5s timeout)
    alt enough stock
        P->>P: one transaction: lock-free check + decrement (@Version)
        P-->>O: 200 reserved items with current prices
        O->>DB: INSERT order + items
        alt insert fails
            O->>P: POST /internal/stock/release (compensation)
            O-->>G: 500
        else
            O-->>G: 201 order
        end
    else out of stock
        P-->>O: 409 problem+json
        O-->>G: 409 (passed through)
    else product-service down / breaker open
        O-->>G: 503 "Inventory service temporarily unavailable"
    end
    G-->>C: response
```

## Design decisions

### Authentication at the edge
JWTs are issued by user-service (HS256, 2h TTL, `iss=cloudcart`) and validated **only at the gateway**.
Services trust the `X-User-Id` / `X-User-Role` headers because:

1. the gateway always deletes client-supplied versions of those headers before adding verified ones;
2. services aren't exposed outside the cluster (only the gateway has an Ingress/port mapping);
3. in Kubernetes, NetworkPolicies allow traffic to services only from the gateway (and order-service → product-service).

Trade-off: this is simpler and faster than validating the token in every service. For a zero-trust setup,
services could also validate the JWT, or use mTLS through a service mesh (Istio/Linkerd).

### Data ownership
Each service owns its database (`users_db`, `products_db`, `orders_db`). order-service never reads product
tables; it copies the **name and price at purchase time** into `order_items`, so later price changes don't
rewrite order history.

### Consistency without distributed transactions
Order placement is an **orchestrated saga**: reserve (remote) → save (local) → compensate on failure.
Remaining gap (documented, not hidden): if order-service crashes *between* reserving and saving, stock stays
reserved. The production fix is a **transactional outbox** + reservation expiry; it's on the roadmap.

### Concurrency
`Product` has a `@Version` column. Two concurrent reservations of the last item can't both succeed: the
second commit fails with an optimistic-lock exception, which is mapped to `409 Conflict` ("please retry").
Items are merged per product and processed in id order, so multi-item orders lock rows in a consistent order.

### Resilience
| Mechanism | Where | Setting |
|---|---|---|
| Connect/read timeouts | order → product | 2 s / 5 s |
| Circuit breaker | order → product | opens at 50% failures over 10 calls, half-opens after 15 s |
| Ignored exceptions | breaker | `ApiException` (4xx business errors) |
| Gateway timeouts | gateway → services | 2 s connect, 10 s response |
| Probes | Kubernetes | readiness gates traffic, liveness restarts hung pods |

### Error format
Every service returns RFC 7807 `ProblemDetail` JSON:

```json
{ "type": "about:blank", "title": "Conflict", "status": 409,
  "detail": "Only 3 left in stock for 'Test Laptop'", "instance": "/internal/stock/reserve" }
```

Validation errors add an `errors` map: `{"errors": {"email": "must be a well-formed email address"}}`.

## Observability

- `/actuator/health/{liveness,readiness}` for probes, `/actuator/prometheus` for metrics
- Every metric is tagged `application=<service>`
- Business metrics: `cloudcart_orders_placed_total`, `cloudcart_orders_cancelled_total`
- Circuit-breaker state: `/actuator/circuitbreakers` and `/actuator/health` on order-service
- Grafana dashboard (auto-provisioned): RPS, p95 latency, 5xx rate, orders/minute, JVM heap, gateway route traffic
