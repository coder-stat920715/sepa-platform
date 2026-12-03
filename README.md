# SEPA Instant Payment & Fraud Screening Platform

> A banking-oriented distributed payment processing platform built with Java 21, Spring Boot, Spring Cloud Gateway, PostgreSQL, Redis, Azure Service Bus, Docker, Kubernetes, Azure Bicep and Azure DevOps.

**Repository:** https://github.com/coder-stat920715/sepa-platform

---

## Table of contents

1. [Project overview](#1-project-overview)
2. [Business objectives and scope](#2-business-objectives-and-scope)
3. [Technology stack](#3-technology-stack)
4. [Architecture documentation: The Four Cs](#4-architecture-documentation-the-four-cs)
5. [High-Level Design (HLD)](#5-high-level-design-hld)
6. [End-to-end business workflows](#6-end-to-end-business-workflows)
7. [Low-Level Design (LLD)](#7-low-level-design-lld)
8. [Microservice component specifications – six parameters](#8-microservice-component-specifications--six-parameters)
9. [Data architecture and consistency](#9-data-architecture-and-consistency)
10. [API design](#10-api-design)
11. [Java design patterns](#11-java-design-patterns)
12. [Microservices design patterns](#12-microservices-design-patterns)
13. [Security, reliability and compliance](#13-security-reliability-and-compliance)
14. [Observability and operational excellence](#14-observability-and-operational-excellence)
15. [Local development setup](#15-local-development-setup)
16. [Testing strategy](#16-testing-strategy)
17. [Azure cloud architecture](#17-azure-cloud-architecture)
18. [Deploying the platform to Azure – step by step](#18-deploying-the-platform-to-azure--step-by-step)
19. [Azure DevOps CI/CD pipeline](#19-azure-devops-cicd-pipeline)
20. [Scaling, performance and capacity planning](#20-scaling-performance-and-capacity-planning)
21. [Failure scenarios and recovery](#21-failure-scenarios-and-recovery)
22. [Architecture trade-offs and limitations](#22-architecture-trade-offs-and-limitations)
23. [Suggested production hardening](#23-suggested-production-hardening)
24. [Interview discussion guide](#24-interview-discussion-guide)
25. [Repository structure](#25-repository-structure)

---

## 1. Project overview

The SEPA Instant Payment & Fraud Screening Platform demonstrates a distributed banking payment workflow. A payment request enters through a secured API Gateway, is persisted by the Payment Orchestrator, screened asynchronously by the Fraud Screening Service, and settled by the Account Ledger Service when approved.

The platform is organized as four independently deployable Spring Boot applications and a shared Maven library:

- **API Gateway** – external API entry point, JWT validation, authorization, rate limiting, routing and resilience.
- **Payment Orchestrator** – owns payment lifecycle and coordinates the distributed workflow.
- **Fraud Screening Service** – evaluates payment events against fraud rules and publishes decisions.
- **Account Ledger Service** – owns account data, balances, transfers and immutable ledger entries.
- **sepa-common** – shared technical contracts/utilities where appropriate; it must not become a shared domain model that couples service ownership.

The system uses synchronous REST for request-response interactions and asynchronous messaging for fraud screening and payment decisions. PostgreSQL is used for durable service data, Redis supports low-latency coordination, and Azure Service Bus provides event transport.

### Key capabilities represented in the repository

- Java 21 and Spring Boot 3.4.1 baseline, with Spring Cloud 2024.0.0.
- Multi-module Maven build.
- PostgreSQL with Flyway migrations and service-specific database roles.
- Redis-backed idempotency/rate-limiting capabilities.
- Azure Service Bus topics and subscriptions; local emulator profile and RabbitMQ infrastructure fallback profile.
- Transactional outbox and idempotent event handling.
- Saga-style payment orchestration and compensating reversal.
- Optimistic locking for account updates and pessimistic row locking for transfers.
- API Gateway with JWT issuer/audience validation, scopes, rate limits and circuit-breaker behavior.
- Docker multi-stage images and Kubernetes manifests.
- Azure Bicep infrastructure-as-code.
- Azure DevOps pipeline with Maven verification, SonarQube, Trivy, ACR, AKS deployment and production approval.
- Micrometer metrics, OpenTelemetry tracing locally and Application Insights in Azure.

> **Implementation accuracy:** This README describes capabilities documented in the repository. Before presenting a feature as production-proven, run the build, integration tests, deployment and operational tests in the target environment. The repository's current testing guide explicitly notes that the code had not been compiled by its author at the time that note was written. Treat a successful CI run as a required validation gate, not an assumption.

---

## 2. Business objectives and scope

### 2.1 Business problem

Instant payment systems need to process transfers quickly while preserving financial correctness, preventing duplicate execution, screening suspicious transactions and maintaining an auditable record of money movement.

A distributed implementation must address several challenges:

1. A client may retry because a response was lost even though the payment was accepted.
2. Fraud screening and ledger settlement are separate operations and cannot share one ordinary database transaction.
3. Events can be delivered more than once or consumers can restart during processing.
4. Two concurrent transfers can attempt to debit the same account.
5. A service or dependency may be unavailable temporarily.
6. Financial entries must remain traceable and must not be silently overwritten.
7. Access to payment and account APIs must be authenticated, authorized, rate-limited and audited.

### 2.2 Functional scope

| Capability | Description |
|---|---|
| Account creation | Create an account identified by IBAN; reject duplicate IBANs |
| Account inquiry | Retrieve account balance and version |
| Deposit | Apply a deposit with concurrency protection |
| Account status | Change account status to ACTIVE, BLOCKED or CLOSED |
| Account statement | Retrieve paginated ledger entries |
| Payment initiation | Accept a payment with an idempotency key |
| Fraud screening | Evaluate payment rules and publish an approval/rejection decision |
| Settlement | Debit debtor and credit creditor through ledger transfer |
| Payment inquiry | Retrieve payment status by payment ID |
| Reversal | Compensate a completed transfer through an idempotent reversal operation |

### 2.3 Non-functional objectives

- **Correctness:** no negative account balance; no duplicate financial side effect for a repeated payment.
- **Availability:** isolate transient downstream failures and expose health/readiness.
- **Performance:** keep synchronous APIs short and move fraud processing to asynchronous events.
- **Security:** authenticate at the gateway, authorize by scopes, keep secrets out of source code and restrict network paths.
- **Auditability:** retain append-only ledger entries and correlation identifiers across asynchronous hops.
- **Operability:** provide metrics, logs, traces, health checks, deployment rollbacks and security scanning.

This is an educational/reference implementation, not a certification that the platform meets every SEPA scheme, EPC rulebook, PSD2, GDPR, DORA or bank-specific regulatory obligation. Such compliance requires formal requirements mapping, controls evidence, independent testing and operational governance.

---

## 3. Technology stack

| Area | Technology | Role |
|---|---|---|
| Language | Java 21 | Application implementation |
| Framework | Spring Boot 3.4.1 | Service runtime and dependency management |
| Cloud integration | Spring Cloud 2024.0.0 / Spring Cloud Azure libraries as configured | Gateway and Azure integration |
| API gateway | Spring Cloud Gateway | Routing, JWT resource server, rate limiting and resilience |
| Persistence | Spring Data JPA / Hibernate | Object-relational persistence |
| Database | PostgreSQL | Durable service-owned data |
| Schema migration | Flyway | Versioned database migrations |
| Cache / coordination | Redis | Rate limiting and idempotency support |
| Messaging | Azure Service Bus | Asynchronous event distribution |
| Local infrastructure | Docker Compose | PostgreSQL, Redis and local messaging profiles |
| Containerization | Docker | Reproducible application images |
| Orchestration | Kubernetes / AKS | Deployment, service discovery, HPA and network policies |
| IaC | Azure Bicep | Repeatable Azure resource provisioning |
| CI/CD | Azure DevOps YAML Pipelines | Build, scan, publish and deploy |
| Code quality | SonarQube | Static analysis and quality gate |
| Vulnerability scanning | Trivy | Dependency, secret, image and configuration scanning |
| Metrics | Micrometer / Prometheus endpoint | Application metrics |
| Distributed tracing | Micrometer Tracing / OpenTelemetry / Jaeger locally | Trace propagation |
| Azure monitoring | Application Insights / Log Analytics | Cloud telemetry and diagnostics |
| Testing | JUnit 5, Maven Failsafe, Testcontainers, JaCoCo | Unit, integration and coverage reporting |
| API verification | Postman and smoke-test scripts | Functional verification |

Version values above reflect the repository's parent build metadata where visible. Confirm actual resolved dependency versions with `mvn help:effective-pom` and dependency reports before upgrading or publishing a software bill of materials.

---

## 4. Architecture documentation: The Four Cs

The Four Cs provide progressively deeper architecture views. They are not four separate systems; each view describes the same platform for a different audience.

### 4.1 Context view – who uses the platform?

**Audience:** business stakeholders, solution architects, security architects and product owners.

**System boundary:** SEPA payment platform.

External actors and dependencies:

- Customer / banking channel – initiates a payment and checks its status.
- Microsoft Entra ID – issues access tokens.
- SEPA platform – validates, screens, orchestrates and settles payments.
- Operations / support – monitors health, traces and operational metrics.
- Azure managed services – database, messaging, cache, secrets and monitoring.

```mermaid
flowchart LR
    Customer[Customer / Banking Channel]
    Ops[Operations Team]
    Entra[Microsoft Entra ID]
    Platform((SEPA Payment Platform))
    Bank[External Banking / Scheme Integrations - future boundary]
    Azure[Azure Managed Services]

    Customer -->|Payment and account APIs| Platform
    Entra -->|OAuth2/OIDC access token| Customer
    Platform -->|JWT/JWKS validation| Entra
    Platform -->|Persistence, events, secrets, telemetry| Azure
    Ops -->|Dashboards, alerts, traces| Azure
    Platform -.->|Future external settlement integration| Bank
```

The external bank/scheme integration is a conceptual extension point. Do not represent it as an implemented connector unless one is added to the code.

### 4.2 Container view – what deployable units exist?

**Audience:** solution architects, platform engineers and technical leads.

| Container | Technology | Responsibility | Data ownership |
|---|---|---|---|
| API Gateway | Spring Cloud Gateway | Public API, JWT/scope checks, routing, rate limiting | No payment ledger ownership |
| Payment Orchestrator | Spring Boot | Payment state machine and Saga coordination | Payment database |
| Fraud Screening | Spring Boot | Fraud rule evaluation and decision publication | Fraud database |
| Account Ledger | Spring Boot | Accounts, transfers and immutable entries | Ledger database |
| PostgreSQL | Relational database | Durable service data | Separate schema/database and roles per service |
| Redis | In-memory data store | Rate limiting and idempotency acceleration | Ephemeral coordination data |
| Azure Service Bus | Messaging service | Payment initiated and decision topics | Message transport |
| Key Vault | Secret store | Service-specific database/cache secrets | Secret ownership |
| AKS | Kubernetes | Runs service containers | Runtime platform |
| ACR | Container registry | Stores versioned service images | Image artifacts |
| Application Insights | APM | Metrics, traces and diagnostics | Telemetry |

```mermaid
flowchart TB
    User[Banking Client]
    Entra[Entra ID]
    subgraph AKS[Azure Kubernetes Service - sepa namespace]
      GW[api-gateway]
      PO[payment-orchestrator-service]
      FS[fraud-screening-service]
      AL[account-ledger-service]
      GW --> PO
      GW --> AL
      PO --> AL
    end
    SB[Azure Service Bus]
    Redis[(Azure Cache for Redis)]
    PG1[(Payment PostgreSQL DB)]
    PG2[(Fraud PostgreSQL DB)]
    PG3[(Ledger PostgreSQL DB)]
    KV1[Service Key Vaults]
    ACR[Azure Container Registry]
    AI[Application Insights]

    User --> GW
    Entra -. JWT metadata .-> GW
    PO <--> SB
    FS <--> SB
    PO --> PG1
    FS --> PG2
    AL --> PG3
    GW --> Redis
    PO --> Redis
    FS --> Redis
    GW -. secrets/config .-> KV1
    PO -. secrets/config .-> KV1
    FS -. secrets/config .-> KV1
    AL -. secrets/config .-> KV1
    ACR -. image pulls .-> AKS
    AKS --> AI
```

### 4.3 Component view – what is inside each service?

Use the following logical decomposition when explaining the source packages. The exact class names and package boundaries should be checked against the current source tree.

```mermaid
flowchart TB
    HTTP[HTTP / Service Bus Input]
    Controller[Controller or Event Listener]
    Validation[Validation and Mapping]
    AppService[Application Service]
    Domain[Domain Rules / State Transitions]
    Repository[Repository]
    DB[(Service-owned Database)]
    Outbox[Outbox Publisher]
    Bus[Service Bus]

    HTTP --> Controller --> Validation --> AppService --> Domain
    Domain --> Repository --> DB
    AppService --> Outbox --> DB
    Outbox --> Bus
```

A typical service has these responsibilities:

- **Inbound adapters:** REST controllers and message listeners.
- **Application layer:** use cases and transaction boundaries.
- **Domain layer:** business invariants and state transitions.
- **Outbound adapters:** repositories, Redis clients, REST clients and messaging publishers.
- **Configuration:** security, serialization, clients, telemetry and infrastructure properties.
- **Error boundary:** validation errors, domain errors and dependency failures translated into stable API/event outcomes.

### 4.4 Code view – how is a use case implemented?

For a payment initiation, the code-level flow should be explainable as:

1. Controller receives and validates the request.
2. Application service checks the idempotency key.
3. Existing request is returned if it is a valid replay.
4. A new payment is persisted with `PENDING` state.
5. An outbox event is persisted in the same database transaction.
6. Outbox relay publishes the event.
7. Consumer processes the event idempotently.
8. Payment state is advanced based on fraud and ledger outcomes.

At code level, document the actual class names, method names, transaction annotations, entity mappings, unique constraints and exception types from the current implementation. Avoid inventing class names in an architecture document.

---

## 5. High-Level Design (HLD)

### 5.1 Logical architecture

```mermaid
flowchart TB
    Client[Banking Channel / Client]
    Auth[Microsoft Entra ID]
    Ingress[NGINX Ingress - TLS]
    Gateway[API Gateway]
    Orchestrator[Payment Orchestrator]
    Fraud[Fraud Screening]
    Ledger[Account Ledger]
    Topic1[(payment-initiated)]
    Topic2[(payment-decisions)]
    Redis[(Redis)]
    PaymentDB[(Payment DB)]
    FraudDB[(Fraud DB)]
    LedgerDB[(Ledger DB)]
    Vault[Key Vault]
    Monitor[Application Insights]

    Client -->|HTTPS| Ingress --> Gateway
    Auth -. token issuer and signing keys .-> Gateway
    Gateway --> Orchestrator
    Gateway --> Ledger
    Gateway --> Redis
    Orchestrator --> PaymentDB
    Orchestrator --> Topic1
    Topic1 --> Fraud
    Fraud --> FraudDB
    Fraud --> Topic2
    Topic2 --> Orchestrator
    Orchestrator --> Ledger
    Ledger --> LedgerDB
    Orchestrator --> Redis
    Fraud --> Redis
    Gateway -. workload identity .-> Vault
    Orchestrator -. workload identity .-> Vault
    Fraud -. workload identity .-> Vault
    Ledger -. workload identity .-> Vault
    Gateway --> Monitor
    Orchestrator --> Monitor
    Fraud --> Monitor
    Ledger --> Monitor
```

### 5.2 Communication styles

| Interaction | Style | Why |
|---|---|---|
| Client to Gateway | HTTPS REST | Immediate API response and centralized policy enforcement |
| Gateway to services | HTTP REST | Synchronous account/payment queries and commands |
| Orchestrator to fraud | Service Bus event | Decouple fraud evaluation from request thread |
| Fraud to orchestrator | Service Bus event | Asynchronous decision delivery |
| Orchestrator to ledger | HTTP REST | Explicit settlement command with response |
| Services to PostgreSQL | JDBC/JPA | Durable transactional state |
| Services to Redis | Redis protocol | Low-latency coordination |
| Services to Azure services | Managed identity / workload identity | Avoid long-lived Azure credentials |

### 5.3 Architectural principles

1. **Bounded contexts:** payments, fraud and ledger have distinct business ownership.
2. **Database per service:** a service accesses its own persistence boundary; other services use APIs/events.
3. **Loose coupling:** asynchronous events decouple fraud decision time from payment initiation.
4. **Financial invariants:** database constraints and transaction boundaries protect balances and ledger records.
5. **Defense in depth:** TLS ingress, JWT/scope authorization, private service exposure, network policies and managed identities.
6. **Failure containment:** timeouts, circuit breakers, idempotency and compensating actions.
7. **Observability by design:** correlation IDs and trace context travel across synchronous and asynchronous boundaries.

---

## 6. End-to-end business workflows

### 6.1 Successful payment

```mermaid
sequenceDiagram
    autonumber
    actor Customer
    participant GW as API Gateway
    participant PO as Payment Orchestrator
    participant PDB as Payment DB
    participant SB as Azure Service Bus
    participant FS as Fraud Screening
    participant FDB as Fraud DB
    participant AL as Account Ledger
    participant LDB as Ledger DB

    Customer->>GW: POST /api/v1/payments + Idempotency-Key + JWT
    GW->>GW: Validate JWT, scope, rate limit, correlation ID
    GW->>PO: Forward authenticated request
    PO->>PDB: Transaction: payment PENDING + outbox row
    PDB-->>PO: Commit
    PO-->>Customer: Accepted payment / payment ID
    PO->>SB: Outbox relay publishes payment-initiated
    SB->>FS: Deliver event
    FS->>FDB: Transaction: fraud decision + outbox
    FDB-->>FS: Commit
    FS->>SB: Publish payment-decisions
    SB->>PO: Deliver decision
    PO->>AL: POST /api/v1/transfers (idempotent)
    AL->>LDB: Lock accounts; debit/credit; append entries
    LDB-->>AL: Commit
    AL-->>PO: Settlement result
    PO->>PDB: Update payment COMPLETED
    Customer->>GW: GET /api/v1/payments/{paymentId}
    GW->>PO: Query payment
    PO-->>Customer: COMPLETED
```

**Important:** the initial HTTP response may represent acceptance/creation, not final settlement. The client must query payment status or use a future notification mechanism. Do not promise a synchronous final result when the fraud and settlement path is asynchronous.

### 6.2 Fraud rejection

1. Payment is accepted and stored as `PENDING`.
2. Fraud event is published through the outbox relay.
3. Fraud service evaluates configured rules.
4. A rejected decision is saved and published.
5. Orchestrator consumes the decision and changes payment status to `REJECTED`.
6. Ledger settlement is not invoked.
7. The decision reason should be retained for audit and support, subject to data minimization.

Examples documented in the repository:
- Amount `10000.01` triggers a `HIGH_VALUE` rejection.
- Creditor IBAN `NL02ABNA0123456789` triggers `SANCTIONED_IBAN`.

These are demonstration rules, not a complete production fraud model.

### 6.3 Duplicate payment request

- Client sends the same `Idempotency-Key` for a retry.
- Gateway forwards the request; the orchestrator checks the key.
- A replay returns the existing payment/result rather than creating a second payment.
- PostgreSQL unique constraints provide durable protection if Redis state is unavailable or expires.
- Ledger settlement also uses payment identity/idempotency to prevent duplicate debit/credit effects.

**Interview point:** idempotency is an end-to-end business property. It cannot be implemented safely only in the API Gateway.

### 6.4 Payment reversal / Saga compensation

A distributed workflow cannot simply roll back a database transaction after another service has committed.

If a payment was settled and a later business outcome requires compensation:

1. Orchestrator identifies that the original settlement completed.
2. Orchestrator requests an idempotent ledger reversal.
3. Ledger appends compensating entries; it does not delete or rewrite original ledger history.
4. Payment status moves to `REVERSED` after successful compensation.
5. If compensation fails, the Saga remains in a recoverable state and must be retried/reconciled.

The reversal endpoint is documented as `POST /api/v1/transfers/{paymentId}/reversal`.

---

## 7. Low-Level Design (LLD)

### 7.1 Layered service structure

A service should separate inbound transport, use cases, domain rules and infrastructure.

| Layer | Responsibilities | Design guidance |
|---|---|---|
| API/controller | HTTP contract, status codes, request validation | Keep business logic out of controllers |
| DTO/mapper | External request and response models | Do not expose persistence entities directly |
| Application service | Use-case orchestration and transaction boundary | Coordinate domain operations |
| Domain model | Payment/account state rules and invariants | Keep business decisions explicit |
| Repository | Persistence queries | Encapsulate database access |
| Messaging adapter | Outbox relay and event listener | Handle retries and duplicate delivery |
| Client adapter | Calls to other services | Timeouts, error mapping and idempotency |
| Configuration | Security, messaging, database and telemetry | Externalize environment-specific values |
| Exception mapping | Convert exceptions into stable API problems | Do not leak SQL, tokens or secrets |

### 7.2 Payment state model

The business state machine should be treated as an explicit domain contract. The following is a conceptual view of states documented by the API and event flow:

```mermaid
stateDiagram-v2
    [*] --> PENDING
    PENDING --> REJECTED: Fraud rejected
    PENDING --> COMPLETED: Fraud approved and ledger settled
    PENDING --> FAILED: Settlement failed terminally
    COMPLETED --> REVERSED: Compensation succeeded
    REJECTED --> [*]
    FAILED --> [*]
    REVERSED --> [*]
    COMPLETED --> [*]
```

Rules:
- A payment should not move directly from `PENDING` to `REVERSED` without a completed settlement to compensate.
- Duplicate events must not cause invalid repeated transitions.
- Terminal states should not be casually overwritten.
- State transitions should be guarded by transaction and concurrency controls.

### 7.3 Ledger transfer transaction

The ledger transfer is a critical financial consistency boundary.

Expected logical operations:

1. Validate payment identity and amount.
2. Check whether the payment has already been applied.
3. Acquire row locks for both accounts in deterministic sorted-IBAN order.
4. Re-check idempotency after locks are acquired.
5. Validate account status and available balance.
6. Debit debtor and credit creditor.
7. Append immutable ledger entries.
8. Enforce unique transaction/account/entry-type key.
9. Commit the database transaction.

The repository documents:
- Pessimistic `FOR UPDATE` locking for transfers.
- Deterministic sorted-IBAN lock ordering to reduce deadlock risk.
- A three-second database lock timeout, returning a controlled service error rather than hanging.
- Optimistic `@Version` locking for deposits and status updates.
- A database `CHECK (balance >= 0)` constraint.
- Immutable ledger entries and a unique constraint on `(transaction_id, account_id, entry_type)`.

### 7.4 Optimistic vs pessimistic locking

| Concern | Optimistic locking | Pessimistic locking |
|---|---|---|
| Mechanism | Version column such as `@Version` | Database row lock such as `FOR UPDATE` |
| Best fit | Lower contention updates | Critical concurrent transfer |
| Contention | Detects conflict at update time | Serializes conflicting writers |
| Throughput | Good when collisions are uncommon | Can reduce concurrency under contention |
| Failure | Version conflict must be handled/retried safely | Lock wait/timeout/deadlock must be handled |
| Project use | Deposit and account status updates | Transfer settlement |

### 7.5 API error model

Errors use RFC 7807-style `application/problem+json`, with additional fields such as `code`, `correlationId` and `timestamp`.

Example shape (illustrative):

```json
{
  "type": "about:blank",
  "title": "Conflict",
  "status": 409,
  "detail": "The request conflicts with the current resource state.",
  "code": "IDEMPOTENCY_CONFLICT",
  "correlationId": "e8d2d7a1-...",
  "timestamp": "2026-12-03T10:15:30Z"
}
```

Do not return internal stack traces, SQL statements, credentials, full access tokens or unnecessary personal/financial data.

---

## 8. Microservice component specifications – six parameters

The six parameters below are the standard architecture template for every service:

1. Primary Purpose & Key Responsibilities
2. Measuring Success (KPIs)
3. Data Flow, Response Times & Failure Impact
4. Technologies, Advantages & Limitations
5. Scalability & Performance Targets
6. Security, Reliability & Compliance

**KPI and latency note:** the repository does not establish production SLOs or benchmark results. Numerical targets below are proposed engineering objectives for a test environment and must be validated with load tests, infrastructure sizing, regional topology and business requirements. They are not measured claims.

### 8.1 API Gateway

#### 1. Primary purpose and key responsibilities

The API Gateway is the single public application entry point. It protects internal services from direct public access and applies cross-cutting policies consistently.

Responsibilities:
- Route `/api/v1/accounts/**` to Account Ledger.
- Route `/api/v1/payments/**` to Payment Orchestrator.
- Validate JWT issuer, audience and signing keys using Entra ID JWKS.
- Enforce scopes such as `payments:write`, `payments:read`, `accounts:read` and `accounts:write`.
- Restrict operational actuator endpoints to the OPS role, apart from allowed health/info endpoints.
- Apply Redis token-bucket rate limits per token subject.
- Validate or generate `X-Correlation-ID` and propagate it downstream.
- Apply circuit-breaker fallback behavior and safe GET retries.
- Deny unexposed internal routes such as direct ledger transfer endpoints.

#### 2. Measuring success (KPIs)

| KPI | Proposed objective | Measurement |
|---|---:|---|
| Gateway availability | 99.9% or higher in a non-HA reference environment; define higher target for production | Availability monitor |
| Added gateway latency | p95 below 30 ms excluding downstream time | Gateway timer |
| JWT validation failure visibility | 100% of denied requests classified | Security metrics |
| Rate-limit enforcement | No sustained traffic above configured token bucket | 429 and rate-limit metrics |
| 5xx rate | Below 0.1% excluding intentional fault tests | HTTP server metrics |
| Correlation coverage | 100% of API responses carry correlation ID | Integration test |

These are proposed targets, not repository benchmark results.

#### 3. Data flow, response times and failure impact

Flow:
1. Client sends HTTPS request with bearer token.
2. Ingress terminates TLS and forwards to gateway.
3. Gateway validates JWT metadata/signature and claims.
4. Gateway checks route-specific scope and rate limit.
5. Gateway attaches correlation ID and routes to an internal service.
6. Downstream response is returned with correlation information.

Repository-configured token-bucket examples:
- Payments: 10 requests/second, burst 20.
- Accounts: 50 requests/second, burst 100.

Failure behavior:
- Invalid token: 401.
- Missing scope: 403.
- Rate limit exceeded: 429 and rate-limit headers.
- Circuit open/downstream unavailable: controlled 503 problem response.
- GET retries: two retries are documented; POST requests are not automatically retried.
- Redis unavailable: rate limiting/idempotency behavior needs an explicit fail-open/fail-closed policy and alerting; do not assume it is harmless.

#### 4. Technologies, advantages and limitations

**Technologies:** Spring Cloud Gateway, Spring Security resource server, Entra ID JWKS, Redis, Resilience4j/circuit breaker integration as configured, Micrometer and WebFlux runtime.

Advantages:
- Centralized security and traffic policy.
- Internal services need not be public.
- Consistent correlation and error handling.
- Token bucket protects downstream capacity.

Limitations:
- Gateway can become a bottleneck or shared failure point if not replicated.
- Gateway-only authentication means internal network controls are critical.
- JWT claim and JWKS cache behavior must be understood during key rotation.
- Rate limiting by token subject does not automatically provide global business-level quotas across all identities.

#### 5. Scalability and performance targets

- Run multiple gateway replicas behind ingress.
- Use HPA based on CPU and/or request/concurrency metrics.
- Keep filters non-blocking; avoid blocking I/O on event-loop threads.
- Tune Redis connection pools and gateway HTTP connection pools.
- Set downstream connect/read timeouts.
- Load-test burst behavior and ensure rate limiting is distributed across replicas.
- Proposed initial target: p95 gateway-added latency below 30 ms at expected peak traffic.

#### 6. Security, reliability and compliance

- HTTPS at ingress; TLS between trust zones where required by deployment policy.
- JWT signature, issuer and audience validation.
- Scope-based authorization and OPS role for operational endpoints.
- Internal services exposed as ClusterIP, not public LoadBalancer services.
- Default-deny Kubernetes NetworkPolicies.
- Rate limits and request-size limits.
- Do not log bearer tokens, full IBANs or sensitive request bodies.
- Gateway availability, key rotation and Redis dependency must be monitored.

### 8.2 Payment Orchestrator Service

#### 1. Primary purpose and key responsibilities

Owns the payment lifecycle and coordinates the distributed payment process.

Responsibilities:
- Accept payment initiation requests.
- Validate debtor/creditor identifiers, amount and request semantics.
- Enforce idempotency using the client key and durable database uniqueness.
- Create `PENDING` payment state.
- Persist payment and outbox event atomically.
- Publish payment-initiated events through the outbox relay.
- Consume fraud decisions.
- Invoke ledger settlement for approved payments.
- Update payment state to COMPLETED, FAILED or REJECTED.
- Trigger ledger reversal as a Saga compensation when needed.
- Expose payment status and operational metrics.

#### 2. Measuring success (KPIs)

| KPI | Proposed objective | Measurement |
|---|---:|---|
| Payment acceptance latency | p95 below 250 ms excluding final asynchronous settlement | API timer |
| Duplicate financial effects | Zero | Idempotency and reconciliation tests |
| Outbox publication success | 99.9% within defined event SLO | Outbox metrics |
| Pending outbox age | Alert if older than 60 seconds in normal operation | `outbox.pending` age |
| Payment state correctness | 100% valid state transitions | Domain/integration tests |
| Payment completion time | Define business SLO, e.g. p95 under 5 seconds in test topology | End-to-end trace |

#### 3. Data flow, response times and failure impact

Initiation:
- Gateway forwards authenticated command.
- Orchestrator validates idempotency.
- Database transaction writes payment and outbox record.
- API returns an accepted/created response and payment identifier.

Asynchronous progression:
- Outbox relay publishes `payment-initiated`.
- Fraud service evaluates and publishes decision.
- Orchestrator consumes decision.
- Approved payment calls ledger transfer.
- Payment status is persisted.

Failure impact:
- Database unavailable: initiation cannot safely be accepted; return controlled 5xx.
- Service Bus unavailable: outbox rows remain pending and relay retries; payment remains pending.
- Fraud service unavailable: payment remains pending; alert on event age and dead-letter count.
- Ledger unavailable: do not mark payment completed; retry only according to safe settlement semantics.
- Duplicate event: consumer idempotency prevents repeated state changes.
- Reversal failure: retain recoverable Saga state and reconcile; never silently mark reversed.

#### 4. Technologies, advantages and limitations

**Technologies:** Spring Boot, Spring Data JPA, PostgreSQL, Flyway, Azure Service Bus, Redis, REST client, Micrometer, Spring transaction management.

Advantages:
- Business workflow is explicit and observable.
- Outbox protects against lost publication after database commit.
- Idempotency protects client retries.
- Saga compensation handles distributed business reversal.

Limitations:
- Saga is eventually consistent; clients must understand intermediate states.
- Outbox relay and consumer need operational recovery.
- A single orchestrator can become a hot service under high payment volume.
- Redis is an optimization, not a replacement for durable uniqueness constraints.

#### 5. Scalability and performance targets

- Stateless API instances; persist all workflow state.
- Scale replicas horizontally using CPU, request rate and queue/outbox backlog.
- Partition or batch outbox polling carefully to avoid duplicate work.
- Index payment ID, idempotency key, status and outbox publication columns.
- Bound database connection pools and downstream concurrency.
- Use Service Bus subscription scaling and consumer concurrency controls.
- Proposed acceptance p95 below 250 ms; asynchronous completion SLO must be measured separately.

#### 6. Security, reliability and compliance

- Only gateway should accept public payment traffic.
- Use managed identity for Service Bus and Key Vault access in Azure.
- Store DB password and Redis key in the service's Key Vault.
- Enforce unique idempotency constraints and legal state transitions.
- Mask IBANs in logs and error messages.
- Preserve audit metadata and payment state history according to retention policy.
- Do not log payment secrets or full personal data.
- Define reconciliation, dead-letter replay and incident procedures.

### 8.3 Fraud Screening Service

#### 1. Primary purpose and key responsibilities

Consumes initiated payment events, evaluates configured fraud rules, persists a decision and publishes the decision event.

Responsibilities:
- Subscribe to `payment-initiated`.
- Validate event schema and required attributes.
- Evaluate configured demonstration rules.
- Produce APPROVED/REJECTED decision and reason code.
- Persist decision and outbox record in one transaction.
- Publish to `payment-decisions`.
- Handle duplicate delivery idempotently.
- Expose decision and outbox metrics.

Documented demonstration rules include a high-value threshold and a sanctioned IBAN example. These are deterministic sample rules, not a production machine-learning fraud engine.

#### 2. Measuring success (KPIs)

| KPI | Proposed objective | Measurement |
|---|---:|---|
| Event processing latency | p95 below 500 ms for rule-only evaluation | Consumer timer |
| Decision publication | 99.9% within 5 seconds under normal load | Outbox and message timestamps |
| Duplicate decision side effects | Zero | Idempotency tests |
| Consumer failure rate | Below 0.1% excluding poison-message tests | Exception counters |
| Dead-letter volume | Zero sustained growth | Service Bus DLQ |
| Rule explainability | 100% decisions carry reason code | Decision data validation |

#### 3. Data flow, response times and failure impact

1. Service Bus delivers event to fraud subscription.
2. Listener restores correlation context.
3. Consumer checks event identity/idempotency.
4. Fraud rules evaluate amount, IBAN and other available attributes.
5. Decision and outbox record are committed.
6. Outbox relay publishes decision event.
7. Message is acknowledged according to successful processing semantics.

Failure impact:
- Fraud database unavailable: do not acknowledge successful processing; allow retry according to configured delivery behavior.
- Invalid event: route to dead-letter after bounded delivery attempts; alert and inspect safely.
- Service Bus unavailable: decision outbox accumulates until publishing recovers.
- Duplicate delivery: unique event identity/idempotent consumer prevents duplicate decision side effects.
- Slow rule evaluation: increases subscription backlog and payment completion time.

#### 4. Technologies, advantages and limitations

**Technologies:** Spring Boot, Azure Service Bus, PostgreSQL, Flyway, Redis where used, Micrometer and Application Insights.

Advantages:
- Independent deployment and scaling.
- Fraud processing does not block the initial payment acceptance request.
- Rules can evolve separately from ledger implementation.
- Decision reasons support audit and investigation.

Limitations:
- Demonstration rules are simplistic and can produce false positives/negatives.
- Eventual consistency means a payment remains pending while screening is in progress.
- A production fraud platform needs feature governance, model monitoring, explainability, case management and human review processes.

#### 5. Scalability and performance targets

- Scale consumers based on subscription backlog, age of oldest message and processing rate.
- Use bounded concurrency and database pool sizing.
- Make rules deterministic and inexpensive in the synchronous consumer path.
- Cache reference data only with defined freshness and invalidation.
- Partition by a stable business key only if ordering requirements are understood.
- Proposed rule-only evaluation p95 below 500 ms; validate with realistic event volume.

#### 6. Security, reliability and compliance

- Use workload identity and topic-scoped sender/receiver roles.
- Do not place secrets or unnecessary personal data in events.
- Encrypt transport and storage according to Azure configuration.
- Validate schema and reject malformed events safely.
- Preserve decision reason, rule version and timestamp for audit where implemented.
- Define retention, access control and investigation workflow for fraud data.
- Avoid treating a sample sanctioned-IBAN list as a complete sanctions screening control.

### 8.4 Account Ledger Service

#### 1. Primary purpose and key responsibilities

Owns account balances, account status, transfers and immutable financial entries.

Responsibilities:
- Create accounts with unique IBAN.
- Retrieve account details and balance.
- Apply deposits with optimistic locking.
- Update account status.
- Provide paginated account statements.
- Execute idempotent transfers.
- Lock debtor and creditor rows in deterministic order.
- Enforce sufficient funds and non-negative balance.
- Append immutable debit/credit entries.
- Execute idempotent reversal as compensating entries.

#### 2. Measuring success (KPIs)

| KPI | Proposed objective | Measurement |
|---|---:|---|
| Transfer API latency | p95 below 300 ms under target load | API timer |
| Negative balance violations | Zero | DB constraint and invariant tests |
| Duplicate transfer effects | Zero | Unique constraint and replay tests |
| Deadlock rate | Near zero; alert on any sustained increase | PostgreSQL metrics/logs |
| Lock timeout rate | Below agreed contention budget | DB and application metrics |
| Ledger audit completeness | Every committed transfer has balanced entries | Reconciliation test |

#### 3. Data flow, response times and failure impact

Transfer:
1. Receive transfer command from authorized internal caller.
2. Validate payment identity and amount.
3. Lock account rows in sorted IBAN order.
4. Re-check idempotency after acquiring locks.
5. Validate both accounts and available balance.
6. Update balances and append debit/credit entries.
7. Commit as one database transaction.
8. Return settlement result.

Failure impact:
- Database unavailable: settlement fails; orchestrator must not mark payment completed.
- Lock timeout: controlled failure response; caller may retry only with same idempotency identity.
- Optimistic version conflict: caller receives conflict and can safely retry according to use case.
- Duplicate transfer: return original outcome without reapplying financial effects.
- Partial application: transaction rollback prevents one-sided debit/credit commit.

#### 4. Technologies, advantages and limitations

**Technologies:** Spring Boot, Spring Data JPA/Hibernate, PostgreSQL, Flyway, database constraints, optimistic and pessimistic locking, REST API.

Advantages:
- Strong transactional boundary for account and ledger data.
- Append-only entries support auditability.
- Database constraints protect invariants even if application logic regresses.
- Deterministic lock ordering reduces opposite-transfer deadlock risk.

Limitations:
- Row-level locking can reduce throughput for hot accounts.
- A single relational database has finite write capacity.
- Cross-region active-active writes require a carefully designed consistency strategy.
- Immutable records require explicit correction/reversal workflows rather than destructive updates.

#### 5. Scalability and performance targets

- Scale stateless service replicas horizontally; database write capacity remains the primary constraint.
- Index IBAN, payment/transaction ID and statement pagination keys.
- Use keyset pagination for very large statements if offset pagination becomes expensive.
- Tune PostgreSQL pool size based on database connection limits.
- Monitor lock wait, deadlocks, slow queries and WAL/checkpoint behavior.
- Consider partitioning ledger entries by time or account only after measuring query patterns.
- Proposed transfer p95 below 300 ms in a defined test topology.

#### 6. Security, reliability and compliance

- Ledger settlement endpoint is internal-only through gateway/network policies and orchestrator access rules.
- Validate caller identity at trust boundaries; network policy alone is not cryptographic service authentication.
- Use least-privilege database role for ledger service.
- Mask IBANs in logs and errors.
- Append-only ledger entries and unique constraints protect audit history.
- Encrypt data at rest/in transit and define backup/restore objectives.
- Establish reconciliation between payment state and ledger transactions.
- Define retention and access policies for financial records.

### 8.5 Shared library – sepa-common

#### 1. Primary purpose and key responsibilities

Provides genuinely cross-cutting technical utilities/contracts shared by services. Suitable examples include stable event envelope definitions, common error metadata or serialization helpers, provided they do not couple service domain models.

#### 2. KPIs

- No runtime availability dependency because it is a compile-time library.
- No unintended transitive dependency growth.
- Backward-compatible event/API contract evolution.
- Build and dependency convergence success.

#### 3. Data flow and failure impact

The library is packaged into each service at build time. A breaking change can break multiple service builds or create incompatible event contracts after independent deployments. Version changes must therefore be reviewed as cross-service changes.

#### 4. Technologies, advantages and limitations

Maven module and Java classes. Reuse reduces duplication but an oversized common module creates temporal coupling and undermines independent service ownership.

#### 5. Scalability and performance

No independent runtime scaling. Keep it lightweight, avoid heavy static initialization and avoid placing business workflows in shared code.

#### 6. Security and reliability

Review dependencies, avoid secrets/configuration in the library, scan its transitive dependencies and version contracts deliberately.

---

## 9. Data architecture and consistency

### 9.1 Database-per-service principle

Each service owns its data. The deployment guide provisions a PostgreSQL server and bootstraps separate service database roles. Services should not query another service's tables directly.

| Service | Data ownership |
|---|---|
| Payment Orchestrator | Payment state, idempotency-related durable records, outbox |
| Fraud Screening | Fraud decisions and outbox |
| Account Ledger | Accounts, balances, ledger entries, transfer identity |
| API Gateway | No system-of-record payment data; Redis is used for rate limiting |

A shared PostgreSQL server does not mean a shared logical data model. Separate credentials, database/schema permissions and service-level ownership preserve boundaries.

### 9.2 Transactional Outbox

The dual-write problem occurs when a service commits a database update but fails before publishing the corresponding message.

**Unsafe approach:**
1. Commit payment row.
2. Publish event.
3. Process crashes between these steps.
4. Payment exists but no event is published.

**Outbox approach:**
1. Begin database transaction.
2. Write payment state.
3. Write outbox row.
4. Commit both atomically.
5. Background relay publishes unsent outbox rows.
6. Mark published after successful broker operation.

```mermaid
flowchart LR
    App[Application Service]
    DB[(Single DB transaction)]
    Payment[Payment row]
    Outbox[Outbox row]
    Relay[Outbox Relay]
    Broker[Service Bus]
    Consumer[Consumer]

    App --> DB
    DB --> Payment
    DB --> Outbox
    Outbox --> Relay --> Broker --> Consumer
```

The outbox provides durable publication intent, not magical exactly-once delivery. A relay can publish and crash before recording success; therefore consumers must be idempotent.

### 9.3 Idempotency

Idempotency ensures that retrying a command with the same business identity does not repeat its side effect.

Use:
- Client-provided `Idempotency-Key`.
- Durable uniqueness constraint in PostgreSQL.
- Redis as a low-latency coordination/cache layer where configured.
- Re-check after acquiring transfer locks.
- Stable message/event identity for consumers.
- Same payment ID for settlement and reversal identity.

The durable database constraint is the final correctness guard. Redis expiry, eviction or failover must not allow a second financial posting.

### 9.4 Saga orchestration

The Payment Orchestrator coordinates the lifecycle:
- Initiate payment.
- Request fraud decision asynchronously.
- Request ledger settlement when approved.
- Record final state.
- Compensate with reversal when business workflow requires it.

A Saga is not a distributed ACID transaction. It provides local transactions plus messages/commands and compensating actions. Compensation is a new business operation, not a rollback of history.

---

## 10. API design

All APIs are under `/api/v1`.

### 10.1 Account Ledger APIs

| Method | Endpoint | Purpose | Important outcomes |
|---|---|---|---|
| POST | `/accounts` | Create account | 201; 409 duplicate IBAN |
| GET | `/accounts/{iban}` | Get balance and version | 200 / 404 |
| POST | `/accounts/{iban}/deposits` | Deposit funds | Conflict on version collision |
| PATCH | `/accounts/{iban}/status` | Change ACTIVE/BLOCKED/CLOSED | Validation/conflict errors |
| GET | `/accounts/{iban}/entries` | Paginated statement | 200 |
| POST | `/transfers` | Internal settlement transfer | Idempotent by payment ID |
| POST | `/transfers/{paymentId}/reversal` | Internal compensation | Idempotent reversal |
| GET | `/transfers/{paymentId}` | Internal transfer lookup | 200 / 404 |

### 10.2 Payment Orchestrator APIs

| Method | Endpoint | Purpose |
|---|---|---|
| POST | `/payments` | Initiate payment; requires idempotency key |
| GET | `/payments/{paymentId}` | Retrieve payment status |

### 10.3 Gateway public surface

Public routes:
- `/api/v1/accounts/**`
- `/api/v1/payments/**`

Internal routes such as direct ledger transfer endpoints and fraud service endpoints are not part of the public API surface.

### 10.4 Authorization model

| Request | Required scope/role |
|---|---|
| POST `/api/v1/payments` | `payments:write` |
| GET `/api/v1/payments/**` | `payments:read` |
| GET `/api/v1/accounts/**` | `accounts:read` |
| Other account write routes | `accounts:write` |
| Protected operational actuator endpoints | `OPS` role |

The Entra ID app registration should expose these scopes and the OPS app role. Configure the Application ID URI to match the JWT audience expected by the gateway.

### 10.5 HTTP semantics

- `201 Created` for a newly created resource where appropriate.
- `200 OK` for successful retrieval and documented idempotent replay.
- `400 Bad Request` for invalid request shape/validation.
- `401 Unauthorized` for missing/invalid authentication.
- `403 Forbidden` for insufficient scope/role.
- `404 Not Found` for unknown resource.
- `409 Conflict` for duplicate identity or concurrency conflict.
- `429 Too Many Requests` for rate limiting.
- `503 Service Unavailable` for transient dependency/circuit-breaker failure.

Use RFC 7807 problem details consistently and include a correlation identifier.

---

## 11. Java design patterns

The following table distinguishes patterns supported by the architecture from patterns that should only be claimed after verifying the relevant classes.

| Pattern | Where it fits in this project | Why it is useful | Verification |
|---|---|---|---|
| Dependency Injection / IoC | Spring-managed controllers, services, repositories and clients | Reduces concrete coupling and improves testability | Confirm constructor injection and bean configuration |
| Repository | Spring Data JPA repositories | Isolates persistence access | Present through JPA repository layer |
| Service Layer | Application/business services | Encapsulates use cases and transaction boundaries | Inspect service classes |
| DTO / Data Mapper | API request/response models | Separates external contract from entities | DTO records are documented |
| Builder | Complex immutable request/event construction | Readable construction of objects | Claim only if builder APIs/classes exist |
| Strategy | Pluggable fraud rule evaluation | Add rules without large conditional blocks | Claim only if rules implement interchangeable strategy interface |
| Template Method | Shared algorithm with overridable steps | Reuse algorithm skeleton | Not established by README; verify before claiming |
| Factory | Creation of event/decision variants | Centralizes object creation | Claim only if a factory is present |
| Adapter | REST, Redis and Service Bus integration boundaries | Keeps infrastructure details behind ports/adapters | Architectural fit; verify implementation |
| Facade | A service exposing a simplified use-case API | Hides internal orchestration complexity | May be represented by application services; verify |
| Exception hierarchy | Sealed `LedgerException` and global exception mapping | Typed domain failures and exhaustive handling | Explicitly documented in repository |

### 11.1 Patterns that can be discussed confidently

**Repository pattern:** service code uses repository abstractions rather than embedding SQL in controllers. Spring Data JPA provides implementation infrastructure.

**Service Layer pattern:** use cases such as account deposit, transfer and payment initiation belong in service/application classes. Transaction boundaries belong around business operations, not around arbitrary controller code.

**DTO pattern:** records are used for DTOs, avoiding direct exposure of database entities as public API contracts.

**Dependency Injection:** Spring manages service dependencies, enabling substitution of test doubles and infrastructure adapters.

**Typed exception hierarchy:** the ledger's sealed exception hierarchy and exhaustive pattern-matching switch are used to map known business failures consistently.

### 11.2 Patterns to verify before claiming

- **Strategy:** only claim if fraud rules are separate interchangeable implementations selected by context.
- **Factory:** only claim if a dedicated factory constructs domain/event variants.
- **Builder:** only claim if actual builders are used; Lombok `@Builder` or manual builders should be visible.
- **Adapter / Hexagonal architecture:** describe as an architectural style only if ports/adapters are explicit in the source packages.

---

## 12. Microservices design patterns

| Pattern | Project application | Main benefit | Important caveat |
|---|---|---|---|
| API Gateway | Gateway routes and protects public APIs | Central policy enforcement | Gateway must be highly available |
| Database per Service | Service-owned DB roles/data | Independent ownership | Cross-service joins require APIs/events |
| Saga Orchestration | Payment Orchestrator coordinates steps | Distributed workflow and compensation | Eventual consistency |
| Transactional Outbox | Payment/fraud state and outbox commit together | Avoids lost event intent | Relay can duplicate publication |
| Idempotent Consumer | Duplicate message protection | Prevents repeated side effects | Requires durable identity and atomic processing |
| Circuit Breaker | Gateway downstream resilience | Stops repeated calls to unhealthy dependency | Fallback must not fake business success |
| Retry | Safe transient GET retries | Recovers transient failures | Never blindly retry non-idempotent writes |
| Rate Limiter | Redis token bucket | Protects capacity and fairness | Define behavior when Redis is down |
| Service Discovery | Kubernetes Services and DNS | Stable service addressing | DNS and readiness still matter |
| Health Check | Actuator liveness/readiness | Kubernetes lifecycle integration | Liveness should not fail on every downstream outage |
| Bulkhead | Resource/concurrency isolation | Limits failure blast radius | Explicit pools/limits must exist to claim implementation |
| CQRS | Read/query vs command separation | Independent read optimization | Not a full CQRS implementation unless separate models/stores exist |
| Event Sourcing | Append-only ledger entries | Audit history | Ledger entries alone do not mean full event sourcing |
| Strangler Fig | Incremental replacement of legacy systems | Safer migration | Not a current project feature |
| Sidecar | Telemetry/security helper container | Cross-cutting runtime support | Do not claim unless sidecars are deployed |

### 12.1 Important interview distinctions

- **Outbox vs Saga:** Outbox solves reliable publication from one local transaction. Saga coordinates multiple local transactions across services.
- **Saga vs 2PC:** Saga uses local commits and compensations; two-phase commit coordinates a distributed atomic commit and has different availability/locking trade-offs.
- **At-least-once vs exactly-once:** message brokers and consumers can redeliver. Design for idempotency instead of assuming exactly-once end-to-end execution.
- **Circuit breaker vs retry:** retry repeats a potentially transient operation; circuit breaker stops calls to a dependency that is failing.
- **Ledger vs event sourcing:** an append-only accounting ledger is auditable financial data. Event sourcing requires the event log to be the authoritative source from which state is reconstructed.

---

## 13. Security, reliability and compliance

### 13.1 Identity and access

- Microsoft Entra ID issues JWT access tokens.
- Gateway validates issuer, audience, signature and expiry using JWKS.
- Scope claims authorize account and payment operations.
- OPS app role protects operational endpoints.
- Workload identity federates Kubernetes service accounts to Azure managed identities.
- Each service has its own managed identity and Key Vault.
- Service Bus access uses Azure RBAC sender/receiver roles rather than shared SAS credentials in the documented design.

### 13.2 Secrets management

| Configuration | Storage |
|---|---|
| PostgreSQL username/password | Service-specific Key Vault |
| Redis password/key | Service-specific Key Vault |
| Service Bus authentication | Managed/workload identity |
| Key Vault authentication | Managed/workload identity |
| Non-secret endpoints | Kubernetes ConfigMap / environment variables |
| JWT issuer, audience and JWKS URL | Non-secret environment configuration |
| Application Insights connection string | Configuration map in the documented deployment design; restrict access and rotate if exposed |

Never commit real secrets to Git. Use Azure DevOps secret variables only for bootstrap values that the pipeline must supply, and prefer workload identity federation over long-lived service-principal secrets.

### 13.3 Kubernetes security

The repository documents:
- Default-deny NetworkPolicies.
- Restricted pod security.
- Non-root containers.
- Read-only filesystem.
- Dropped Linux capabilities.
- Per-service service accounts and workload identity.
- Internal ClusterIP services.
- Public traffic entering through ingress to gateway only.

NetworkPolicies restrict network reachability; they do not replace cryptographic service-to-service authentication. The deployment guide lists mTLS or client-credential tokens as a hardening backlog item.

### 13.4 Reliability controls

- Outbox and idempotent consumers.
- Database unique/check constraints.
- Optimistic and pessimistic locking.
- Deterministic lock ordering.
- Lock timeout.
- Circuit breaker and safe GET retries.
- Kubernetes liveness/readiness probes.
- HPA and PodDisruptionBudget.
- Rollout status verification and rollback.
- Dead-letter monitoring and replay runbook (operational process to be defined).

### 13.5 Compliance considerations

The platform handles payment identifiers and financial records. A real bank deployment needs controls mapped to applicable obligations, including:
- GDPR data minimization, lawful processing, retention and data subject rights where applicable.
- PCI DSS only if cardholder data enters scope; SEPA account transfers alone do not automatically make a system PCI DSS in scope.
- PSD2 / payment-services obligations where applicable to the institution and service.
- DORA operational resilience obligations where applicable.
- SEPA scheme/EPC rulebook and instant-payment requirements relevant to the institution.
- Bank-specific AML, sanctions, audit, records-retention and operational-risk requirements.

This repository is not evidence of formal regulatory certification.

---

## 14. Observability and operational excellence

### 14.1 Metrics

Micrometer metrics include:
- `outbox.pending`
- `outbox.published`
- `outbox.publish.failures`
- `fraud.decisions{decision}`

Expose Prometheus-compatible metrics at `/actuator/prometheus`.

Additional recommended metrics:
- HTTP request count, latency and status code.
- JVM heap, GC pause, thread count and virtual-thread activity.
- Hikari connection pool active/idle/pending.
- PostgreSQL lock waits and slow query count.
- Redis latency and connection errors.
- Service Bus active/dead-letter message count and oldest message age.
- Payment state counts and time spent in PENDING.
- Transfer conflict, duplicate and reversal rates.

### 14.2 Health checks

- `/actuator/health/liveness`
- `/actuator/health/readiness`

Liveness answers whether the process should be restarted. Readiness answers whether it should receive traffic. Do not make liveness depend on every downstream service; a temporary database outage should not create a restart storm.

### 14.3 Distributed tracing

Local:
- Micrometer Tracing bridge to OpenTelemetry.
- OTLP export to Jaeger.
- Jaeger UI on `http://localhost:16686`.
- Logs include application, trace ID, span ID and correlation ID.

Azure:
- Application Insights Java agent.
- HTTP, JDBC, Redis, Service Bus and Micrometer instrumentation.
- W3C `traceparent` propagation.
- Azure profile disables duplicate Spring OTLP export as documented.

### 14.4 Correlation across asynchronous messaging

The gateway creates/validates `X-Correlation-ID`. The value is persisted in the outbox row, sent as Service Bus `CorrelationId`, restored by the consumer into logging MDC, and forwarded to ledger REST calls.

This makes it possible to trace one payment across:
- Initial HTTP request.
- Payment database transaction.
- Outbox relay.
- Service Bus topic/subscription.
- Fraud decision.
- Ledger settlement.
- Final payment state.

### 14.5 Suggested alert conditions

| Alert | Suggested trigger |
|---|---|
| Payment backlog | PENDING count/age exceeds agreed SLO |
| Outbox stalled | Oldest unpublished event older than 60 seconds |
| Dead-letter growth | Any sustained increase or messages above threshold |
| Ledger lock contention | Lock timeout/deadlock rate rises above baseline |
| API availability | 5xx rate or synthetic health check breaches SLO |
| Redis dependency | Elevated latency, connection failures or failover |
| Database capacity | CPU, storage, connection saturation or replication lag |
| Security | Repeated 401/403 spikes, unusual rate-limit patterns |
| Pod health | CrashLoopBackOff, restart spikes or failed readiness |

---

## 15. Local development setup

### 15.1 Prerequisites

- Git
- JDK 21
- Maven (or use the Maven Wrapper if added)
- Docker Desktop with Docker Compose
- curl or Postman
- Optional: Python for the documented token/demo scripts

Verify:

```bash
java -version
mvn -version
docker version
docker compose version
```

### 15.2 Start PostgreSQL and Redis

From repository root:

```bash
docker compose up -d
docker compose ps
```

### 15.3 Build all Maven modules

```bash
mvn -B -ntp clean verify
```

For a faster package build without running tests:

```bash
mvn -B -ntp -DskipTests install
```

Do not use `-DskipTests` as the CI quality gate.

### 15.4 Start the ledger service

```bash
cd account-ledger-service
SPRING_PROFILES_ACTIVE=local mvn spring-boot:run
```

Documented endpoints:
- Swagger UI: `http://localhost:8081/swagger-ui.html`
- Health: `http://localhost:8081/actuator/health`

The local profile seeds three demo accounts according to the repository README.

### 15.5 Start the full event-driven workflow

From repository root, start local Service Bus emulator profile:

```bash
docker compose --profile servicebus up -d
mvn -q -DskipTests install
```

Start services in separate terminals:

```bash
cd account-ledger-service
SPRING_PROFILES_ACTIVE=local mvn spring-boot:run
```

```bash
cd fraud-screening-service
SPRING_PROFILES_ACTIVE=local mvn spring-boot:run
```

```bash
cd payment-orchestrator-service
mvn spring-boot:run
```

### 15.6 Start the API Gateway

```bash
cd api-gateway
SPRING_PROFILES_ACTIVE=local mvn spring-boot:run
```

The gateway listens on port 8080. The local-only `/dev/token` endpoint is available under the local profile; never enable this endpoint in a production profile.

### 15.7 Submit a sample payment

```bash
curl -i -X POST http://localhost:8082/api/v1/payments \
  -H "Content-Type: application/json" \
  -H "Idempotency-Key: demo-1" \
  -d '{
    "debtorIban": "NL91ABNA0417164300",
    "creditorIban": "DE89370400440532013000",
    "amount": "125.00",
    "reference": "demo"
  }'
```

Then query:

```bash
curl -i http://localhost:8082/api/v1/payments/{paymentId}
```

Expected demonstration outcomes:
- A normal payment such as `125.00` can proceed through fraud approval and ledger settlement if the demo accounts and services are configured correctly.
- Amount `10000.01` is documented as a `HIGH_VALUE` rejection.
- Creditor IBAN `NL02ABNA0123456789` is documented as a `SANCTIONED_IBAN` rejection.

Use the gateway and a local token when testing gateway authorization. Direct service ports are for local development and are not the production public surface.

### 15.8 Local observability

```bash
docker compose --profile observability up -d
```

Jaeger UI:

```text
http://localhost:16686
```

### 15.9 Stop local infrastructure

```bash
docker compose down
```

Use `docker compose down -v` only when you intentionally want to remove local database volumes and demo data.

---

## 16. Testing strategy

### 16.1 Test levels

| Test level | Tools | What it validates |
|---|---|---|
| Unit | JUnit 5, Mockito | Domain rules, state transitions, mapping |
| Integration | Testcontainers | Real PostgreSQL/Redis or broker integration where configured |
| API | Postman / curl | HTTP contract, status codes and authorization |
| Contract | Schema/event validation tests | Compatibility between event producer and consumer |
| Concurrency | Multi-threaded integration tests | Idempotency, locking and race conditions |
| Resilience | Fault injection / dependency interruption | Outbox recovery, retries and circuit breaker |
| Load | `tests/load` assets | Throughput, latency, saturation and scaling |
| Deployment smoke | `scripts/smoke-test.sh` and pipeline | Readiness and expected unauthenticated denial |

### 16.2 Maven commands

Unit tests:

```bash
mvn test
```

Full verification, including Failsafe integration tests and JaCoCo:

```bash
mvn verify
```

Testcontainers integration tests require Docker.

### 16.3 Essential banking test cases

1. Duplicate IBAN creation returns conflict.
2. Two concurrent deposits do not silently overwrite one another.
3. Concurrent opposite-direction transfers do not deadlock indefinitely.
4. Transfer cannot make an account balance negative.
5. Same idempotency key does not create two payments.
6. Same event delivered twice does not create two fraud decisions or settlements.
7. Outbox event eventually publishes after broker recovery.
8. Fraud rejection never calls ledger settlement.
9. Approved payment updates to COMPLETED only after successful ledger result.
10. Reversal appends compensating entries and is idempotent.
11. Invalid JWT returns 401.
12. Valid JWT without required scope returns 403.
13. Rate-limit threshold returns 429.
14. Circuit breaker returns controlled 503 when downstream is unavailable.
15. Readiness/liveness endpoints behave correctly during dependency failures.
16. Logs and errors do not reveal full IBANs, tokens or credentials.

### 16.4 Quality gates

- Unit and integration tests pass.
- JaCoCo report is published.
- SonarQube quality gate passes when enabled.
- Trivy filesystem scan blocks fixable HIGH/CRITICAL vulnerabilities and committed secrets according to pipeline configuration.
- Trivy image scan blocks fixable HIGH/CRITICAL image vulnerabilities.
- Kubernetes configuration scan currently reports without blocking; tune and enforce after reviewing findings.

---

## 17. Azure cloud architecture

The repository's Bicep deployment is organized into shared registry resources and per-environment resources.

### 17.1 Azure services

| Azure service | Project usage | Why |
|---|---|---|
| Azure Kubernetes Service (AKS) | Hosts four Spring Boot containers | Managed Kubernetes control plane and workload orchestration |
| Azure Container Registry (ACR) | Stores service images | Private image registry integrated with AKS |
| Azure Database for PostgreSQL – Flexible Server | Durable relational persistence | Managed PostgreSQL |
| Azure Cache for Redis | Rate limit/idempotency support | Low-latency in-memory data |
| Azure Service Bus | Payment and fraud topics/subscriptions | Durable asynchronous messaging |
| Azure Key Vault | DB/cache secrets | Centralized secret management |
| Microsoft Entra ID | User/application identity and JWT issuer | OAuth2/OIDC identity |
| Azure Monitor / Log Analytics | Cluster/platform logs and metrics | Operational visibility |
| Application Insights | Application traces and telemetry | APM and distributed tracing |
| Azure DevOps | CI/CD pipeline | Automated build, security checks and deployments |
| Azure Bicep | Infrastructure as code | Repeatable environment provisioning |

### 17.2 Resource topology

The documented Bicep templates provision:
- Shared ACR using `infra/registry.bicep`.
- Per-environment Log Analytics workspace and Application Insights.
- Azure Service Bus namespace and messaging entities.
- PostgreSQL Flexible Server.
- Azure Cache for Redis.
- AKS cluster and node pool.
- Four service-specific managed identities / federated credentials.
- Four service-specific Key Vaults and least-privilege role assignments.

The `infra/main.bicep` template has configurable PostgreSQL SKU, Redis capacity, AKS node VM size, node minimum/maximum and availability zones.

### 17.3 Environment strategy

Recommended environment separation:

| Environment | Purpose | Deployment control |
|---|---|---|
| Development | Integration and developer validation | Automatic from main/release branches |
| Production | Controlled release | Main branch, what-if and manual approval |

Use separate resource groups, Key Vaults, database credentials, identities, Entra configuration and monitoring per environment. Do not share development credentials with production.

### 17.4 Azure network and identity flow

- Ingress exposes HTTPS and routes only to the gateway.
- Internal microservices use ClusterIP services.
- NetworkPolicies implement default deny and allow only documented service paths.
- Each pod's Kubernetes ServiceAccount is federated to its own Azure managed identity.
- Each service reads its own secrets from its Key Vault.
- Service Bus sender/receiver permissions are scoped to required topics.
- ACR is used for image pulls.
- PostgreSQL, Redis and other PaaS services use TLS and configured identity/key/firewall controls.

**Current documented hardening gap:** the deployment guide says private networking/private endpoints, PostgreSQL Entra-only authentication, Service Bus Premium zone redundancy, mTLS/client-credential service authentication, Defender for Containers, image signing and admission controls are backlog items. Do not describe these as already enabled.

---

## 18. Deploying the platform to Azure – step by step

This section follows the repository's `docs/deployment.md`, `infra/`, `k8s/`, `azure-pipelines.yml` and `pipelines/deploy-stage.yml`.

### Step 1 – Prepare Azure prerequisites

You need:
- An Azure subscription.
- Permission to create resource groups and deploy resources.
- Permission to create role assignments for managed identities.
- Azure CLI installed and authenticated.
- An Azure DevOps organization/project.
- A SonarQube endpoint if the Sonar stage is enabled.
- A globally unique lowercase ACR name.
- A DNS name and TLS certificate for ingress.

Choose an Azure region based on business residency, service availability, latency and disaster-recovery requirements. The repository deployment example uses `westeurope`; this is a sample, not a mandatory region.

### Step 2 – Create the shared container registry

Authenticate:

```bash
az login
az account set --subscription "<subscription-id>"
```

Create the shared resource group and deploy registry Bicep:

```bash
az group create \
  --name rg-sepa-shared \
  --location westeurope

az deployment group create \
  --resource-group rg-sepa-shared \
  --template-file infra/registry.bicep \
  --parameters acrName=<globally-unique-acr-name>
```

The registry is shared by environment deployments. The pipeline builds four images and pushes them with an immutable build ID tag.

### Step 3 – Create Azure DevOps service connection

In Azure DevOps:

1. Open **Project settings**.
2. Select **Service connections**.
3. Create an Azure Resource Manager service connection.
4. Prefer workload identity federation instead of a long-lived client secret.
5. Name it exactly as the pipeline variable `azureServiceConnection`.
6. Grant the principal the required resource deployment permissions.

The deployment guide specifies Contributor and User Access Administrator at the required scope because Bicep creates role assignments. After registry creation, grant the pipeline identity `AcrPush` on ACR. Follow least privilege and scope permissions to the smallest practical resource group/subscription boundary.

### Step 4 – Configure SonarQube service connection

1. Create the SonarQube service connection.
2. Name it as `sonarServiceConnection`.
3. Configure the project key used by the pipeline (`sepa-platform`).
4. Ensure the quality gate is configured.
5. If SonarQube is not available, the pipeline parameter `enableSonar` can be set to false, but code-quality checks should remain part of the engineering process.

### Step 5 – Create Azure DevOps variable group

Navigate to **Pipelines → Library → Variable groups** and create:

```text
sepa-platform
```

Populate the variables:

| Variable | Example / purpose | Secret? |
|---|---|---|
| `azureServiceConnection` | Azure RM service connection name | No |
| `sonarServiceConnection` | SonarQube connection name | No |
| `acrName` | Globally unique lowercase registry name | No |
| `acrResourceGroup` | `rg-sepa-shared` | No |
| `location` | `westeurope` | No |
| `resourceGroupDev` | `rg-sepa-dev` | No |
| `resourceGroupProd` | `rg-sepa-prod` | No |
| `postgresAdminPasswordDev` | Strong development bootstrap password | **Yes** |
| `postgresAdminPasswordProd` | Strong production bootstrap password | **Yes** |
| `entraTenantId` | Entra tenant GUID | No |
| `jwtAudience` | Example `api://sepa-platform` | No |

Use a strong generated password of at least the documented length and comply with Azure PostgreSQL password policy. Do not put actual secret values in README, source control, screenshots or logs.

### Step 6 – Create Azure DevOps environments and approval

Create:
- `sepa-dev`
- `sepa-prod`

Open the `sepa-prod` environment and configure **Approvals and checks**. Add the required production approver group and any business-hour/change-management checks.

### Step 7 – Configure Microsoft Entra ID app registration

Create an app registration for the API.

Expose delegated/application scopes as appropriate for the client model:
- `accounts:read`
- `accounts:write`
- `payments:read`
- `payments:write`

Create the `OPS` app role for operational access.

Set the Application ID URI to the same value as `jwtAudience`, for example:

```text
api://sepa-platform
```

Configure client applications to request the correct audience and scopes. The gateway obtains signing keys from the tenant's JWKS endpoint and validates issuer/audience.

### Step 8 – Configure DNS and TLS

- Configure DNS records for the ingress hosts in `k8s/overlays/dev` and `k8s/overlays/prod`.
- Obtain a valid certificate from the organization's approved certificate authority.
- Create the Kubernetes TLS secret named `sepa-api-tls` in namespace `sepa`, or use the organization's cert-manager/Key Vault certificate integration.
- Verify certificate chain, expiry, hostname and TLS policy.
- Do not expose service ports directly to the internet.

### Step 9 – Review Bicep parameters

Review:
- `infra/main.bicep`
- `infra/main.dev.parameters.json`
- `infra/main.prod.parameters.json`
- `infra/registry.bicep`
- `infra/modules/`

Confirm environment, region, SKU, HA settings, AKS node sizing, node range, availability zones, purge protection and naming conventions.

The current Bicep defaults are starting values, not production capacity recommendations. In particular, production PostgreSQL HA and Key Vault purge protection must be explicitly reviewed.

### Step 10 – Provision development infrastructure

Manual deployment example from the repository guide:

```bash
az group create \
  --name rg-sepa-dev \
  --location westeurope

az deployment group create \
  --resource-group rg-sepa-dev \
  --template-file infra/main.bicep \
  --parameters @infra/main.dev.parameters.json \
  --parameters postgresAdminPassword='<secure-value>' \
               acrName='<acr-name>' \
               acrResourceGroup='rg-sepa-shared'
```

Prefer passing secrets through a secure shell environment or deployment mechanism rather than shell history. The pipeline passes the secret as a protected environment variable.

The template provisions monitoring, messaging, data, AKS platform and service identity/Key Vault stacks.

### Step 11 – Bootstrap per-service database roles and Key Vault secrets

The deployment stage runs:

```bash
bash infra/scripts/bootstrap-db.sh
```

The script creates the service-specific database roles and publishes the corresponding credentials into the service-specific Key Vaults.

Verify:
- Ledger identity can read only ledger Key Vault secrets.
- Payment identity can read only payment Key Vault secrets.
- Fraud identity can read only fraud Key Vault secrets.
- Gateway identity can read only gateway Key Vault secrets.
- Service Bus roles are scoped to the required topic/subscription operations.

### Step 12 – Build Docker images

Build from repository root because the Dockerfiles use the root Maven project context:

```bash
docker build \
  -f api-gateway/Dockerfile \
  -t sepa/api-gateway:local .
```

Repeat for:
- `account-ledger-service`
- `payment-orchestrator-service`
- `fraud-screening-service`
- `api-gateway`

The Dockerfiles use multi-stage builds, Spring Boot layer extraction and a JRE-only non-root runtime with the Application Insights agent.

### Step 13 – Push images to ACR

```bash
az acr login --name <acr-name>

docker tag sepa/api-gateway:local \
  <acr-name>.azurecr.io/sepa/api-gateway:<tag>

docker push \
  <acr-name>.azurecr.io/sepa/api-gateway:<tag>
```

Repeat for each service. In CI/CD, use `$(Build.BuildId)` as the immutable image tag. Avoid `latest` for controlled releases.

### Step 14 – Deploy Kubernetes manifests

The pipeline:
1. Retrieves AKS credentials using `az aks get-credentials`.
2. Replaces service-account client ID placeholders with Bicep outputs.
3. Applies the namespace.
4. Creates/updates non-secret `sepa-config` ConfigMap.
5. Sets each service image to the ACR image and immutable tag.
6. Applies the environment overlay using Kustomize.

Manual commands for inspection:

```bash
az aks get-credentials \
  --resource-group rg-sepa-dev \
  --name <aks-name> \
  --overwrite-existing

kubectl get nodes
kubectl get namespaces
kubectl -n sepa get deployments
kubectl -n sepa get pods
kubectl -n sepa get services
kubectl -n sepa get networkpolicies
```

### Step 15 – Verify rollout and smoke tests

```bash
kubectl -n sepa rollout status deployment/api-gateway --timeout=420s
kubectl -n sepa rollout status deployment/payment-orchestrator-service --timeout=420s
kubectl -n sepa rollout status deployment/fraud-screening-service --timeout=420s
kubectl -n sepa rollout status deployment/account-ledger-service --timeout=420s
```

Check readiness:

```bash
kubectl -n sepa port-forward svc/api-gateway 18080:80
```

In another terminal:

```bash
curl -i http://localhost:18080/actuator/health/readiness
```

The pipeline also checks that an unauthenticated account request returns 401. Follow with authenticated API tests, payment workflow tests, metrics/traces checks and dead-letter/outbox checks.

### Step 16 – Deploy production

The production stage:
1. Runs only after successful development deployment.
2. Runs only for the main branch.
3. Executes Bicep `what-if`.
4. Requires the configured `sepa-prod` approval.
5. Provisions/updates production infrastructure.
6. Bootstraps production DB roles and secrets.
7. Deploys the same immutable image tag.
8. Waits for all rollouts.
9. Executes smoke tests.
10. Rolls back Kubernetes deployments on failure.

Use the same artifact that passed development validation. Do not rebuild different binaries for production.

### Step 17 – Post-deployment validation

- Confirm all pods are Ready and stable.
- Confirm ingress TLS and DNS.
- Verify JWT issuer/audience/scope behavior.
- Verify public routes and internal route denial.
- Run account inquiry and payment end-to-end smoke test.
- Verify fraud rejection path.
- Verify duplicate idempotency replay.
- Verify Application Insights traces.
- Verify outbox backlog and Service Bus dead-letter counts.
- Verify database backup, retention and restore procedures.
- Record release ID, image digests, approvals and test evidence.

---

## 19. Azure DevOps CI/CD pipeline

The root pipeline is `azure-pipelines.yml`; the reusable environment deployment is `pipelines/deploy-stage.yml`.

### 19.1 Pipeline flow

```mermaid
flowchart TD
    Commit[Commit / Pull Request]
    Build[Build stage: Maven verify]
    Tests[JUnit + Testcontainers + JaCoCo]
    Sonar[SonarQube analysis and quality gate]
    FS[Trivy filesystem scan]
    Package[Package stage: four Docker images]
    ImageScan[Trivy image scan]
    ACR[Push immutable images to ACR]
    Dev[Bicep + DB roles + Kustomize deploy to DEV]
    Smoke[Rollout verification and smoke tests]
    WhatIf[PROD Bicep what-if]
    Approval[Manual production approval]
    Prod[Deploy same image tag to PROD]
    Rollback[Rollback Kubernetes deployments]

    Commit --> Build --> Tests --> Sonar --> FS --> Package --> ImageScan --> ACR --> Dev --> Smoke
    Smoke --> WhatIf --> Approval --> Prod
    Dev -. failure .-> Rollback
    Prod -. failure .-> Rollback
```

### 19.2 Stage 1 – Build and verify

- Trigger: `main` and `release/*`; pull requests target `main`.
- Documentation-only paths are excluded from CI triggers.
- Uses Ubuntu hosted agent and JDK 21.
- Caches Maven repository.
- Runs `mvn verify`.
- Runs unit tests, Failsafe integration tests and JaCoCo reporting.
- Publishes JUnit and code coverage results.
- Runs SonarQube analysis and quality gate when enabled.
- Runs Trivy filesystem scan for vulnerabilities and secrets.
- Publishes Kubernetes and infrastructure artifacts for later stages.

### 19.3 Stage 2 – Package and publish

- Ensures shared ACR exists by deploying `infra/registry.bicep`.
- Builds four images in parallel (maximum parallelism 4).
- Uses immutable `Build.BuildId` image tags.
- Adds VCS reference and build date labels/arguments.
- Runs Trivy image scan.
- Pushes images only when scan succeeds.
- Pull requests do not push images.

### 19.4 Stage 3 – Deploy development

Runs for main and release branches after package stage.

1. Deploys environment Bicep.
2. Retrieves infrastructure outputs.
3. Creates per-service DB roles and Key Vault secrets.
4. Retrieves AKS credentials.
5. Binds Kubernetes ServiceAccounts to managed identities.
6. Applies non-secret configuration.
7. Rewrites image references to ACR plus build ID.
8. Applies Kustomize overlay.
9. Waits for deployments.
10. Runs readiness and unauthorized-access smoke checks.
11. Runs rollback commands if deployment fails.

### 19.5 Stage 4 – Deploy production

Runs only from main after successful development deployment.

- Executes Bicep what-if.
- Requires manual approval via `sepa-prod`.
- Uses production variable values and resource group.
- Deploys the same immutable image tag.
- Verifies rollout and smoke tests.
- Rolls back Kubernetes deployments on failure.

### 19.6 Why immutable image tags matter

If `latest` is used, the same tag can point to different binaries over time. Immutable build IDs provide:
- Traceability from deployment to source commit.
- Repeatable rollback.
- Promotion of the same tested artifact from dev to prod.
- Easier incident investigation and audit evidence.

### 19.7 Pipeline security recommendations

- Use workload identity federation for Azure service connection.
- Restrict pipeline permissions and branch policies.
- Protect variable groups and production environments.
- Keep production approval separate from code authorship where required.
- Pin third-party tools/actions/tasks and review upgrades.
- Generate SBOM and sign images as future hardening.
- Enforce image provenance and admission policies.
- Avoid echoing secret variables.
- Retain pipeline logs and release evidence according to policy.

---

## 20. Scaling, performance and capacity planning

### 20.1 Horizontal scaling

Kubernetes HPA is configured in the repository manifests. A reasonable scaling model:

| Service | Scaling signal | Important constraint |
|---|---|---|
| Gateway | CPU, request rate, concurrency | Redis and downstream capacity |
| Payment Orchestrator | CPU, request rate, outbox backlog | PostgreSQL connections and Service Bus |
| Fraud Screening | Subscription backlog, oldest message age, CPU | Consumer concurrency and DB writes |
| Account Ledger | CPU, request rate, queueing/latency | PostgreSQL write locks and hot accounts |

### 20.2 Database connection sizing

Do not set a large connection pool independently on every replica. Approximate maximum potential connections:

```text
maximum DB connections
  = service replica count
  × pool maximum per replica
  + migration/admin/monitoring connections
```

Keep the total below the PostgreSQL server limit with operational headroom.

### 20.3 Performance testing method

1. Establish a baseline with one replica.
2. Generate realistic payment/account traffic.
3. Test normal and burst traffic.
4. Include duplicate payment retries.
5. Include hot-account contention.
6. Pause Service Bus and observe outbox backlog.
7. Stop fraud consumer and observe payment pending age.
8. Stop ledger and observe circuit breaker and retry behavior.
9. Restore dependencies and measure recovery time.
10. Increase replicas and compare throughput, p95/p99 and cost.

Report p50/p95/p99, throughput, error rate, saturation and recovery time. A throughput number without payload, topology, data volume and error rate is not a meaningful performance claim.

---

## 21. Failure scenarios and recovery

| Failure | Expected safe behavior | Recovery / operator action |
|---|---|---|
| Client loses response after payment commit | Same idempotency key returns existing payment | Client retries same key |
| Service Bus unavailable | Outbox rows remain pending | Restore broker; monitor relay drain |
| Duplicate Service Bus event | Consumer does not repeat business effect | Monitor duplicate counters |
| Fraud service unavailable | Payment remains pending; event backlog grows | Restore consumers; inspect DLQ |
| Ledger database unavailable | Transfer does not commit; payment not completed | Restore DB; retry same payment identity safely |
| Account lock timeout | Controlled failure; no partial transfer | Retry with bounded backoff and same identity |
| Gateway downstream outage | Circuit breaker returns controlled 503 | Restore dependency; verify breaker closes |
| Redis unavailable | Explicit fail policy required; durable DB guards remain | Restore Redis and verify rate-limit/idempotency behavior |
| Pod crashes | Kubernetes restarts/replaces pod | Inspect logs, probes and deployment history |
| Bad release | Rollout fails or smoke test fails | `kubectl rollout undo` and investigate |
| Key Vault access denied | Service cannot load required secret | Validate federated identity and RBAC |
| Invalid JWT | Gateway returns 401 | Verify issuer, audience, token and JWKS |

### 21.1 Recovery principles

- Never mark a payment completed before ledger settlement succeeds.
- Never manually delete a pending payment to clear backlog.
- Reconcile payment state against ledger transfer identity before replaying.
- Replay dead-letter messages only after identifying root cause and confirming idempotency.
- Preserve audit history and operator actions.
- Use a documented runbook and approval process for financial corrections.

---

## 22. Architecture trade-offs and limitations

| Decision | Advantage | Trade-off / limitation |
|---|---|---|
| Async fraud screening | Faster acceptance and service decoupling | Payment is eventually consistent |
| Saga orchestration | Explicit workflow and compensation | More states, retries and reconciliation |
| Outbox | Reliable event intent | Polling/relay overhead and duplicate publication |
| Redis idempotency acceleration | Low latency | Redis cannot be the only correctness boundary |
| PostgreSQL | Strong relational transactions and constraints | Write scaling and hot-row contention |
| Pessimistic locking for transfer | Protects concurrent balance updates | Lock waits reduce throughput |
| Optimistic locking for deposits/status | Efficient low-contention writes | Conflicts need safe handling |
| API Gateway JWT validation | Centralized public security | Internal service trust boundary must be protected |
| AKS | Flexible container orchestration | Cluster operations and cost |
| Shared PostgreSQL server with service roles | Lower infrastructure footprint | Noisy-neighbor risk; production isolation may require separate servers |
| Service Bus | Durable broker and topic/subscription model | Broker configuration, DLQ and operational cost |
| One region | Simpler initial deployment | Regional outage and DR limitations |

### 22.1 Known hardening backlog documented in the repository

- Private networking / private endpoints for PostgreSQL, Key Vault, Redis and ACR.
- Service Bus Premium with private endpoints and zone redundancy.
- mTLS or client-credentials authentication for service-to-service calls.
- Passwordless PostgreSQL with Entra ID authentication.
- Defender for Containers.
- Azure Policy for AKS.
- Image signing, admission control and SBOM publication.
- Review Azure Cache for Redis migration path to Azure Managed Redis.

These are roadmap items, not claims of current implementation.

---

## 23. Suggested production hardening

Prioritize improvements in this order:

### Priority 1 – Financial correctness and operations
- Automated reconciliation between payment state and ledger entries.
- Explicit retry policy and dead-letter replay runbook.
- Durable idempotency retention policy.
- Payment state transition audit history.
- Backup/restore and disaster-recovery exercises.
- Concurrency and failure-injection test suite.

### Priority 2 – Security
- Private endpoints and VNet integration.
- mTLS or workload-identity-based service-to-service authentication.
- Entra ID PostgreSQL authentication where supported and operationally appropriate.
- Key Vault purge protection and soft-delete validation.
- Defender for Cloud/Containers and Azure Policy.
- Image signing, SBOM and admission policy.
- Centralized security audit logs and retention.

### Priority 3 – Resilience and scale
- Multi-zone AKS and database HA.
- Service Bus Premium/zone redundancy as required.
- Tested regional DR and recovery objectives.
- HPA based on queue depth/oldest message age for event consumers.
- Connection-pool and database saturation tuning.
- Rate-limit policy for Redis outage.
- Explicit timeout budgets and retry budgets across all service calls.

### Priority 4 – Engineering maturity
- Contract tests for event schema evolution.
- API versioning and compatibility policy.
- Architecture decision records (ADRs).
- SBOM and dependency update automation.
- SLO dashboards and error budgets.
- Load-test baselines committed with reproducible environment details.

---

## 24. Interview discussion guide

### 24.1 Two-minute architecture explanation

"I designed a SEPA instant payment platform using Java 21 and Spring Boot microservices. It has four deployable services: an API Gateway, Payment Orchestrator, Fraud Screening Service and Account Ledger Service.

The gateway validates Entra ID JWT tokens, enforces scopes and Redis token-bucket rate limits, and routes only the public account and payment APIs. The payment orchestrator owns the payment lifecycle. It persists a PENDING payment and an outbox event in one PostgreSQL transaction. An outbox relay publishes the event to Azure Service Bus.

The fraud service consumes the event, evaluates rules, persists the decision and publishes a decision event through its own outbox. The orchestrator consumes the decision and, when approved, calls the ledger service. The ledger performs debit and credit in one database transaction, uses deterministic pessimistic row locking, checks idempotency and appends immutable ledger entries. If a completed payment needs compensation, the orchestrator invokes an idempotent reversal rather than deleting ledger history.

For deployment, each service is containerized and deployed to AKS. Azure Bicep provisions AKS, ACR, PostgreSQL, Redis, Service Bus, Key Vault and monitoring. Azure DevOps runs Maven verification, Testcontainers, JaCoCo, SonarQube and Trivy, publishes immutable images to ACR, deploys development and promotes the same artifact to production after what-if and approval."

### 24.2 Questions to prepare

**Q1. Why did you use Saga instead of `@Transactional` across services?**

`@Transactional` protects a local database transaction. It cannot atomically cover PostgreSQL in one service, a Service Bus event and a second service's database. Saga coordinates local transactions and uses compensating business actions when later steps fail.

**Q2. How do you prevent duplicate payment processing?**

Use a client idempotency key, durable uniqueness in PostgreSQL, idempotent consumers and the same payment identity for ledger settlement. Redis can accelerate lookup, but the database remains the durable correctness guard.

**Q3. Why transactional outbox?**

It avoids the dual-write problem. The payment update and outbox record commit together. A relay publishes the event later. If the broker is down, the event intent remains durable.

**Q4. Does Azure Service Bus guarantee exactly-once business processing?**

No end-to-end exactly-once business effect should be assumed. Messages can be redelivered. Use stable event IDs, idempotent consumers, durable uniqueness and atomic state updates.

**Q5. Why use both optimistic and pessimistic locking?**

Optimistic locking is efficient for low-contention deposits/status changes. Pessimistic locking is appropriate for transfers where two accounts must be checked and updated safely under concurrency.

**Q6. How do you prevent transfer deadlocks?**

Acquire account locks in deterministic sorted-IBAN order, keep the transaction short and use a bounded lock timeout. Also monitor deadlocks and retry only with the same idempotent payment identity.

**Q7. What happens if fraud screening is unavailable?**

The initiated event remains available through broker delivery/retry and the payment remains PENDING. Monitor subscription backlog and oldest message age. Do not bypass fraud screening by silently settling.

**Q8. How do you secure Azure service access?**

Use AKS workload identity federated to a distinct managed identity per service. Grant Key Vault Secrets User and topic-scoped Service Bus sender/receiver roles. Avoid storing Azure credentials in container images.

**Q9. How do you deploy without rebuilding for production?**

Build and scan once, tag images with immutable Build ID, deploy that exact tag to dev, run smoke tests, require production approval and deploy the same image tag to prod.

**Q10. What is the difference between liveness and readiness?**

Liveness determines whether Kubernetes should restart a process. Readiness determines whether it should receive traffic. A temporary downstream outage should not automatically fail liveness and cause restart storms.

**Q11. Why not expose every microservice through the ingress?**

Only the gateway is the public API boundary. Internal services use ClusterIP and NetworkPolicies restrict traffic. This reduces attack surface and centralizes public authorization and rate limiting.

**Q12. What would you improve before production?**

Private endpoints, service-to-service authentication, multi-zone HA, PostgreSQL passwordless identity, image signing/SBOM/admission control, stronger reconciliation and DR exercises, and measurable SLOs.

---

## 25. Repository structure

```text
sepa-platform/
├── account-ledger-service/
│   ├── src/
│   ├── Dockerfile
│   └── pom.xml
├── api-gateway/
│   ├── src/
│   ├── Dockerfile
│   └── pom.xml
├── fraud-screening-service/
│   ├── src/
│   ├── Dockerfile
│   └── pom.xml
├── payment-orchestrator-service/
│   ├── src/
│   ├── Dockerfile
│   └── pom.xml
├── sepa-common/
├── docker/
│   ├── postgres/
│   └── servicebus/
├── infra/
│   ├── modules/
│   ├── scripts/
│   ├── main.bicep
│   └── registry.bicep
├── k8s/
│   ├── base/
│   └── overlays/
│       ├── dev/
│       └── prod/
├── pipelines/
│   └── deploy-stage.yml
├── observability/
├── postman/
├── scripts/
├── tests/
│   └── load/
├── docs/
│   ├── deployment.md
│   ├── testing-guide.md
│   └── azure-config-and-observability.md
├── azure-pipelines.yml
├── docker-compose.yml
├── pom.xml
└── README.md
```

---

## Final note

This README is an architecture and deployment guide, not a substitute for verifying the implementation. Before publishing it as the definitive technical description:

1. Run `mvn clean verify` and fix any failing tests/builds.
2. Check each service's actual Java package/class names and update the LLD accordingly.
3. Verify the Azure Bicep deployment in a non-production subscription.
4. Confirm that Entra scopes, Key Vault access, Service Bus roles and TLS ingress are configured.
5. Run the end-to-end success, rejection, duplicate, reversal and dependency-failure scenarios.
6. Replace proposed KPI targets with measured load-test results and agreed SLOs.
7. Keep the hardening backlog separate from implemented controls.

**Architecture summary:** The platform combines synchronous APIs, asynchronous event-driven processing, Saga orchestration, transactional outbox, idempotent consumers, financial database locking, immutable ledger entries, centralized gateway security and Azure Kubernetes deployment to demonstrate a robust banking payment workflow.
