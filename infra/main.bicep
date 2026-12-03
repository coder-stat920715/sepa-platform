// SEPA instant payment platform: one environment (dev or prod) in one resource group.
//   az deployment group create -g rg-sepa-dev -f main.bicep -p @main.dev.parameters.json -p postgresAdminPassword=...
targetScope = 'resourceGroup'

@description('Short prefix used in resource names (Key Vault names are limited to 24 characters)')
@minLength(2)
@maxLength(5)
param namePrefix string = 'sepa'

@allowed(['dev', 'prod'])
param environment string

param location string = resourceGroup().location

@description('Shared registry created by registry.bicep')
param acrName string
param acrResourceGroup string

param postgresAdminLogin string = 'sepaadmin'
@secure()
param postgresAdminPassword string
param postgresSkuName string = 'Standard_B2s'
@allowed(['Burstable', 'GeneralPurpose', 'MemoryOptimized'])
param postgresSkuTier string = 'Burstable'
param postgresHighAvailability bool = false

param redisCapacity int = 1

param aksNodeVmSize string = 'Standard_D2s_v5'
param aksMinNodes int = 2
param aksMaxNodes int = 4
param aksAvailabilityZones array = ['1', '2', '3']

@description('Object id of the pipeline service principal: receives Key Vault Secrets Officer to publish DB credentials')
param deployerPrincipalId string = ''

@description('Irreversible once enabled; use true for prod')
param enablePurgeProtection bool = false

param kubernetesNamespace string = 'sepa'

var suffix = take(uniqueString(resourceGroup().id), 6)
var baseName = '${namePrefix}-${environment}'

// built-in role definition ids
var serviceBusSenderRoleId = '69a216fc-b8fb-44d8-bc22-1f3c2cd27a39'
var serviceBusReceiverRoleId = '4f6d3b9b-027b-4f4c-9142-0e5a2a2247e0'

// serviceKey drives resource names; saName must equal the Kubernetes ServiceAccount (k8s/base/serviceaccounts.yaml)
var services = [
  {
    key: 'ledger'
    saName: 'account-ledger-service'
    usesRedis: false
    sbGrants: []
  }
  {
    key: 'payment'
    saName: 'payment-orchestrator-service'
    usesRedis: true
    sbGrants: [
      { topic: 'payment-initiated', roleId: serviceBusSenderRoleId }
      { topic: 'payment-decisions', roleId: serviceBusReceiverRoleId }
    ]
  }
  {
    key: 'fraud'
    saName: 'fraud-screening-service'
    usesRedis: true
    sbGrants: [
      { topic: 'payment-initiated', roleId: serviceBusReceiverRoleId }
      { topic: 'payment-decisions', roleId: serviceBusSenderRoleId }
    ]
  }
  {
    key: 'gateway'
    saName: 'api-gateway'
    usesRedis: true
    sbGrants: []
  }
]

module monitoring 'modules/monitoring.bicep' = {
  name: 'monitoring'
  params: {
    baseName: baseName
    location: location
  }
}

module messaging 'modules/messaging.bicep' = {
  name: 'messaging'
  params: {
    namePrefix: namePrefix
    suffix: suffix
    location: location
  }
}

module data 'modules/data.bicep' = {
  name: 'data'
  params: {
    namePrefix: namePrefix
    suffix: suffix
    location: location
    adminLogin: postgresAdminLogin
    adminPassword: postgresAdminPassword
    skuName: postgresSkuName
    skuTier: postgresSkuTier
    highAvailability: postgresHighAvailability
    redisCapacity: redisCapacity
  }
}

module platform 'modules/platform.bicep' = {
  name: 'platform'
  params: {
    baseName: baseName
    location: location
    workspaceId: monitoring.outputs.workspaceId
    nodeVmSize: aksNodeVmSize
    minNodes: aksMinNodes
    maxNodes: aksMaxNodes
    availabilityZones: aksAvailabilityZones
    acrName: acrName
    acrResourceGroup: acrResourceGroup
  }
}

module serviceStacks 'modules/service-stack.bicep' = [for svc in services: {
  name: 'svc-${svc.key}'
  params: {
    namePrefix: namePrefix
    baseName: baseName
    suffix: suffix
    location: location
    serviceKey: svc.key
    serviceAccountName: svc.saName
    namespace: kubernetesNamespace
    oidcIssuerUrl: platform.outputs.oidcIssuerUrl
    usesRedis: svc.usesRedis
    redisName: data.outputs.redisName
    serviceBusNamespaceName: messaging.outputs.namespaceName
    sbGrants: svc.sbGrants
    deployerPrincipalId: deployerPrincipalId
    enablePurgeProtection: enablePurgeProtection
  }
}]

output aksName string = platform.outputs.aksName
output postgresFqdn string = data.outputs.postgresFqdn
output postgresAdminLogin string = postgresAdminLogin
output redisHost string = data.outputs.redisHost
output serviceBusFqdn string = messaging.outputs.namespaceFqdn
output appInsightsConnectionString string = monitoring.outputs.appInsightsConnectionString
output services array = [for (svc, i) in services: {
  key: svc.key
  clientId: serviceStacks[i].outputs.clientId
  keyVaultName: serviceStacks[i].outputs.keyVaultName
  keyVaultUri: serviceStacks[i].outputs.keyVaultUri
}]
