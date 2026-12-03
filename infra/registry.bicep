// Shared container registry (one per organisation/subscription, deployed before the first image push).
targetScope = 'resourceGroup'

@description('Globally unique, 5-50 lowercase alphanumerics')
@minLength(5)
@maxLength(50)
param acrName string

param location string = resourceGroup().location

@allowed(['Standard', 'Premium'])
param sku string = 'Standard'

resource acr 'Microsoft.ContainerRegistry/registries@2023-07-01' = {
  name: acrName
  location: location
  sku: {
    name: sku
  }
  properties: {
    adminUserEnabled: false          // pull with managed identity (AcrPull), push with the pipeline service principal
    anonymousPullEnabled: false
    publicNetworkAccess: 'Enabled'
  }
}

output loginServer string = acr.properties.loginServer
