# Deployment Guide — Market Intelligence Platform

Multi-agent NSE/MCX trading intelligence system. Pick a deployment path below — all are free tier.

---

## Prerequisites (all platforms)

```bash
# 1. Get free Groq API key (2 min) → https://console.groq.com
# 2. Get free Neon PostgreSQL (2 min) → https://neon.tech
#    Then enable pgvector:
psql $NEON_DB_URL -c "CREATE EXTENSION IF NOT EXISTS vector;"

# 3. Clone the repo
git clone https://github.com/your-org/market-intelligence-platform
cd market-intelligence-platform
cp .env.example .env   # fill in GROQ_API_KEY, POSTGRES_PASSWORD
```

---

## Option A — Local Docker (Development)

```bash
docker compose up -d
# API:     http://localhost:8080
# UI:      http://localhost:8080
# Grafana: http://localhost:3001  (admin / $GRAFANA_PASSWORD)
# Kafka:   http://localhost:8088  (Redpanda console)
```

---

## Option B — OCI Always Free (Production, Recommended)

**Specs:** 4 OCPU ARM + 24 GB RAM + Ollama (no LLM API cost)

```bash
# On OCI VM (Oracle Linux 9):
sudo dnf install -y docker docker-compose-plugin
sudo systemctl enable --now docker && sudo usermod -aG docker $USER

git clone https://github.com/your-org/market-intelligence-platform
cd market-intelligence-platform && cp .env.example .env
# Edit .env: set SPRING_PROFILES_ACTIVE=ollama, POSTGRES_PASSWORD, DOMAIN

docker compose -f deploy/oci/docker-compose.oci.yml up -d
# Open OCI Security List: ports 80, 443
```

Full details → [FREE_TIER_GUIDE.md](FREE_TIER_GUIDE.md#1-oracle-cloud-infrastructure-oci----best-overall)

---

## Option C — Render (Easiest)

```bash
# 1. Push to GitHub
# 2. render.com → New → Blueprint → connect repo (auto-detects render.yaml)
# 3. Set GROQ_API_KEY in Render dashboard
# Done — deploys automatically on every git push
```

- API: `https://mip-api.onrender.com`
- UI:  `https://mip-ui.onrender.com`
- ⚠️  Spins down after 15 min idle (~30s cold start)

---

## Option D — Railway

```bash
npm install -g @railway/cli
railway login && railway link
railway variables set GROQ_API_KEY=your_key
railway up
railway open
```

---

## Option E — GCP Cloud Run

```bash
gcloud auth login
gcloud config set project YOUR_PROJECT_ID
gcloud services enable run.googleapis.com cloudbuild.googleapis.com \
  secretmanager.googleapis.com

echo -n "your-groq-key" | gcloud secrets create groq-api-key --data-file=-
gcloud builds submit --config deploy/gcp/cloudbuild.yaml
```

Frontend → Firebase Hosting (free):
```bash
cd frontend && npm ci && npm run build
firebase deploy --only hosting --project YOUR_PROJECT_ID
```

---

## Option F — AWS (12-month free tier)

```bash
aws cloudformation deploy \
  --template-file deploy/aws/cloudformation.yaml \
  --stack-name mip-stack \
  --parameter-overrides \
      GroqApiKey="your-groq-key" \
      DBPassword="StrongP@ss123" \
      KeyPairName="your-ec2-keypair" \
  --capabilities CAPABILITY_IAM \
  --region ap-south-1

# Get URL:
aws cloudformation describe-stacks --stack-name mip-stack \
  --query 'Stacks[0].Outputs[?OutputKey==`APIEndpoint`].OutputValue' \
  --output text
```

---

## Option G — Azure Container Apps

```bash
az login
az group create --name mip-rg --location southeastasia

az deployment group create \
  --resource-group mip-rg \
  --template-file deploy/azure/main.bicep \
  --parameters \
      groqApiKey="your-groq-key" \
      dbPassword="StrongP@ss123" \
      useNeonDb=true \
      neonDbUrl="jdbc:postgresql://ep-xxx.neon.tech/trading_db?sslmode=require"
```

---

## Health Check

```bash
curl https://YOUR_APP_URL/actuator/health
# Expected: {"status":"UP","components":{"db":{"status":"UP"},...}}
```

## API Quick Test

```bash
curl -X POST https://YOUR_APP_URL/api/v1/analyze \
  -H "Content-Type: application/json" \
  -d '{"query":"What is the NIFTY outlook for today?","objective":"INTRADAY"}'
```

## Streaming (SSE)

```bash
curl -X POST https://YOUR_APP_URL/api/v1/analyze/stream \
  -H "Content-Type: application/json" \
  -H "Accept: text/event-stream" \
  -d '{"query":"Analyze BANKNIFTY Iron Condor setup for weekly expiry","objective":"HEDGING"}'
```

---

## Platform Decision Matrix

| Need | Choose |
|---|---|
| Full stack (Kafka + Ollama + monitoring) | **OCI Always Free** |
| Zero-config, just works | **Render** |
| No spin-down, best DX | **Railway** |
| Serverless auto-scale | **GCP Cloud Run** |
| AWS ecosystem | **AWS t2.micro** |
| Enterprise / Azure AD | **Azure Container Apps** |

Full cost/limits guide → [FREE_TIER_GUIDE.md](FREE_TIER_GUIDE.md)
Architecture deep-dive → [ARCHITECTURE.md](ARCHITECTURE.md)
