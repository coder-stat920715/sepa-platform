# Testing guide

Four layers, from fastest to most realistic: automated tests (Maven), scripted smoke test, Postman collection, and
resilience / Azure verification. Everything below was written against the code in this repository; nothing here has been
executed on a machine with Maven (see "Known gaps" at the end).

## 0. Prerequisites
JDK 21, Maven 3.9+, Docker (running), `curl`, `jq`, `python3`. Optional: Postman, k6, `kubectl`, `az`.

## 1. Automated tests (no stack needed)
```bash
mvn -q test            # unit tests only, no Docker
mvn verify             # + integration tests (Testcontainers: PostgreSQL, Redis) + JaCoCo report
mvn -pl payment-orchestrator-service -am verify    # one service and what it depends on
mvn -pl api-gateway -Dit.test=GatewayRateLimitIT verify   # a single integration test class
```
Reports: `*/target/surefire-reports`, `*/target/failsafe-reports`, coverage `*/target/site/jacoco/index.html`.

| Test class | What it proves |
|---|---|
| `IbansTest`, `AccountTest` | IBAN mod-97, masking; no overdraft, blocked/closed accounts, 2-decimal amounts |
| `TransferServiceTest` | double-entry settlement, idempotent replay, reversal, error paths (mocked repositories) |
| `LedgerApiIT` | every REST endpoint, RFC 7807 bodies, correlation id, against real PostgreSQL + Flyway |
| `LedgerConcurrencyIT` | 100 opposite-direction transfers never deadlock and conserve money; 10 concurrent duplicates settle once; concurrent deposits lose no update |
| `PaymentServiceTest`, `PaymentSagaServiceTest` | idempotency states, DB-constraint fallback, every saga transition incl. late-rejection compensation |
| `PaymentApiIT` | 202 + outbox row + relay publish; replay; 422 on body change; 10 concurrent same-key requests create one payment |
| `RulesTest`, `FraudScreeningServiceTest` | each rule and the boundary at exactly 10000.00; engine collects all reasons; duplicate delivery is a no-op |
| `FraudScreeningIT` | approve, high value, sanctions, velocity (real Redis), exactly one decision published per payment |
| `GatewaySecurityAndRoutingIT` | 401/403 problem+json, scopes, internal endpoint blocked, cookies stripped, correlation id rules |
| `GatewayRateLimitIT`, `GatewayFallbackIT` | Redis token bucket and per-caller buckets; circuit-breaker 503; POST never replayed |

Troubleshooting: *"Could not find a valid Docker environment"* means Docker is not running. Port conflicts are impossible
(Testcontainers uses random ports). Slow first run is image pulls.

## 2. Start the platform locally
```bash
docker compose --profile servicebus --profile observability up -d     # postgres, redis, Service Bus emulator, Jaeger
docker compose ps                                                      # wait until servicebus-emulator is "running" (~40s)
mvn -q -DskipTests install
(cd account-ledger-service        && SPRING_PROFILES_ACTIVE=local mvn spring-boot:run) &     # :8081, seeds 3 accounts
(cd fraud-screening-service       && SPRING_PROFILES_ACTIVE=local mvn spring-boot:run) &     # :8083, seeds demo sanctions
(cd payment-orchestrator-service  && mvn spring-boot:run) &                                  # :8082
(cd api-gateway                   && SPRING_PROFILES_ACTIVE=local mvn spring-boot:run) &     # :8080, /dev/token
for p in 8080 8081 8082 8083; do curl -s localhost:$p/actuator/health/liveness; echo; done   # all {"status":"UP"}
```
No Docker for the broker? The `rabbitmq` compose profile is infrastructure only: the services need the Service Bus emulator.

## 3. Scripted end-to-end test
```bash
./scripts/smoke-test.sh          # about 1 minute; creates its own accounts; exits non-zero on any failure
```
It covers: happy path with exact balances, idempotent replay, body-mismatch 422, 10000.00 boundary, high value,
sanctions, insufficient funds (FAILED), a 6-payment velocity burst, gateway security, correlation id, rate limiting.

## 4. Postman
Import `postman/sepa-platform.postman_collection.json` and `postman/sepa-local.postman_environment.json`, select the
environment *SEPA local*, then use **Runner → run the whole collection, 1 iteration** (folders 0 to 7 in order).
Polling requests re-run themselves until a payment leaves PENDING, which needs the Runner. Folder 5 (velocity) and the
rate-limit request in folder 6 are scripted bursts, so wait about a minute before re-running them.

## 5. Manual scenarios (curl)
```bash
G=http://localhost:8080
TOKEN=$(curl -s $G/dev/token | jq -r .access_token)
A=(-H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json')

# seeded accounts: NL91ABNA0417164300 (25000.00)  DE89370400440532013000 (500.00)  GB82WEST12345698765432 (50.00)
curl -s $G/api/v1/accounts/NL91ABNA0417164300 "${A[@]}" | jq
curl -s -X POST $G/api/v1/payments "${A[@]}" -H 'Idempotency-Key: manual-1' \
  -d '{"debtorIban":"NL91ABNA0417164300","creditorIban":"DE89370400440532013000","amount":"125.00","reference":"demo"}' | jq
curl -s $G/api/v1/payments/<paymentId> "${A[@]}" | jq          # PENDING, then COMPLETED within a few seconds
```

| Scenario | Request | Expected final state |
|---|---|---|
| Happy path | 125.00 NL91 to DE89 | `COMPLETED`; NL91 balance down 125.00, DE89 up 125.00 |
| Boundary | exactly 10000.00 | `COMPLETED` |
| High value | 10000.01 | `REJECTED`, reason `HIGH_VALUE`, no money moved |
| Sanctioned | creditor `NL02ABNA0123456789` | `REJECTED`, reason `SANCTIONED_IBAN` |
| Insufficient funds | 75.00 from GB82 (50.00) | `FAILED`, reason `insufficient-funds`, balance unchanged |
| Velocity | 6 payments from one debtor within 60s | exactly one `REJECTED` (`VELOCITY`) |
| Replay | repeat a POST with the same `Idempotency-Key` and body | 202, header `Idempotent-Replayed: true`, same `paymentId` |
| Key reuse | same key, different amount | 422 `idempotency-key-reused` |
| Compensation (ledger side) | `curl -X POST localhost:8081/api/v1/transfers/<paymentId>/reversal` | `REVERSED`, balances restored; repeating it is a no-op |

The saga's *late rejection of a completed payment* path (orchestrator calls the ledger reversal) is covered by
`PaymentSagaServiceTest.lateRejectionOfSettledPaymentTriggersCompensation`; there is no HTTP trigger for it by design.

## 6. Verify the data (PostgreSQL)
```bash
psql() { docker exec -i sepa-postgres psql -U postgres -d "$1" -c "$2"; }
psql payments "select id,status,failure_reason,created_at from payment order by created_at desc limit 5;"
psql payments "select event_type,published_at is not null as published,attempts,last_error from outbox_event order by created_at desc limit 5;"
psql fraud    "select payment_id,decision,reason_codes from screening_decision order by screened_at desc limit 5;"
psql ledger   "select entry_type,amount,balance_after,reference from ledger_entry order by created_at desc limit 6;"
psql ledger   "select sum(balance) as total_money from account;"      # unchanged by transfers and reversals
```
Invariants worth stating in the interview: every `payment` has exactly one `PaymentInitiated` outbox row; no `outbox_event`
stays unpublished once the broker is reachable; every `screening_decision` has one outbox row; `balance >= 0` always.

## 7. Resilience experiments (what to do, what you should see)
| Experiment | Steps | Expected |
|---|---|---|
| Ledger down | stop ledger, POST a payment, wait, start ledger | payment stays `PENDING` (logs: "will be redelivered when its lock expires"); about 1 minute after the ledger returns it becomes `COMPLETED`. After ~10 failed deliveries (~10 min) the message goes to the subscription's dead-letter queue |
| Fraud down | stop fraud-screening, POST a payment, start fraud | stays `PENDING` while down, then screened and completed; nothing lost |
| Crash before publish | POST, `kill -9` the orchestrator immediately, restart | outbox row is published after restart; payment completes |
| Redis down | `docker stop sepa-redis` | POST still accepted (idempotency falls back to the DB unique key; retrying the same key returns the same payment); gateway rate limiter fails open; fraud cannot evaluate velocity so payments wait `PENDING` until Redis returns (`docker start sepa-redis`) |
| Circuit breaker | stop ledger, `GET /api/v1/accounts/...` repeatedly | 503 `upstream-unavailable` with `Retry-After`; recovers about 15s after the ledger is back |
| Duplicate delivery | covered by `FraudScreeningIT.duplicateDeliveryPublishesExactlyOneDecision` | one decision |
| Concurrency | covered by `LedgerConcurrencyIT` | no deadlock, no lost update, one settlement per payment id |

Concurrent duplicate requests by hand: `seq 10 | xargs -P10 -I{} curl -s -o /dev/null -w '%{http_code}\n' -X POST $G/api/v1/payments "${A[@]}" -H 'Idempotency-Key: race-1' -d '<same body>'`
should print `202` (the winner and replays) and possibly some `409` (`request-in-progress`), and exactly one payment row.

## 8. Observability checks
- Jaeger `http://localhost:16686`: service `api-gateway`, find a payment request, see the spans down to the services.
- Metrics: `curl -s localhost:8082/actuator/prometheus | grep -E 'outbox_|http_server_requests'`,
  `curl -s localhost:8083/actuator/prometheus | grep fraud_decisions` (`outbox_pending` returns to 0 at rest).
- Logs carry `[service,traceId,spanId,correlationId]`; `grep <correlationId>` across the four consoles follows one request
  through the gateway, orchestrator, fraud and ledger.
- Load: `k6 run -e DEBTOR=<funded iban> -e CREDITOR=<iban> tests/load/payments.k6.js` (threshold p95 < 500 ms for initiation;
  expect velocity rejections beyond 5 payments per minute per debtor).

## 9. After deploying to Azure
```bash
kubectl -n sepa get pods,hpa,pdb,networkpolicy
kubectl -n sepa logs deploy/payment-orchestrator-service | grep -iE "keyvault|Started"      # secrets loaded, app up
kubectl -n sepa get deploy -o wide                                                          # images tagged with the build id
# network policy: a pod without the right labels must NOT reach the ledger
kubectl -n sepa run np-test --rm -i --restart=Never --image=curlimages/curl:8.11.1 --command -- \
  curl -sS --max-time 5 http://account-ledger-service/actuator/health/liveness            # expected: timeout
```
Through the real ingress (use a token from Entra ID with the API scopes): unauthenticated call returns 401; token without
`payments:write` gets 403 on `POST /api/v1/payments`; `/api/v1/transfers` is 403 for everyone.
Service Bus: in the portal check that `payment-initiated/fraud-screening` and `payment-decisions/payment-orchestrator` have
no growing dead-letter count after a smoke run.

Application Insights (Logs):
```kusto
requests | where timestamp > ago(30m) | summarize count(), avg(duration), percentile(duration,95) by cloud_RoleName, name
dependencies | where timestamp > ago(30m) and success == false | project timestamp, cloud_RoleName, type, target, resultCode
union requests, dependencies, traces | where operation_Id == "<operation id of a payment request>" | order by timestamp asc
requests | where tostring(customDimensions["http.request.header.x_correlation_id"]) == "<correlation id>"
```
(The last query depends on the agent's header capture setting in `observability/applicationinsights.json`; inspect
`customDimensions` of one request first to confirm the attribute name.)

## 10. Known gaps in the test evidence
- **Nothing was compiled or executed in the environment that produced this repository** (no Maven or `javac` there, and no
  access to Maven Central). What was verified: all Java files parse, all POM/YAML/JSON files parse, the Postman scripts
  pass a JavaScript syntax check, the shell scripts pass `bash -n`, and the IBAN algorithm was checked against the seed
  data. Run `mvn verify` first and fix whatever it reports; expect small dependency-version or API adjustments.
- Bicep was not compiled (`az bicep build -f infra/main.bicep` is the first thing to run) and the pipeline was not run.
- Dependency versions chosen from memory worth confirming: Spring Cloud Azure BOM `5.19.0`, Application Insights agent
  `3.6.2`, Jaeger `1.62.0`, Trivy `0.58.1`, kustomize `5.5.0`.
