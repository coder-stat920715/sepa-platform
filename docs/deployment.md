# Deployment guide

## What gets built
```
infra/registry.bicep        shared ACR (deployed once by the pipeline)
infra/main.bicep            per environment: Log Analytics + App Insights, Service Bus, PostgreSQL Flexible Server,
                            Azure Cache for Redis, AKS, and per service: managed identity + federated credential +
                            its own Key Vault + least-privilege roles
k8s/base + overlays/{dev,prod}   kustomize: Deployments, Services, HPAs, PDBs, NetworkPolicies, Ingress
azure-pipelines.yml + pipelines/deploy-stage.yml
```

## One-time setup in Azure DevOps
1. **Service connection** (ARM, workload identity federation preferred) named in variable `azureServiceConnection`.
   Its principal needs **Contributor** and **User Access Administrator** on the target subscription or resource groups
   (the Bicep creates role assignments) and permission to look itself up in Entra ID (`az ad sp show`). After the first run
   creates the registry, also grant it **AcrPush** on the registry, so the Package stage can push images.
2. **SonarQube service connection** named in `sonarServiceConnection` (or run with `enableSonar=false`).
3. **Variable group `sepa-platform`**:

   | Variable | Example |
   |---|---|
   | `azureServiceConnection`, `sonarServiceConnection` | connection names |
   | `acrName` | `acrsepaprod` (globally unique, lowercase) |
   | `acrResourceGroup`, `location` | `rg-sepa-shared`, `westeurope` |
   | `resourceGroupDev`, `resourceGroupProd` | `rg-sepa-dev`, `rg-sepa-prod` |
   | `postgresAdminPasswordDev`, `postgresAdminPasswordProd` | **secret**, 16+ chars |
   | `entraTenantId`, `jwtAudience` | tenant GUID, `api://sepa-platform` |
4. **Environments** `sepa-dev` and `sepa-prod`; add an **Approval** check to `sepa-prod`.
5. **Entra ID app registration** for the API: expose the scopes `accounts:read`, `accounts:write`, `payments:read`,
   `payments:write` (and an app role `OPS` for metrics access); the Application ID URI is `jwtAudience`.
6. **TLS secret** `sepa-api-tls` in namespace `sepa` for the ingress host (Key Vault certificate or cert-manager), and DNS for
   the hosts in `k8s/overlays/*/kustomization.yaml`.

## Flow
`Build` (verify, Sonar gate, Trivy) -> `Package` (build, Trivy image scan, push; skipped for PRs) -> `Deploy_dev`
(main and release/*) -> `Deploy_prod` (main only, what-if shown, manual approval).
Images are tagged with the immutable build id, never `latest`. A failed rollout triggers `kubectl rollout undo`.

## Run the infrastructure by hand
```bash
az group create -n rg-sepa-shared -l westeurope
az deployment group create -g rg-sepa-shared -f infra/registry.bicep -p acrName=<acr>
az group create -n rg-sepa-dev -l westeurope
az deployment group create -g rg-sepa-dev -f infra/main.bicep -p @infra/main.dev.parameters.json \
   -p postgresAdminPassword='<pw>' acrName=<acr> acrResourceGroup=rg-sepa-shared
```
Build one image locally: `docker build -f api-gateway/Dockerfile -t sepa/api-gateway .` (context = repository root).

## Security model in one paragraph
Public traffic enters through the managed NGINX ingress to the gateway only. The gateway validates tokens and scopes and
rate-limits. Everything behind it is private ClusterIP, and default-deny NetworkPolicies allow only gateway -> ledger,
gateway -> orchestrator, orchestrator -> ledger plus each pod's egress to its Azure dependencies. Pods run non-root with a
read-only filesystem, no capabilities and the `restricted` Pod Security level. No pod holds a credential for Azure:
each uses workload identity to read its own Key Vault and (for Service Bus) topic-scoped roles. SAS keys are disabled
on Service Bus. The only secrets are the per-service database password and the Redis key, both stored in that service's vault.

## Hardening backlog (deliberately out of scope here)
- Private networking: PostgreSQL VNet integration, private endpoints for Key Vault, Redis, ACR; Service Bus Premium
  for private endpoints and zone redundancy. Today the PaaS services use public endpoints protected by TLS, Entra ID or
  keys, and firewall rules.
- Service-to-service authentication (mTLS via a service mesh, or client-credentials tokens) in addition to NetworkPolicies.
- Passwordless PostgreSQL (Entra ID authentication) to remove the database password entirely.
- Defender for Containers, Azure Policy for AKS, image signing and admission control, SBOM publication.
- Azure Cache for Redis is being succeeded by Azure Managed Redis; the client code is unchanged, only the Bicep resource.
