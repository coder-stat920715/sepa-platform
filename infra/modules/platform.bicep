param baseName string
param location string
param workspaceId string
param nodeVmSize string
param minNodes int
param maxNodes int
param availabilityZones array
param acrName string
param acrResourceGroup string

resource aks 'Microsoft.ContainerService/managedClusters@2024-05-01' = {
  name: 'aks-${baseName}'
  location: location
  identity: {
    type: 'SystemAssigned'
  }
  sku: {
    name: 'Base'
    tier: 'Standard'                      // financially backed API-server SLA
  }
  properties: {
    dnsPrefix: 'aks-${baseName}'
    oidcIssuerProfile: {
      enabled: true                       // issuer for federated (workload identity) credentials
    }
    securityProfile: {
      workloadIdentity: {
        enabled: true
      }
    }
    networkProfile: {
      networkPlugin: 'azure'
      networkPluginMode: 'overlay'
      networkDataplane: 'cilium'
      networkPolicy: 'cilium'             // enforces the NetworkPolicies in k8s/base
      loadBalancerSku: 'standard'
    }
    ingressProfile: {
      webAppRouting: {
        enabled: true                     // managed NGINX, ingress class webapprouting.kubernetes.azure.com
      }
    }
    addonProfiles: {
      omsagent: {
        enabled: true
        config: {
          logAnalyticsWorkspaceResourceID: workspaceId
        }
      }
    }
    autoUpgradeProfile: {
      upgradeChannel: 'patch'
      nodeOSUpgradeChannel: 'NodeImage'
    }
    agentPoolProfiles: [
      {
        name: 'system'
        mode: 'System'
        type: 'VirtualMachineScaleSets'
        osType: 'Linux'
        vmSize: nodeVmSize
        count: minNodes
        minCount: minNodes
        maxCount: maxNodes
        enableAutoScaling: true
        availabilityZones: availabilityZones
      }
    ]
  }
}

module acrPull 'acr-pull.bicep' = {
  name: 'acr-pull-${baseName}'
  scope: resourceGroup(acrResourceGroup)
  params: {
    acrName: acrName
    principalId: aks.properties.identityProfile.kubeletidentity.objectId
  }
}

output aksName string = aks.name
output oidcIssuerUrl string = aks.properties.oidcIssuerProfile.issuerURL
