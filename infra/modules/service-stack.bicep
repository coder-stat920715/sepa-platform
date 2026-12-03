// Everything one microservice needs in Azure: a user-assigned identity federated with its Kubernetes service
// account, its OWN Key Vault, and least-privilege Service Bus roles scoped to individual topics.
param namePrefix string
param baseName string
param suffix string
param location string
param serviceKey string
param serviceAccountName string
param namespace string
param oidcIssuerUrl string
param usesRedis bool
param redisName string
param serviceBusNamespaceName string
param sbGrants array
param deployerPrincipalId string
param enablePurgeProtection bool

var keyVaultSecretsUserRoleId = '4633458b-17de-408a-b874-0445c86b69e6'
var keyVaultSecretsOfficerRoleId = 'b86a8fe4-44ce-4948-aee5-eccb2c155cd7'

resource identity 'Microsoft.ManagedIdentity/userAssignedIdentities@2023-01-31' = {
  name: 'id-${baseName}-${serviceKey}'
  location: location
}

// Pods running as this service account exchange their Kubernetes token for an Entra token. No secrets involved.
resource federation 'Microsoft.ManagedIdentity/userAssignedIdentities/federatedIdentityCredentials@2023-01-31' = {
  parent: identity
  name: 'aks-${namespace}-${serviceAccountName}'
  properties: {
    issuer: oidcIssuerUrl
    subject: 'system:serviceaccount:${namespace}:${serviceAccountName}'
    audiences: [
      'api://AzureADTokenExchange'
    ]
  }
}

// One vault per service: the ledger can never read the orchestrator's database password, and vice versa.
resource vault 'Microsoft.KeyVault/vaults@2023-07-01' = {
  name: 'kv-${namePrefix}-${serviceKey}-${suffix}'
  location: location
  properties: {
    tenantId: subscription().tenantId
    sku: {
      family: 'A'
      name: 'standard'
    }
    enableRbacAuthorization: true
    enableSoftDelete: true
    softDeleteRetentionInDays: 30
    enablePurgeProtection: enablePurgeProtection ? true : null
    publicNetworkAccess: 'Enabled'
  }
}

resource secretsUser 'Microsoft.Authorization/roleAssignments@2022-04-01' = {
  name: guid(vault.id, identity.id, keyVaultSecretsUserRoleId)
  scope: vault
  properties: {
    roleDefinitionId: subscriptionResourceId('Microsoft.Authorization/roleDefinitions', keyVaultSecretsUserRoleId)
    principalId: identity.properties.principalId
    principalType: 'ServicePrincipal'
  }
}

// The pipeline writes the generated database credentials into the vault.
resource secretsOfficer 'Microsoft.Authorization/roleAssignments@2022-04-01' = if (!empty(deployerPrincipalId)) {
  name: guid(vault.id, deployerPrincipalId, keyVaultSecretsOfficerRoleId)
  scope: vault
  properties: {
    roleDefinitionId: subscriptionResourceId('Microsoft.Authorization/roleDefinitions', keyVaultSecretsOfficerRoleId)
    principalId: deployerPrincipalId
    principalType: 'ServicePrincipal'
  }
}

resource redis 'Microsoft.Cache/redis@2024-03-01' existing = if (usesRedis) {
  name: redisName
}

resource redisSecret 'Microsoft.KeyVault/vaults/secrets@2023-07-01' = if (usesRedis) {
  parent: vault
  name: 'spring-data-redis-password'
  properties: {
    value: redis.listKeys().primaryKey
  }
}

resource serviceBus 'Microsoft.ServiceBus/namespaces@2022-10-01-preview' existing = {
  name: serviceBusNamespaceName
}

resource topics 'Microsoft.ServiceBus/namespaces/topics@2022-10-01-preview' existing = [for grant in sbGrants: {
  parent: serviceBus
  name: grant.topic
}]

resource topicRoles 'Microsoft.Authorization/roleAssignments@2022-04-01' = [for (grant, i) in sbGrants: {
  name: guid(topics[i].id, identity.id, grant.roleId)
  scope: topics[i]
  properties: {
    roleDefinitionId: subscriptionResourceId('Microsoft.Authorization/roleDefinitions', grant.roleId)
    principalId: identity.properties.principalId
    principalType: 'ServicePrincipal'
  }
}]

output clientId string = identity.properties.clientId
output keyVaultName string = vault.name
output keyVaultUri string = vault.properties.vaultUri
