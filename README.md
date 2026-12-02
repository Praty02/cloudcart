# ☁️ CloudCart: Cloud-Native E-Commerce Microservices

![CI/CD](https://github.com/Praty02/cloudcart/actions/workflows/ci.yml/badge.svg)
![Java](https://img.shields.io/badge/Java-21-orange)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.3-brightgreen)
![Kubernetes](https://img.shields.io/badge/Kubernetes-ready-blue)

CloudCart is a production-style e-commerce backend split into **four Spring Boot microservices** behind an
**API gateway**. It ships with a web storefront, **JWT authentication**, a **circuit breaker**,
**database-per-service**, **Docker Compose**, **Kubernetes** manifests with autoscaling, **Prometheus +
Grafana** monitoring and a **GitHub Actions CI/CD pipeline** that runs unit, integration and end-to-end
tests and then publishes images to GHCR.

## Architecture

```mermaid
flowchart LR
    B[Browser / mobile / curl] -->|HTTPS| I[Ingress]
    I --> G[API Gateway<br/>Spring Cloud Gateway<br/>JWT auth · routing · CORS · storefront]
    G -->|/api/auth, /api/users| U[user-service<br/>register · login · JWT]
    G -->|/api/products| P[product-service<br/>catalogue · inventory]
    G -->|/api/orders| O[order-service<br/>orders · saga]
    O -->|reserve / release stock<br/>circuit breaker| P
    U --> UDB[(users_db)]
    P --> PDB[(products_db)]
    O --> ODB[(orders_db)]
    PR[Prometheus] -.scrapes /actuator/prometheus.-> G & U & P & O
    GR[Grafana] -.-> PR
```

| Service | Port | Responsibility | Key tech |
|---|---|---|---|
| `api-gateway` | 8080 | Single entry point, JWT validation, identity propagation, CORS, static storefront | Spring Cloud Gateway (WebFlux), jjwt |
| `user-service` | 8081 | Registration, login, BCrypt passwords, issues JWTs, admin seeding | Spring Web, Data JPA, Validation |
| `product-service` | 8082 | Catalogue CRUD, search, pagination, **atomic stock reservation** with optimistic locking | Spring Data JPA, `@Version` |
| `order-service` | 8083 | Order placement and cancellation as a **saga** with compensation, **circuit breaker** to product-service | RestClient, Resilience4j, Micrometer |

Full design notes: [docs/architecture.md](docs/architecture.md)

## Highlights (interview talking points)

- **Gateway-level security**: the gateway validates the JWT once, strips any client-sent `X-User-*`
  headers (so nobody can spoof `X-User-Role: ADMIN`) and forwards verified identity to services.
- **Saga with compensation**: placing an order reserves stock in product-service and then saves the
  order. If saving fails, a compensating call releases the stock, giving consistency without distributed
  transactions.
- **All-or-nothing stock reservation** in one DB transaction, with **optimistic locking** (`@Version`)
  against lost updates under concurrency, and rows processed in id order to avoid deadlocks.
- **Resilience**: a Resilience4j circuit breaker fails fast (HTTP 503) when inventory is down. Business errors
  like "out of stock" are excluded so they don't trip the breaker. Timeouts on every remote call.
- **Database per service** (PostgreSQL) with no shared tables between services.
- **Observability**: Actuator health probes, Prometheus metrics, custom business metrics
  (`cloudcart_orders_placed_total`) and a provisioned Grafana dashboard.
- **API design**: RFC 7807 `application/problem+json` errors, validation messages per field,
  pagination, sorting with whitelisted fields, 404 instead of 403 for other users' orders (prevents id probing).
- **Kubernetes**: rolling updates with zero downtime, readiness/liveness probes, resource limits,
  HPA autoscaling, Ingress with rate limiting, NetworkPolicies, non-root containers.
- **CI/CD**: build → unit/integration tests → full-stack E2E test in Docker Compose → push images to GHCR.

## Quick start

### 1. Docker Compose (recommended)

Requires Docker Desktop.

```bash
docker compose up -d --build --wait          # first build takes a few minutes
```

- Storefront: **http://localhost:8080**
- Demo admin: `admin@cloudcart.dev` / `Admin@12345`

With monitoring:

```bash
docker compose --profile monitoring up -d --build --wait
```

- Prometheus: http://localhost:9090
- Grafana: http://localhost:3000 (admin / admin) → dashboard **CloudCart Overview**

Run the end-to-end test suite against the running stack (needs `curl` and `jq`):

```bash
./scripts/smoke-test.sh
```

### 2. Run locally without Docker

Requires JDK 21 and Maven 3.9+. Each service uses an in-memory H2 database by default.

```bash
mvn -DskipTests package
java -jar user-service/target/user-service-1.0.0.jar &
java -jar product-service/target/product-service-1.0.0.jar &
java -jar order-service/target/order-service-1.0.0.jar &
java -jar api-gateway/target/api-gateway-1.0.0.jar
```

### 3. Kubernetes (minikube)

```bash
minikube start --cpus 4 --memory 6g
minikube addons enable ingress metrics-server
eval $(minikube docker-env)                     # build images inside minikube
for s in api-gateway user-service product-service order-service; do
  docker build --build-arg SERVICE=$s -t cloudcart/$s:latest .
done
kubectl apply -k k8s/
kubectl -n cloudcart get pods -w
kubectl -n cloudcart port-forward svc/api-gateway 8080:8080
```

Or deploy images published by CI: `cd k8s && kustomize edit set image cloudcart/api-gateway=ghcr.io/<you>/cloudcart-api-gateway:latest` (repeat per service).

## API

All requests go through the gateway on port 8080. Example `.http` requests are in [api.http](api.http).

| Method | Path | Auth | Description |
|---|---|---|---|
| POST | `/api/auth/register` | public | Create an account, returns JWT |
| POST | `/api/auth/login` | public | Log in, returns JWT |
| GET | `/api/users/me` | user | Current user profile |
| GET | `/api/users` | admin | List users |
| GET | `/api/products?q=&category=&page=&size=&sort=price&dir=desc` | public | Search and paginate |
| GET | `/api/products/{id}` | public | Product details |
| GET | `/api/products/categories` | public | Distinct categories |
| POST/PUT/DELETE | `/api/products[/{id}]` | admin | Manage catalogue |
| POST | `/api/orders` | user | Place an order `{items:[{productId, quantity}], shippingAddress}` |
| GET | `/api/orders` | user | My orders |
| GET | `/api/orders/{id}` | owner/admin | Order details |
| POST | `/api/orders/{id}/cancel` | owner/admin | Cancel and release stock |

```bash
TOKEN=$(curl -s -X POST localhost:8080/api/auth/login -H 'Content-Type: application/json' \
  -d '{"email":"admin@cloudcart.dev","password":"Admin@12345"}' | jq -r .accessToken)

curl -s -X POST localhost:8080/api/orders -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  -d '{"items":[{"productId":1,"quantity":2}],"shippingAddress":"Mohali, Punjab"}' | jq
```

## Testing

```bash
mvn verify                 # unit + Spring Boot integration tests (H2, MockMvc, WebTestClient)
./scripts/smoke-test.sh    # end-to-end through the gateway against Docker Compose
```

| Module | What's tested |
|---|---|
| api-gateway | JWT validation (valid, expired, forged, malformed), header spoofing, public vs protected routes, storefront served |
| user-service | Register/login flow, duplicate email, wrong password, validation errors, admin-only endpoints |
| product-service | Search, pagination, sorting, admin authorization, all-or-nothing reservation, release, domain rules |
| order-service | Totals from reserved prices, ownership checks, cancel + compensation, out-of-stock pass-through, validation |

## Project structure

```
cloudcart/
├── api-gateway/          # Spring Cloud Gateway + JWT filter + static storefront (index.html)
├── user-service/
├── product-service/
├── order-service/
├── k8s/                  # Kustomize: deployments, services, HPA, ingress, network policies, postgres
├── monitoring/           # Prometheus scrape config + Grafana provisioning and dashboard
├── docker/               # Postgres init (one DB per service)
├── scripts/smoke-test.sh # end-to-end test
├── Dockerfile            # single multi-stage Dockerfile, --build-arg SERVICE=...
├── docker-compose.yml
├── Makefile
└── .github/workflows/ci.yml
```

## Tech stack

Java 21 · Spring Boot 3.3 · Spring Cloud Gateway · Spring Data JPA · Hibernate · PostgreSQL · H2 · JWT (jjwt) ·
BCrypt · Resilience4j · Micrometer · Prometheus · Grafana · Docker · Docker Compose · Kubernetes · Kustomize ·
GitHub Actions · GHCR · JUnit 5 · MockMvc · Mockito · WebTestClient

## Roadmap

- Kafka events (`OrderPlaced`) for an async notification service (transactional outbox pattern)
- Redis cache for the catalogue and rate limiting at the gateway
- Distributed tracing with OpenTelemetry + Jaeger
- Flyway migrations instead of `ddl-auto`
- Helm chart and Argo CD GitOps deployment

## License

MIT
