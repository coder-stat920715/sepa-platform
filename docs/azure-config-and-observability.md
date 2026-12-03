# Azure configuration, secrets and observability

## Where configuration lives
| Kind | Where | Example |
|---|---|---|
| Non-secret, per environment | env vars / ConfigMap (Phase 4) | `POSTGRES_HOST`, `REDIS_HOST`, `SERVICEBUS_NAMESPACE`, `KEY_VAULT_ENDPOINT` |
| Secrets | Azure Key Vault, read at startup with managed identity | DB password, Redis key |
| Credentials for Azure services | **none**: managed identity | Service Bus, Key Vault |

## Key Vault secrets (names use dashes; Spring Cloud Azure maps them to dotted properties)
| Secret name | Used by | Property |
|---|---|---|
| `spring-datasource-username` / `spring-datasource-password` | ledger, orchestrator, fraud | `spring.datasource.*` |
| `spring-data-redis-password` | orchestrator, fraud, gateway | `spring.data.redis.password` |
| (not secrets) `JWK_SET_URI`, `JWT_ISSUER`, `JWT_AUDIENCE` | gateway | delivered through the `sepa-config` ConfigMap |
| (ingestion key, not a secret) `APPLICATIONINSIGHTS_CONNECTION_STRING` | all | delivered through the `sepa-config` ConfigMap |

The workload identity needs only the Key Vault role **Key Vault Secrets User**, and on Service Bus
**Azure Service Bus Data Sender** (orchestrator, fraud) / **Data Receiver** (subscribers). `infra/` provisions these (one vault and one identity per service).

Activate with `SPRING_PROFILES_ACTIVE=azure` (plus `local`-style overrides are not combined in Azure).

## Observability
- **Metrics**: Micrometer, exposed at `/actuator/prometheus`; custom meters: `outbox.pending`, `outbox.published`,
  `outbox.publish.failures`, `fraud.decisions{decision}`.
- **Health**: `/actuator/health/liveness` and `/readiness` for Kubernetes probes.
- **Tracing locally**: Micrometer Tracing bridge to OpenTelemetry, OTLP export to Jaeger
  (`docker compose --profile observability up -d`, UI on :16686). Log lines carry `[app,traceId,spanId,correlationId]`.
- **Tracing in Azure**: the Application Insights Java agent (attached in the Phase 4 Dockerfiles with
  `observability/applicationinsights.json`) instruments HTTP, JDBC, Redis, Service Bus and Micrometer, and propagates W3C
  `traceparent`. The `azure` profile therefore turns Spring's own OTLP export off to avoid duplicate spans.
  Set `APPLICATIONINSIGHTS_CONNECTION_STRING` and `APPLICATIONINSIGHTS_ROLE_NAME` per service.
- **Correlation across async hops**: `X-Correlation-ID` is created at the gateway, stored in each outbox row, sent as the
  Service Bus `CorrelationId`, restored into the logging MDC by the listener, and forwarded on REST calls to the ledger.
