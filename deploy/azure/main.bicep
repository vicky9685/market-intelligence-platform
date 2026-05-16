// ═══════════════════════════════════════════════════════════════════════════════
// Azure Bicep — Market Intelligence Platform
// Provisions: Container Apps Environment + App + PostgreSQL Flexible Server
//             + Log Analytics + Azure Container Registry (optional)
//
// Free Tier Notes:
//   • Container Apps: 180K vCPU-sec + 360K GB-sec/month FREE forever
//   • PostgreSQL Flexible Server: Burstable B1ms — NOT free, ~$12-15/mo
//     → Use Neon.tech free tier instead (5GB, free forever)
//     → Or Azure Database for PostgreSQL free trial (12 months)
//
// Deploy:
//   az group create --name mip-rg --location southeastasia
//   az deployment group create \
//     --resource-group mip-rg \
//     --template-file deploy/azure/main.bicep \
//     --parameters groqApiKey=<key> dbPassword=<pass> dockerImage=<image>
// ═══════════════════════════════════════════════════════════════════════════════

@description('Location for all resources')
param location string = 'southeastasia'   // Closest to India with ACA support

@description('Application name prefix')
param appName string = 'mip'

@description('Docker image to deploy')
param dockerImage string = 'ghcr.io/your-org/mip-api:latest'

@description('Groq API key for free LLM inference')
@secure()
param groqApiKey string

@description('PostgreSQL admin password')
@secure()
param dbPassword string

@description('Spring profile (groq/openai/ollama)')
param springProfile string = 'groq'

@description('Use external Neon.tech DB instead of Azure PostgreSQL (free)')
param useNeonDb bool = true

@description('Neon.tech connection string (if useNeonDb=true)')
@secure()
param neonDbUrl string = ''

// ─────────────────────────────── Log Analytics ───────────────────────────────
resource logAnalytics 'Microsoft.OperationalInsights/workspaces@2022-10-01' = {
  name: '${appName}-logs'
  location: location
  properties: {
    sku: {
      name: 'PerGB2018'   // Pay-per-use, very low for small apps
    }
    retentionInDays: 30
    features: {
      enableLogAccessUsingOnlyResourcePermissions: true
    }
  }
}

// ─────────────────────────────── Container Apps Environment ──────────────────
resource containerAppEnv 'Microsoft.App/managedEnvironments@2024-03-01' = {
  name: '${appName}-env'
  location: location
  properties: {
    appLogsConfiguration: {
      destination: 'log-analytics'
      logAnalyticsConfiguration: {
        customerId: logAnalytics.properties.customerId
        sharedKey: logAnalytics.listKeys().primarySharedKey
      }
    }
    zoneRedundant: false   // Keep false for cost savings
  }
}

// ─────────────────────────────── PostgreSQL (Azure — paid) ───────────────────
// Skipped if useNeonDb=true (recommended for free tier)
resource postgres 'Microsoft.DBforPostgreSQL/flexibleServers@2023-12-01-preview' = if (!useNeonDb) {
  name: '${appName}-postgres'
  location: location
  sku: {
    name: 'Standard_B1ms'   // Burstable — cheapest option (~$12-15/mo)
    tier: 'Burstable'
  }
  properties: {
    version:           '16'
    administratorLogin: 'trading'
    administratorLoginPassword: dbPassword
    storage: {
      storageSizeGB: 32
      autoGrow: 'Disabled'
    }
    backup: {
      backupRetentionDays: 7
      geoRedundantBackup: 'Disabled'
    }
    highAvailability: {
      mode: 'Disabled'
    }
  }
}

resource tradingDb 'Microsoft.DBforPostgreSQL/flexibleServers/databases@2023-12-01-preview' = if (!useNeonDb) {
  parent: postgres
  name: 'trading_db'
  properties: {
    charset:   'UTF8'
    collation: 'en_US.UTF8'
  }
}

// Allow Azure services to connect (for Container Apps → PostgreSQL)
resource postgresFirewall 'Microsoft.DBforPostgreSQL/flexibleServers/firewallRules@2023-12-01-preview' = if (!useNeonDb) {
  parent: postgres
  name:  'AllowAzureServices'
  properties: {
    startIpAddress: '0.0.0.0'
    endIpAddress:   '0.0.0.0'
  }
}

// ─────────────────────────────── DB URL resolution ───────────────────────────
var azureDbUrl   = useNeonDb ? '' : 'jdbc:postgresql://${postgres.properties.fullyQualifiedDomainName}:5432/trading_db?sslmode=require'
var resolvedDbUrl = useNeonDb ? neonDbUrl : azureDbUrl

// ─────────────────────────────── Container App ───────────────────────────────
resource containerApp 'Microsoft.App/containerApps@2024-03-01' = {
  name: '${appName}-api'
  location: location
  properties: {
    managedEnvironmentId: containerAppEnv.id

    configuration: {
      ingress: {
        external:    true
        targetPort:  8080
        transport:   'http'
        corsPolicy: {
          allowedOrigins:   ['*']
          allowedMethods:   ['GET', 'POST', 'PUT', 'DELETE', 'OPTIONS']
          allowedHeaders:   ['*']
          allowCredentials: false
        }
      }

      secrets: [
        { name: 'groq-api-key', value: groqApiKey }
        { name: 'db-password',  value: dbPassword  }
        { name: 'db-url',       value: resolvedDbUrl }
      ]
    }

    template: {
      containers: [
        {
          name:  'mip-api'
          image: dockerImage

          resources: {
            cpu:    '0.5'
            memory: '1Gi'
          }

          env: [
            { name: 'SPRING_PROFILES_ACTIVE', value: '${springProfile},no-kafka' }
            { name: 'TZ',                     value: 'Asia/Kolkata'              }
            { name: 'JAVA_OPTS',              value: '-Xmx700m -XX:+UseZGC'     }
            { name: 'SERVER_PORT',            value: '8080'                      }
            { name: 'GROQ_API_KEY',           secretRef: 'groq-api-key'         }
            { name: 'SPRING_DATASOURCE_URL',  secretRef: 'db-url'               }
            { name: 'SPRING_DATASOURCE_PASSWORD', secretRef: 'db-password'      }
            { name: 'SPRING_DATASOURCE_USERNAME', value: 'trading'              }
          ]

          probes: [
            {
              type: 'Startup'
              httpGet: { path: '/actuator/health', port: 8080 }
              initialDelaySeconds: 30
              periodSeconds:       10
              failureThreshold:    12
            }
            {
              type: 'Liveness'
              httpGet: { path: '/actuator/health/liveness', port: 8080 }
              periodSeconds:    30
              failureThreshold: 3
            }
            {
              type: 'Readiness'
              httpGet: { path: '/actuator/health/readiness', port: 8080 }
              periodSeconds:    10
              failureThreshold: 3
            }
          ]
        }
      ]

      scale: {
        minReplicas: 0    // Scale to zero — maximizes free quota
        maxReplicas: 3
        rules: [
          {
            name: 'http-scaling'
            http: {
              metadata: {
                concurrentRequests: '20'
              }
            }
          }
        ]
      }
    }
  }
}

// ─────────────────────────────── Static Web App (React Frontend) ──────────────
// Azure Static Web Apps: FREE forever (100GB bandwidth, custom domain, SSL)
resource staticWebApp 'Microsoft.Web/staticSites@2023-01-01' = {
  name: '${appName}-ui'
  location: 'eastasia'   // SWA supported regions differ
  sku: {
    name: 'Free'    // FREE TIER — forever
    tier: 'Free'
  }
  properties: {
    repositoryUrl: 'https://github.com/your-org/market-intelligence-platform'
    branch:        'main'
    buildProperties: {
      appLocation:        'frontend'
      outputLocation:     'dist'
      appBuildCommand:    'npm ci && npm run build'
    }
  }
}

// ─────────────────────────────── Outputs ─────────────────────────────────────
output apiUrl string        = 'https://${containerApp.properties.configuration.ingress.fqdn}'
output frontendUrl string   = 'https://${staticWebApp.properties.defaultHostname}'
output dbEndpoint string    = useNeonDb ? 'Using Neon.tech (external)' : postgres.properties.fullyQualifiedDomainName
output logWorkspaceId string = logAnalytics.id
