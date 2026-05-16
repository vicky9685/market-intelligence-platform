# Free-Tier Cloud Deployment Guide
## Market Intelligence Platform — NSE/MCX Trading Intelligence System

> **TL;DR:** Start with **OCI Always Free** (best specs, truly free forever) or **Render** (easiest, zero config). Use **Groq** for LLM on any constrained platform.

---

## Platform Comparison Matrix

| Platform | Compute | RAM | Storage | DB | Free Duration | Best For |
|---|---|---|---|---|---|---|
| **OCI Always Free** | 4 OCPU (ARM) | **24 GB** | 200 GB | ❌ (use Neon) | ♾️ Forever | Full stack w/ Ollama |
| **Render** | 0.1 CPU | 512 MB | ❌ | 1 GB PG | ♾️ Forever* | Quick demo |
| **Railway** | Shared | 512 MB | ❌ | Add-on | $5 credit/mo | Dev/staging |
| **GCP Cloud Run** | 1 vCPU | 1 GB | ❌ | ❌ (Neon) | 2M req/mo | Serverless prod |
| **AWS Free Tier** | t2.micro | 1 GB | 20 GB EBS | 20 GB RDS | 12 months | AWS ecosystem |
| **Azure Container Apps** | 0.5 vCPU | 1 GB | ❌ | ❌ (Neon) | 180K vCPU-sec/mo | Azure ecosystem |

*Render free web services spin down after 15 min inactivity (cold start ~30s)

---

## 1. Oracle Cloud Infrastructure (OCI) — ⭐ Best Overall

### What You Get (Forever Free)
- **VM.Standard.A1.Flex** — up to **4 OCPU + 24 GB RAM** (ARM Ampere)
- **200 GB block storage** (boot volume)
- **10 GB object storage**
- **2 Autonomous Database instances** (but use Neon for pgvector support)
- **10 TB outbound data transfer/month**

### MIP Stack on OCI
```
┌─────────────────────────────────── OCI VM (4 OCPU, 24GB) ──────────────────────────────────┐
│  Nginx (443/SSL)  →  Spring Boot API (8080)  →  PostgreSQL (pgvector, 5432)                │
│  Ollama (11434)       Kafka (29092)               Prometheus (9090)  Grafana (3001)         │
└─────────────────────────────────────────────────────────────────────────────────────────────┘
```
**LLM:** Ollama + Llama 3.1 8B (~5 GB RAM). Runs fully local — zero LLM API cost.

### Setup Steps
```bash
# 1. Create OCI account → oracle.com/cloud/free
# 2. Launch VM.Standard.A1.Flex (select max: 4 OCPU, 24GB)
#    OS: Oracle Linux 9 or Ubuntu 22.04

# 3. SSH into VM
ssh -i ~/.ssh/oci_key opc@<PUBLIC_IP>

# 4. Install Docker
sudo dnf install -y docker docker-compose-plugin   # Oracle Linux
# or: sudo apt install -y docker.io docker-compose-plugin  # Ubuntu
sudo systemctl enable --now docker
sudo usermod -aG docker $USER && newgrp docker

# 5. Open firewall ports (OCI Security List + OS firewall)
sudo firewall-cmd --permanent --add-port=80/tcp
sudo firewall-cmd --permanent --add-port=443/tcp
sudo firewall-cmd --reload
# In OCI Console → VCN → Security Lists → add TCP 80, 443

# 6. Clone & configure
git clone https://github.com/your-org/market-intelligence-platform
cd market-intelligence-platform
cp .env.example .env
# Edit .env: set POSTGRES_PASSWORD, GRAFANA_PASSWORD, DOMAIN

# 7. Deploy
docker compose -f deploy/oci/docker-compose.oci.yml up -d

# 8. Ollama pulls Llama 3.1 8B on first start (~5GB, takes a few minutes)
docker logs mip-ollama -f

# 9. SSL cert (replace YOUR_DOMAIN with actual domain)
docker compose -f deploy/oci/docker-compose.oci.yml run --rm certbot \
  certonly --webroot -w /var/www/certbot \
  -d YOUR_DOMAIN --email your@email.com --agree-tos
docker compose -f deploy/oci/docker-compose.oci.yml restart nginx
```

### Memory Budget (24 GB)
| Service | RAM |
|---|---|
| Spring Boot API | 3 GB (Xmx3g) |
| Ollama + Llama 3.1 8B | 8 GB (quantized) |
| PostgreSQL + pgvector | 1 GB |
| Kafka + Zookeeper | 2 GB |
| Prometheus + Grafana | 512 MB |
| Nginx | 64 MB |
| **OS + buffers** | **~2 GB** |
| **Available headroom** | **~7.5 GB** |

### Gotchas
- ARM (aarch64) architecture — ensure Docker images have `linux/arm64` support (our Dockerfile uses `eclipse-temurin:21-jdk` which is multi-arch ✓)
- OCI Security Lists AND OS-level `firewalld` both need port rules — new users often miss the OS firewall
- Domain required for Let's Encrypt SSL — use a free subdomain from `duckdns.org` if needed
- Ollama first-pull takes 10–15 min on slow connections

---

## 2. Render — Easiest Deploy

### What You Get (Forever Free)
- **1 Web Service**: 0.1 CPU, 512 MB RAM
- **1 PostgreSQL**: 1 GB storage (expires after **90 days** — then $7/mo)
- **Static Sites**: unlimited, always free
- **Spin-down**: services sleep after 15 min idle → ~30s cold start

### MIP Stack on Render
```
GitHub push → Render auto-builds Docker → mip-api (512MB) + Groq API
Static site (React) → Render CDN (free, always on)
PostgreSQL → Render managed (free 90 days) or Neon.tech (free forever)
```
**LLM:** Groq API (free 14,400 req/day) — Ollama won't fit in 512 MB.

### Setup Steps
```bash
# 1. Push code to GitHub

# 2. render.com → New → Blueprint → connect repo
#    Render auto-detects render.yaml

# 3. Set environment variables in Render dashboard:
#    GROQ_API_KEY = <your groq key from console.groq.com>

# 4. For PostgreSQL with pgvector:
#    After DB creates, connect and run:
psql $DATABASE_URL -c "CREATE EXTENSION IF NOT EXISTS vector;"

# 5. Deploy — takes ~5 min for Docker build
```

### Gotchas
- **512 MB RAM is tight** — `-Xmx400m` is set in render.yaml; avoid loading all 7 RAG docs at once
- **Free PostgreSQL expires after 90 days** — migrate to Neon.tech free tier before expiry
- **Cold starts** — first request after idle takes ~30s; not suitable for real-time ticking data
- **No persistent disk** — all file writes are ephemeral; use object storage for any file persistence
- **Build minutes** — 500 free/month; Docker builds consume ~3–5 min each

### Neon.tech Free PostgreSQL (Better Alternative)
```bash
# neon.tech → Create project → Copy connection string
# Supports pgvector, 10 GB storage, 3 GB RAM, always-on
# Set in Render: SPRING_DATASOURCE_URL=jdbc:postgresql://ep-xxx.neon.tech/trading_db?sslmode=require
```

---

## 3. Railway — Best Developer Experience

### What You Get
- **$5 credit/month** (≈ 500 hours of 512 MB service)
- **Usage-based pricing** after credits — very cheap for low traffic
- **No spin-down** (unlike Render free tier)
- PostgreSQL add-on available

### MIP Stack on Railway
```
GitHub → Railway auto-deploy → Spring Boot (railway.toml) + Groq
PostgreSQL plugin → Railway managed DB
```

### Setup Steps
```bash
# 1. Install Railway CLI
npm install -g @railway/cli

# 2. Login and link project
railway login
railway link   # or: railway init

# 3. Set environment variables
railway variables set GROQ_API_KEY=<your_key>
railway variables set POSTGRES_PASSWORD=<strong_password>

# 4. Add PostgreSQL plugin
#    Railway dashboard → + New → Database → PostgreSQL

# 5. Deploy
railway up

# 6. Get public URL
railway open
```

### Gotchas
- **$5/month credit exhausts** at ~20 req/sec sustained — monitor usage in dashboard
- **No free persistent storage** — use S3-compatible object storage (Cloudflare R2 free tier: 10 GB)
- **512 MB RAM** — same constraint as Render; Groq is the right LLM choice
- `no-kafka` profile is set in railway.toml — event streaming is in-memory only

---

## 4. GCP Cloud Run — Best Serverless

### What You Get (Forever Free)
- **2 million requests/month**
- **360,000 GB-seconds RAM/month** (≈ 1 GB × 100 hours)
- **180,000 vCPU-seconds/month**
- **Scale-to-zero** — pay nothing when idle
- Firebase Hosting for React frontend (10 GB storage, 10 GB/month transfer — free)

### MIP Stack on GCP
```
Cloud Build → Container Registry → Cloud Run (1Gi, scale-to-zero)
Neon.tech PostgreSQL (external, free)
Secret Manager → GROQ_API_KEY (first 6 active secret versions free)
Firebase Hosting → React SPA
```

### Setup Steps
```bash
# 1. Install gcloud CLI → cloud.google.com/sdk

# 2. Authenticate
gcloud auth login
gcloud config set project YOUR_PROJECT_ID

# 3. Enable APIs
gcloud services enable run.googleapis.com \
  cloudbuild.googleapis.com \
  secretmanager.googleapis.com \
  containerregistry.googleapis.com

# 4. Store secrets
echo -n "your-groq-key" | \
  gcloud secrets create groq-api-key --data-file=-
echo -n "your-db-password" | \
  gcloud secrets create postgres-password --data-file=-

# 5. Build & deploy (uses deploy/gcp/cloudbuild.yaml)
gcloud builds submit --config deploy/gcp/cloudbuild.yaml

# 6. Get URL after first deploy, update _SERVICE_URL in cloudbuild.yaml
gcloud run services describe mip-api --region us-central1 \
  --format 'value(status.url)'

# 7. Deploy frontend to Firebase
cd frontend && npm ci && npm run build
firebase deploy --only hosting --project YOUR_PROJECT_ID
```

### Gotchas
- **Scale-to-zero cold starts** — ~3–5s for JVM; use `--min-instances=1` (breaks free tier budget)
- **Container must start in 4 minutes** — Spring Boot with lazy init is essential
- **No persistent disk** — Cloud Run is stateless; all state in PostgreSQL
- **Kafka not available** — use `no-kafka` profile; events are in-memory
- **Cloud SQL** (GCP's managed PostgreSQL) is NOT free — use Neon.tech instead
- **Artifact Registry** (successor to GCR) has 0.5 GB free storage; older images add up

---

## 5. AWS — Best Ecosystem

### What You Get (12 Months Free)
- **EC2 t2.micro**: 1 vCPU, 1 GB RAM, 750 hours/month
- **RDS db.t3.micro**: 20 GB PostgreSQL, 750 hours/month
- **20 GB EBS** storage
- **15 GB outbound data transfer**
- **1 million Lambda requests** (forever free)
- **S3**: 5 GB storage (12 months)

> ⚠️ AWS free tier **expires after 12 months**. Set billing alerts immediately.

### MIP Stack on AWS
```
EC2 t2.micro → Docker → Spring Boot + Nginx
RDS PostgreSQL (+ pgvector via psql CREATE EXTENSION)
Secrets Manager → GROQ_API_KEY
CloudWatch Logs → 5 GB free/month
```

### Setup Steps
```bash
# 1. Deploy CloudFormation stack
aws cloudformation deploy \
  --template-file deploy/aws/cloudformation.yaml \
  --stack-name mip-stack \
  --parameter-overrides \
      GroqApiKey="your-groq-key" \
      DBPassword="StrongP@ss123" \
      KeyPairName="your-key-pair" \
  --capabilities CAPABILITY_IAM \
  --region ap-south-1   # Mumbai — lowest latency for NSE/MCX

# 2. Get outputs
aws cloudformation describe-stacks \
  --stack-name mip-stack \
  --query 'Stacks[0].Outputs' \
  --output table

# 3. Enable pgvector on RDS
DB_ENDPOINT=$(aws cloudformation describe-stacks \
  --stack-name mip-stack \
  --query 'Stacks[0].Outputs[?OutputKey==`DBEndpoint`].OutputValue' \
  --output text)
psql "postgresql://trading:YOUR_PASS@${DB_ENDPOINT}/trading_db" \
  -c "CREATE EXTENSION IF NOT EXISTS vector;"
```

### Gotchas
- **t2.micro has 1 GB RAM** — `-Xmx700m` leaves ~300 MB for OS; tight but workable
- **RDS pgvector** — Amazon RDS for PostgreSQL 15+ supports `pgvector` natively (install via `CREATE EXTENSION`)
- **12-month expiry** — set a billing alert at $1 to catch any overages before they accumulate
- **ALB is NOT free** — the CloudFormation template includes it but it costs ~$16/month; remove it and use EC2 public IP directly for free
- **Data transfer** — 15 GB free/month is enough for moderate usage; beware video/heavy payloads
- **Mumbai region** (`ap-south-1`) reduces latency for NSE data feeds vs US regions

---

## 6. Azure Container Apps — Best Enterprise Features

### What You Get (Forever Free)
- **180,000 vCPU-seconds/month** (= 0.5 vCPU × ~100 hours/month)
- **360,000 GB-seconds/month** (= 1 GB × ~100 hours/month)
- **Azure Static Web Apps**: forever free (100 GB bandwidth, custom domain, SSL)
- Scale-to-zero included

> ⚠️ PostgreSQL Flexible Server (cheapest: B1ms) costs ~$12–15/month. Use **Neon.tech** instead.

### MIP Stack on Azure
```
Azure Container Apps → Spring Boot (0.5 vCPU, 1Gi)
Neon.tech → PostgreSQL + pgvector (free, external)
Azure Static Web Apps → React SPA (free forever)
Azure Key Vault → Secrets (first 10K operations/month free)
```

### Setup Steps
```bash
# 1. Install Azure CLI
# brew install azure-cli  OR  winget install Microsoft.AzureCLI

# 2. Login & create resource group
az login
az group create --name mip-rg --location southeastasia

# 3. Set environment variables
export GROQ_API_KEY="your-groq-key"
export DB_PASSWORD="StrongP@ss123"
export NEON_DB_URL="jdbc:postgresql://ep-xxx.neon.tech/trading_db?sslmode=require"

# 4. Deploy via Bicep
az deployment group create \
  --resource-group mip-rg \
  --template-file deploy/azure/main.bicep \
  --parameters \
      groqApiKey="$GROQ_API_KEY" \
      dbPassword="$DB_PASSWORD" \
      useNeonDb=true \
      neonDbUrl="$NEON_DB_URL"

# 5. Get API URL
az containerapp show \
  --name mip-api \
  --resource-group mip-rg \
  --query properties.configuration.ingress.fqdn \
  --output tsv
```

### Gotchas
- **Free quota is per-subscription** — shared across all Container Apps in the subscription
- **Scale-to-zero** cold starts are ~5–8s for JVM apps — add a startup probe with 120s timeout
- **No persistent storage** — use Azure Blob Storage (12 months free, 5 GB) for any file needs
- **SSE streaming** — Container Apps supports SSE natively; no special config needed
- **Static Web Apps** deployment requires GitHub Actions integration (free) or manual zip deploy

---

## Free External Services (Use With Any Platform)

### PostgreSQL (pgvector)
| Service | Storage | RAM | pgvector | Free Forever |
|---|---|---|---|---|
| **Neon.tech** | 10 GB | 3 GB | ✅ | ✅ |
| Supabase | 500 MB | Shared | ✅ | ✅ |
| ElephantSQL Tiny | 20 MB | — | ❌ | ✅ |
| Render PostgreSQL | 1 GB | — | ✅ | ❌ (90 days) |

**Recommendation:** **Neon.tech** — supports pgvector, serverless scale-to-zero, 10 GB free, fast.

```bash
# Neon.tech setup
# 1. neon.tech → Create project → Get connection string
# 2. psql $NEON_URL -c "CREATE EXTENSION IF NOT EXISTS vector;"
# 3. Set SPRING_DATASOURCE_URL=jdbc:postgresql://ep-xxx.neon.tech/trading_db?sslmode=require
```

### LLM APIs (Free)
| Provider | Free Quota | Models | Speed |
|---|---|---|---|
| **Groq** | 14,400 req/day | Llama 3.1 70B/8B, Mixtral | ⚡ Ultra-fast |
| Google AI Studio | 1,500 req/day | Gemini 1.5 Flash | Fast |
| Cohere | 1,000 req/month | Command R | Moderate |
| Together AI | $5 free credit | Many open models | Fast |
| Ollama (local) | Unlimited | Llama, Mistral, Phi | Depends on HW |

**Recommendation:** **Groq** — fastest inference, generous free tier, OpenAI-compatible API.

### Object Storage (for backtest results, reports)
| Service | Free Storage | Free Transfer |
|---|---|---|
| Cloudflare R2 | 10 GB | 10 GB/month |
| Backblaze B2 | 10 GB | 1 GB/day |
| AWS S3 | 5 GB | 15 GB (12 mo) |

---

## Recommended Deployment Paths

### Path 1: Zero Cost, Maximum Power
```
OCI Always Free VM → Full docker-compose.oci.yml
  ✓ Ollama (Llama 3.1 8B) — no LLM API costs
  ✓ Full Kafka event streaming
  ✓ PostgreSQL + pgvector on-VM
  ✓ Prometheus + Grafana monitoring
  ✓ Let's Encrypt HTTPS
  Cost: $0/month forever
```

### Path 2: Zero Config, Quick Start
```
Render (backend) + Render Static (frontend) + Neon.tech (DB) + Groq (LLM)
  ✓ Git push → auto-deploy
  ✓ Free SSL, CDN for frontend
  ✓ 90-day free DB (then migrate to Neon)
  Cost: $0/month (with Neon.tech DB)
```

### Path 3: Serverless Scale
```
GCP Cloud Run (backend) + Firebase Hosting (frontend) + Neon.tech (DB) + Groq (LLM)
  ✓ Scale to zero → pay nothing when idle
  ✓ 2M requests/month free
  ✓ Firebase CDN globally distributed
  Cost: $0/month within free tier limits
```

### Path 4: Enterprise Hybrid
```
Azure Container Apps (backend) + Azure Static Web Apps (frontend) + Neon.tech (DB) + Groq (LLM)
  ✓ Enterprise SLA
  ✓ Azure AD integration possible
  ✓ Bicep IaC, repeatable deployments
  Cost: $0/month within free quotas
```

---

## Environment Variables Reference

```bash
# ── Required on all platforms ─────────────────────────────────────────────────
SPRING_PROFILES_ACTIVE=groq        # groq | openai | ollama
POSTGRES_PASSWORD=StrongP@ssword1  # min 12 chars, include special chars

# ── LLM Provider (choose one) ─────────────────────────────────────────────────
GROQ_API_KEY=gsk_...               # console.groq.com — free
OPENAI_API_KEY=sk-...              # platform.openai.com — paid
OLLAMA_BASE_URL=http://ollama:11434  # local Docker service

# ── Database ──────────────────────────────────────────────────────────────────
SPRING_DATASOURCE_URL=jdbc:postgresql://localhost:5432/trading_db
SPRING_DATASOURCE_USERNAME=trading
SPRING_DATASOURCE_PASSWORD=${POSTGRES_PASSWORD}

# ── OCI/Local only ────────────────────────────────────────────────────────────
GRAFANA_PASSWORD=AdminP@ss123
DOMAIN=trading.yourdomain.com      # For Let's Encrypt SSL
OLLAMA_MODEL=llama3.1:8b           # or llama3.2:3b for lighter RAM

# ── Optional ──────────────────────────────────────────────────────────────────
JAVA_OPTS=-Xmx700m -XX:+UseZGC    # Tune per platform RAM
TZ=Asia/Kolkata                    # IST timezone
```

---

## Cost Monitoring & Billing Alerts

### AWS
```bash
aws budgets create-budget \
  --account-id $(aws sts get-caller-identity --query Account --output text) \
  --budget '{
    "BudgetName": "mip-free-tier-alert",
    "BudgetLimit": {"Amount": "1", "Unit": "USD"},
    "BudgetType": "COST",
    "TimeUnit": "MONTHLY"
  }' \
  --notifications-with-subscribers '[{
    "Notification": {"NotificationType":"ACTUAL","ComparisonOperator":"GREATER_THAN","Threshold":80},
    "Subscribers": [{"SubscriptionType":"EMAIL","Address":"your@email.com"}]
  }]'
```

### GCP
```bash
# Cloud Console → Billing → Budgets & Alerts → Create budget
# Set amount: $1, alert at 50% and 100%
```

### Azure
```bash
az consumption budget create \
  --budget-name mip-budget \
  --amount 1 \
  --category Cost \
  --time-grain Monthly \
  --resource-group mip-rg
```

---

## Quick-Start Checklist

- [ ] Choose platform (recommend: OCI for full features, Render for quick start)
- [ ] Get Groq API key at [console.groq.com](https://console.groq.com) (free, 2 min)
- [ ] Create Neon.tech PostgreSQL at [neon.tech](https://neon.tech) (free, 2 min)
- [ ] Enable pgvector: `psql $DB_URL -c "CREATE EXTENSION IF NOT EXISTS vector;"`
- [ ] Push code to GitHub
- [ ] Set environment variables on chosen platform
- [ ] Deploy and check `/actuator/health`
- [ ] Set billing alert at $1 (AWS/GCP/Azure)
- [ ] Access Grafana at `/grafana` (OCI) or configure external monitoring

---

*All listed services are open-source or free-tier at time of writing (May 2026). Free tier limits and availability may change — always verify at the provider's pricing page.*
