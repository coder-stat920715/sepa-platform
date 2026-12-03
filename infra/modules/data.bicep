param namePrefix string
param suffix string
param location string
param adminLogin string
@secure()
param adminPassword string
param skuName string
param skuTier string
param highAvailability bool
param redisCapacity int

resource postgres 'Microsoft.DBforPostgreSQL/flexibleServers@2024-08-01' = {
  name: 'psql-${namePrefix}-${suffix}'
  location: location
  sku: {
    name: skuName
    tier: skuTier
  }
  properties: {
    version: '16'
    administratorLogin: adminLogin
    administratorLoginPassword: adminPassword
    storage: {
      storageSizeGB: 32
      autoGrow: 'Enabled'
    }
    backup: {
      backupRetentionDays: 7
      geoRedundantBackup: 'Disabled'
    }
    highAvailability: {
      mode: highAvailability ? 'ZoneRedundant' : 'Disabled'
    }
    network: {
      publicNetworkAccess: 'Enabled'   // hardening backlog: VNet integration / private endpoint
    }
    authConfig: {
      activeDirectoryAuth: 'Disabled'
      passwordAuth: 'Enabled'
    }
  }
}

// One database per service. PostgreSQL Flexible Server accepts only one management operation at a time.
@batchSize(1)
resource databases 'Microsoft.DBforPostgreSQL/flexibleServers/databases@2024-08-01' = [for name in ['ledger', 'payments', 'fraud']: {
  parent: postgres
  name: name
  properties: {
    charset: 'UTF8'
    collation: 'en_US.utf8'
  }
}]

// 0.0.0.0 = "allow Azure services" (AKS egress and Microsoft-hosted pipeline agents). TLS is always required.
resource allowAzure 'Microsoft.DBforPostgreSQL/flexibleServers/firewallRules@2024-08-01' = {
  parent: postgres
  name: 'AllowAllAzureServicesAndResourcesWithinAzureIps'
  properties: {
    startIpAddress: '0.0.0.0'
    endIpAddress: '0.0.0.0'
  }
  dependsOn: [
    databases
  ]
}

resource redis 'Microsoft.Cache/redis@2024-03-01' = {
  name: 'redis-${namePrefix}-${suffix}'
  location: location
  properties: {
    sku: {
      name: 'Standard'
      family: 'C'
      capacity: redisCapacity
    }
    enableNonSslPort: false
    minimumTlsVersion: '1.2'
    publicNetworkAccess: 'Enabled'
    redisConfiguration: {
      'maxmemory-policy': 'volatile-lru'
    }
  }
}

output postgresFqdn string = postgres.properties.fullyQualifiedDomainName
output redisName string = redis.name
output redisHost string = redis.properties.hostName
