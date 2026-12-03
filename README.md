# SEPA Instant Payment & Fraud Screening Platform

Complete: four services, shared library, Dockerfiles, Kubernetes manifests, Bicep IaC, Azure DevOps pipeline, Postman collection and testing guide.

## Layout
```
sepa-platform/
├── pom.xml                       parent POM (Boot 3.4.1, Java 21, Spring Cloud 2024.0.0, JaCoCo, Failsafe)
├── docker-compose.yml            PostgreSQL, Redis; profiles: servicebus (emulator) | rabbitmq (fallback)
├── docker/postgres/              one database + role per service
├── docs/azure-config-and-observability.md   secrets map, managed identity, tracing
├── observability/applicationinsights.json   agent config (used by Phase 4 Dockerfiles)
├── docker/servicebus/Config.json topics + subscriptions for the Service Bus emulator
└── account-ledger-service/       entities, Flyway, services, REST API, tests
```

## Run locally
```bash
docker compose up -d                                  # postgres + redis
cd account-ledger-service
SPRING_PROFILES_ACTIVE=local mvn spring-boot:run      # seeds 3 demo accounts
```
Swagger UI: http://localhost:8081/swagger-ui.html - Health: http://localhost:8081/actuator/health

## Tests
```bash
mvn test       # unit tests (no Docker)
mvn verify     # + Testcontainers integration tests (*IT, needs Docker) + JaCoCo report
```

## API (all under /api/v1)
| Method | Path | Notes |
|---|---|---|
| POST | /accounts | 201, 409 duplicate IBAN |
| GET | /accounts/{iban} | balance + version |
| POST | /accounts/{iban}/deposits | optimistic locking, 409 on conflict |
| PATCH | /accounts/{iban}/status | ACTIVE / BLOCKED / CLOSED |
| GET | /accounts/{iban}/entries | paginated statement |
| POST | /transfers | idempotent by paymentId: 201 new, 200 replay |
| POST | /transfers/{paymentId}/reversal | saga compensation, idempotent |
| GET | /transfers/{paymentId} | |

Errors are RFC 7807 `application/problem+json` with `code`, `correlationId`, `timestamp`.

## Design decisions
- Optimistic locking (`@Version`) for deposits and status changes; pessimistic `FOR UPDATE` for transfers.
- Row locks taken in sorted-IBAN order, so opposite transfers cannot deadlock.
- `lock_timeout = 3s` per connection: callers get 503 instead of hanging.
- Idempotency re-checked after locks are held: concurrent duplicates settle once.
- Append-only `@Immutable` ledger entries, unique `(transaction_id, account_id, entry_type)`, `CHECK (balance >= 0)`.
- Sealed `LedgerException` + exhaustive pattern-matching `switch` in `GlobalExceptionHandler`.
- Records for all DTOs, virtual threads enabled, IBANs masked in logs and errors (GDPR).

## Phase 2: event flow (saga)
```
client --POST /payments (Idempotency-Key)--> orchestrator
   [tx: payment PENDING + outbox row] --relay--> topic payment-initiated
fraud-screening (sub fraud-screening) --rules--> [tx: decision + outbox row] --relay--> topic payment-decisions
orchestrator (sub payment-orchestrator):
   Approved --> ledger POST /transfers (idempotent) --> COMPLETED | FAILED
   Rejected --> REJECTED   (or, if already COMPLETED: ledger reversal --> REVERSED = compensation)
```
Guarantees: outbox = no lost events; message id = outbox id + idempotent consumers = no double effects;
`Idempotency-Key` in Redis with a UNIQUE constraint in PostgreSQL as the durable fallback.

## Run everything locally
```bash
docker compose --profile servicebus up -d          # postgres, redis, Service Bus emulator
mvn -q -DskipTests install                          # builds sepa-common + all services
(cd account-ledger-service        && SPRING_PROFILES_ACTIVE=local mvn spring-boot:run) &
(cd fraud-screening-service       && SPRING_PROFILES_ACTIVE=local mvn spring-boot:run) &
(cd payment-orchestrator-service  && mvn spring-boot:run) &

curl -s -X POST localhost:8082/api/v1/payments -H 'Content-Type: application/json' \
  -H 'Idempotency-Key: demo-1' \
  -d '{"debtorIban":"NL91ABNA0417164300","creditorIban":"DE89370400440532013000","amount":"125.00","reference":"demo"}'
# then GET localhost:8082/api/v1/payments/{paymentId}  -> COMPLETED
# amount 10000.01 -> REJECTED (HIGH_VALUE); creditor NL02ABNA0123456789 -> REJECTED (SANCTIONED_IBAN)
```
Note: the `rabbitmq` compose profile is infrastructure only; the services speak Service Bus (emulator locally).

## Phase 3: API gateway (:8080)
Public surface = `/api/v1/accounts/**` (ledger) and `/api/v1/payments/**` (orchestrator). Everything else is denied,
so `/api/v1/transfers` (ledger settlement) and the fraud service are internal only.

| Request | Required scope |
|---|---|
| `POST /api/v1/payments` | `payments:write` |
| `GET /api/v1/payments/**` | `payments:read` |
| `GET /api/v1/accounts/**` | `accounts:read` |
| other `/api/v1/accounts/**` | `accounts:write` |
| `/actuator/**` (except health, info) | role `OPS` |

- Rate limit: Redis token bucket per token subject (payments 10/s burst 20, accounts 50/s burst 100), 429 plus `X-RateLimit-*`.
- Resilience: circuit breaker with 503 problem+json fallback; GETs retried twice, POSTs never (clients use `Idempotency-Key`).
- `X-Correlation-ID` is validated or generated at the edge, added to every response (including 401/403) and forwarded.
- Production tokens: Entra ID JWKS (`JWK_SET_URI`, `JWT_ISSUER`, `JWT_AUDIENCE`). Scopes come from `scp`, app roles from `roles`.

### Local demo with the gateway
```bash
docker compose --profile servicebus --profile observability up -d
(cd api-gateway && SPRING_PROFILES_ACTIVE=local mvn spring-boot:run) &       # plus the three services as before
TOKEN=$(curl -s localhost:8080/dev/token | python3 -c 'import sys,json;print(json.load(sys.stdin)["access_token"])')
curl -s -X POST localhost:8080/api/v1/payments -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  -H 'Idempotency-Key: demo-2' \
  -d '{"debtorIban":"NL91ABNA0417164300","creditorIban":"DE89370400440532013000","amount":"125.00"}'
# traces: http://localhost:16686   (Jaeger)
```
`/dev/token` exists only under the `local` profile. Trust boundary: services behind the gateway do not validate tokens
themselves; Phase 4 restricts them with Kubernetes NetworkPolicies (only the gateway, and the orchestrator for the ledger, may call in).

## Phase 4: containers, infrastructure, pipeline
- Each service has a multi-stage `Dockerfile` (Maven build, Spring Boot layer extraction, JRE-only non-root runtime with the
  Application Insights agent). Build from the repository root: `docker build -f api-gateway/Dockerfile -t sepa/api-gateway .`
- `infra/` (Bicep) creates everything per environment, with one managed identity and one Key Vault per service.
- `k8s/` holds the manifests: restricted pod security, probes, HPA, PodDisruptionBudgets and default-deny NetworkPolicies.
- `azure-pipelines.yml`: Maven + Testcontainers + JaCoCo, SonarQube quality gate, Trivy (code and image) -> ACR -> dev -> approval -> prod.
- Setup steps, the variable group and the hardening backlog are in `docs/deployment.md`.

## Testing
`docs/testing-guide.md` has everything: Maven tests and what each proves, local startup, `scripts/smoke-test.sh`, the Postman
collection (`postman/`), manual curl scenarios with expected results, SQL invariants, resilience experiments, observability
checks, post-deployment verification and the known gaps. Start with `mvn verify`: the code has not been compiled by its author.
