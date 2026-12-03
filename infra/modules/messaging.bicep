param namePrefix string
param suffix string
param location string

// Topology must match sepa-common Topics.java and docker/servicebus/Config.json.
resource namespace 'Microsoft.ServiceBus/namespaces@2022-10-01-preview' = {
  name: 'sb-${namePrefix}-${suffix}'
  location: location
  sku: {
    name: 'Standard'
    tier: 'Standard'
  }
  properties: {
    disableLocalAuth: true               // no SAS keys at all: Entra ID / managed identity only
    minimumTlsVersion: '1.2'
    publicNetworkAccess: 'Enabled'
  }
}

resource paymentInitiated 'Microsoft.ServiceBus/namespaces/topics@2022-10-01-preview' = {
  parent: namespace
  name: 'payment-initiated'
  properties: {
    // The outbox message id is the dedupe key: the broker drops re-sent copies inside the window.
    requiresDuplicateDetection: true
    duplicateDetectionHistoryTimeWindow: 'PT10M'
    defaultMessageTimeToLive: 'P1D'
    enableBatchedOperations: true
  }
}

resource fraudScreening 'Microsoft.ServiceBus/namespaces/topics/subscriptions@2022-10-01-preview' = {
  parent: paymentInitiated
  name: 'fraud-screening'
  properties: {
    lockDuration: 'PT1M'
    maxDeliveryCount: 10                 // then dead-letter queue
    deadLetteringOnMessageExpiration: true
    defaultMessageTimeToLive: 'P1D'
  }
}

resource paymentDecisions 'Microsoft.ServiceBus/namespaces/topics@2022-10-01-preview' = {
  parent: namespace
  name: 'payment-decisions'
  properties: {
    requiresDuplicateDetection: true
    duplicateDetectionHistoryTimeWindow: 'PT10M'
    defaultMessageTimeToLive: 'P1D'
    enableBatchedOperations: true
  }
}

resource orchestratorSubscription 'Microsoft.ServiceBus/namespaces/topics/subscriptions@2022-10-01-preview' = {
  parent: paymentDecisions
  name: 'payment-orchestrator'
  properties: {
    lockDuration: 'PT1M'
    maxDeliveryCount: 10
    deadLetteringOnMessageExpiration: true
    defaultMessageTimeToLive: 'P1D'
  }
}

output namespaceName string = namespace.name
output namespaceFqdn string = '${namespace.name}.servicebus.windows.net'
