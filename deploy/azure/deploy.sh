#!/usr/bin/env bash
# ═══════════════════════════════════════════════════════════════════════════════
# Azure Container Apps — Quick Deploy Script
# Usage: ./deploy/azure/deploy.sh
# ═══════════════════════════════════════════════════════════════════════════════
set -euo pipefail

RESOURCE_GROUP="mip-rg"
LOCATION="southeastasia"   # Singapore — closest to India
APP_NAME="mip"
DOCKER_IMAGE="${DOCKER_IMAGE:-ghcr.io/your-org/mip-api:latest}"
GROQ_API_KEY="${GROQ_API_KEY:?Set GROQ_API_KEY env var}"
DB_PASSWORD="${DB_PASSWORD:?Set DB_PASSWORD env var}"
NEON_DB_URL="${NEON_DB_URL:-}"   # Optional: Neon.tech free PostgreSQL

echo "▶  Installing Azure CLI extensions..."
az extension add --name containerapp --upgrade --only-show-errors
az provider register --namespace Microsoft.App --wait
az provider register --namespace Microsoft.OperationalInsights --wait

echo "▶  Creating resource group: ${RESOURCE_GROUP}..."
az group create --name "${RESOURCE_GROUP}" --location "${LOCATION}"

echo "▶  Deploying via Bicep template..."
az deployment group create \
  --resource-group  "${RESOURCE_GROUP}" \
  --template-file   deploy/azure/main.bicep \
  --parameters \
    appName="${APP_NAME}" \
    dockerImage="${DOCKER_IMAGE}" \
    groqApiKey="${GROQ_API_KEY}" \
    dbPassword="${DB_PASSWORD}" \
    useNeonDb="$([ -n "${NEON_DB_URL}" ] && echo true || echo false)" \
    neonDbUrl="${NEON_DB_URL}" \
  --output table

echo ""
echo "✓  Deployment complete!"
echo ""

# Fetch outputs
API_URL=$(az deployment group show \
  --resource-group "${RESOURCE_GROUP}" \
  --name main \
  --query properties.outputs.apiUrl.value \
  --output tsv)

FRONTEND_URL=$(az deployment group show \
  --resource-group "${RESOURCE_GROUP}" \
  --name main \
  --query properties.outputs.frontendUrl.value \
  --output tsv)

echo "API:      ${API_URL}"
echo "Frontend: ${FRONTEND_URL}"
echo ""
echo "Health check:"
curl -s "${API_URL}/actuator/health" | python3 -m json.tool || true
