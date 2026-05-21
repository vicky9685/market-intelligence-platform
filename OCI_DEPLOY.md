# OCI Free Tier — Complete Deployment Guide
## Market Intelligence Platform (NSE/MCX/Derivatives AI)

> **OCI Always Free Tier is the best free cloud for this platform.**
> Ampere A1.Flex gives you **4 OCPU + 24 GB RAM — forever free**, unlike AWS/Azure which expire after 12 months.
> This is enough to run the full stack: Spring AI API + Ollama LLM + PostgreSQL + Kafka + Nginx + Monitoring.

---

## What You Get (Free, Forever)

| Resource | OCI Free Tier | Notes |
|---|---|---|
| **Compute** | 4 OCPU + 24 GB RAM (Ampere A1.Flex ARM) | Best free VM tier anywhere |
| **Block Storage** | 200 GB total | 100 GB boot + 100 GB extra |
| **Object Storage** | 20 GB | For PostgreSQL backups |
| **Network** | 10 TB outbound/month | More than enough |
| **Public IP** | 2 static IPs | Free |
| **Load Balancer** | 1 × 10 Mbps | Optional |
| **DB (Autonomous)** | 2 × OCPU, 20 GB | Optional (we use Docker PostgreSQL) |

---

## Architecture on OCI

```
Internet
    │
    ▼
OCI Public IP (static, free)
    │
    ▼
┌─────────────────────────────────────────────────────────┐
│  VM.Standard.A1.Flex  (4 OCPU · 24 GB RAM · ARM64)     │
│  Oracle Linux 9                                         │
│                                                         │
│  ┌──────────┐    ┌──────────────────────────────────┐   │
│  │  Nginx   │───▶│  Spring Boot API  (port 8080)    │   │
│  │ :80/:443 │    │  • REST endpoints                │   │
│  └──────────┘    │  • SSE streaming                 │   │
│       │          │  • React frontend served         │   │
│       │          └──────────────────────────────────┘   │
│       │                      │                          │
│       │          ┌───────────▼────────────┐             │
│       │          │  PostgreSQL + pgvector │             │
│       │          │  (port 5432, internal) │             │
│       │          └────────────────────────┘             │
│       │                      │                          │
│       │          ┌───────────▼────────────┐             │
│       │          │  Kafka + Zookeeper     │             │
│       │          │  (internal only)       │             │
│       │          └────────────────────────┘             │
│       │                                                 │
│       │          ┌────────────────────────┐             │
│       └─────────▶│  Grafana  (/grafana/)  │             │
│                  └────────────────────────┘             │
│                                                         │
│  ┌──────────────────────────────────────────────────┐   │
│  │  Ollama (native ARM service, port 11434)         │   │
│  │  Model: llama3.2:3b (2GB) or llama3.1:8b (5GB)  │   │
│  └──────────────────────────────────────────────────┘   │
└─────────────────────────────────────────────────────────┘
```

---

## Step-by-Step Deployment

### Step 1: Create OCI Account

1. Go to **[oracle.com/cloud/free](https://oracle.com/cloud/free)**
2. Click **Start for Free**
3. Sign up — requires a **credit card for verification** but is **not charged** for Always Free resources
4. Select your home region: **`ap-mumbai-1`** (lowest latency to NSE/MCX in India)

> ⚠️ **Your home region is permanent — choose carefully.** `ap-mumbai-1` gives ~5ms latency to Indian exchanges.

---

### Step 2: Create the VM (Ampere A1.Flex)

#### Option A — OCI Console (Beginner)

1. Log in to **[cloud.oracle.com](https://cloud.oracle.com)**
2. Navigate: **Compute → Instances → Create Instance**
3. Configure:
   - **Name:** `mip-server`
   - **Image:** Oracle Linux 9 (ARM/Ampere)
   - **Shape:** `VM.Standard.A1.Flex`
     - OCPU: **4**
     - Memory: **24 GB**
   - **Networking:** Create new VCN or use existing
   - **SSH Keys:** Upload your `~/.ssh/id_rsa.pub` or `id_ed25519.pub`
   - **Boot Volume:** 100 GB
4. Click **Create**

> 💡 **Ampere A1 availability:** Sometimes A1 shows "out of capacity." Retry at different times (early morning IST usually works) or try a different availability domain.

#### Option B — Terraform (Advanced, Recommended)

```bash
# Install Terraform
brew install terraform        # macOS
# or: https://developer.hashicorp.com/terraform/downloads

# Set up OCI API key
mkdir -p ~/.oci
oci setup config              # Follow prompts

# Deploy infrastructure
cd market-intelligence-platform/deploy/oci/terraform
cp terraform.tfvars.example terraform.tfvars
nano terraform.tfvars         # Fill in your OCI credentials

terraform init
terraform plan                # Review what will be created
terraform apply               # Type 'yes' to confirm

# Get your VM's public IP
terraform output vm_public_ip
```

---

### Step 3: Configure OCI Security List

The VM firewall is not enough — OCI has a separate network-level security list.

1. In OCI Console → **Networking → Virtual Cloud Networks → Your VCN**
2. Click **Security Lists → Default Security List**
3. Add **Ingress Rules:**

| Source CIDR | Protocol | Port | Description |
|---|---|---|---|
| 0.0.0.0/0 | TCP | 22 | SSH |
| 0.0.0.0/0 | TCP | 80 | HTTP |
| 0.0.0.0/0 | TCP | 443 | HTTPS |
| 0.0.0.0/0 | TCP | 8080 | API direct (optional, for testing) |

If using Terraform, this is done automatically by `main.tf`.

---

### Step 4: SSH Into the VM

```bash
# Get public IP from OCI Console or Terraform output
VM_IP=<your_vm_public_ip>

ssh -i ~/.ssh/id_rsa opc@${VM_IP}
# username is always 'opc' on Oracle Linux
```

---

### Step 5: Run the Bootstrap Script

```bash
# On the VM (as opc user):

# Clone your repo first (or use bootstrap.sh's REPO_URL)
REPO_URL="https://github.com/YOUR_USERNAME/market-intelligence-platform.git"

# Download and run bootstrap (one command)
curl -fsSL https://raw.githubusercontent.com/YOUR_USERNAME/market-intelligence-platform/main/deploy/oci/bootstrap.sh \
  | REPO_URL="${REPO_URL}" OLLAMA_MODEL="llama3.2:3b" sudo bash

# OR if you've already cloned the repo:
cd /opt/mip
sudo bash deploy/oci/bootstrap.sh
```

The bootstrap script (~10 minutes) will:
- Install Docker Engine + Compose plugin
- Configure firewall
- Install Ollama natively (ARM-optimised)
- Pull `llama3.2:3b` model in background
- Create systemd service for auto-restart
- Create swap space (safety net)
- Do a first docker compose launch

---

### Step 6: Configure Your Environment

```bash
# Edit the .env file
nano /opt/mip/.env
```

**Minimum required settings:**

```env
DOMAIN=mip.yourdomain.com          # Your domain pointing to VM public IP
CERTBOT_EMAIL=your@email.com       # For SSL certificate
POSTGRES_PASSWORD=strong_password  # Generate: openssl rand -base64 32
GRAFANA_PASSWORD=grafana_password
OLLAMA_MODEL=llama3.2:3b
```

**If you don't have a domain (testing):**
```env
DOMAIN=<your_vm_public_ip>         # Won't get SSL, but HTTP works fine
```

---

### Step 7: Start the Application

```bash
cd /opt/mip

# Start the full stack
docker compose -f deploy/oci/docker-compose.oci.yml up -d

# Check all containers are running
docker compose -f deploy/oci/docker-compose.oci.yml ps

# Watch logs
docker compose -f deploy/oci/docker-compose.oci.yml logs -f

# Health check
curl http://localhost:8080/actuator/health
```

**Expected output after ~2 minutes:**
```
{"status":"UP","components":{"db":{"status":"UP"},"kafka":{"status":"UP"}}}
```

---

### Step 8: Set Up SSL (HTTPS)

> **Prerequisite:** Your domain DNS A record must point to the VM's public IP.
> DNS propagation takes 5–30 minutes.

```bash
# Verify DNS first
dig +short yourdomain.com A
# Should return your VM's public IP

# Run SSL setup
cd /opt/mip
bash deploy/oci/setup-ssl.sh
```

After SSL setup, your app is available at:
- **`https://yourdomain.com`** — React dashboard
- **`https://yourdomain.com/api/v1/confidence/summary`** — API
- **`https://yourdomain.com/grafana/`** — Monitoring

---

### Step 9: Set Up Automated Backups

```bash
# Configure OCI CLI (needed for Object Storage backups)
oci setup config
# Follow prompts — use same credentials as Terraform

# Test backup manually
bash /opt/mip/deploy/oci/backup.sh

# Schedule daily backup at 2 AM IST
(crontab -l 2>/dev/null; echo "30 20 * * * bash /opt/mip/deploy/oci/backup.sh >> /var/log/mip-backup.log 2>&1") | crontab -l
# Note: 20:30 UTC = 02:00 AM IST
```

---

## Verification Checklist

Run these commands after deployment:

```bash
# 1. All containers healthy
docker compose -f /opt/mip/deploy/oci/docker-compose.oci.yml ps
# Expected: all containers "Up" with (healthy) status

# 2. API health
curl http://localhost:8080/actuator/health | jq .
# Expected: {"status":"UP"}

# 3. Confidence API
curl "http://localhost:8080/api/v1/confidence/summary?vix=15&regime=TRENDING" | jq .
# Expected: JSON with portfolioConfidencePct, topStrategies etc.

# 4. Market timing
curl "http://localhost:8080/api/v1/market/timing" | jq .
# Expected: JSON with currentSession, nseOpen, mcxOpen etc.

# 5. Ollama model
curl http://localhost:11434/api/tags | jq '.models[].name'
# Expected: "llama3.2:3b" or "llama3.1:8b"

# 6. SSE stream (wait 5 sec then Ctrl+C)
curl -N http://localhost:8080/api/v1/market/timing/stream

# 7. HTTPS (after SSL setup)
curl -I https://yourdomain.com/actuator/health
# Expected: HTTP/2 200
```

---

## Resource Usage on OCI A1

| Service | RAM | CPU | Disk |
|---|---|---|---|
| Spring Boot API | ~1.5 GB | 0.5–1 OCPU | — |
| PostgreSQL + pgvector | ~512 MB | 0.2 OCPU | 5–20 GB |
| Kafka + Zookeeper | ~1 GB | 0.2 OCPU | 2–5 GB |
| Ollama (llama3.2:3b) | ~2 GB | 1–2 OCPU (inference) | 2 GB |
| Ollama (llama3.1:8b) | ~5 GB | 2–3 OCPU (inference) | 5 GB |
| Nginx | ~50 MB | minimal | — |
| Prometheus + Grafana | ~512 MB | minimal | 1–5 GB |
| **Total (3b model)** | **~6 GB** | **~2–3 OCPU** | **~25 GB** |
| **Available** | **24 GB** | **4 OCPU** | **100 GB** |
| **Headroom** | **~18 GB** | **~1–2 OCPU** | **~75 GB** |

✅ **You have plenty of headroom** — the A1 handles this stack with room to spare.

---

## Useful Commands

```bash
# View all container logs
docker compose -f /opt/mip/deploy/oci/docker-compose.oci.yml logs -f

# View specific service logs
docker compose -f /opt/mip/deploy/oci/docker-compose.oci.yml logs -f app
docker compose -f /opt/mip/deploy/oci/docker-compose.oci.yml logs -f ollama

# Restart specific service
docker compose -f /opt/mip/deploy/oci/docker-compose.oci.yml restart app

# Stop everything
docker compose -f /opt/mip/deploy/oci/docker-compose.oci.yml down

# Update to latest code
bash /opt/mip/deploy/oci/update.sh

# Check Ollama models
ollama list

# Chat with Ollama directly (test)
ollama run llama3.2:3b "Analyze NSE market opening: SGX Nifty +0.5%, VIX 14"

# PostgreSQL shell
docker exec -it mip-postgres psql -U trading -d trading_db

# System resource usage
htop          # CPU/RAM overview
docker stats  # Per-container resource usage
df -h         # Disk usage

# Firewall status
sudo firewall-cmd --list-all

# Systemd service status
systemctl status mip
journalctl -u mip -f
```

---

## Switching LLM Models

```bash
# Pull a different model
ollama pull llama3.1:8b          # Better quality, 5GB RAM
ollama pull mistral:7b           # Good alternative
ollama pull deepseek-r1:7b       # Reasoning model

# Update .env to use new model
nano /opt/mip/.env
# Change: OLLAMA_MODEL=llama3.1:8b

# Restart app to pick up new model
docker compose -f /opt/mip/deploy/oci/docker-compose.oci.yml restart app

# Or switch to Groq API (free, no local compute needed)
nano /opt/mip/.env
# Change: SPRING_PROFILES_ACTIVE=groq
# Set:    GROQ_API_KEY=your_groq_api_key
docker compose -f /opt/mip/deploy/oci/docker-compose.oci.yml restart app
```

---

## Monitoring

Access Grafana at `https://yourdomain.com/grafana/`
- **Username:** admin
- **Password:** value of `GRAFANA_PASSWORD` in `.env`

Add Prometheus data source:
- URL: `http://prometheus:9090`

Import dashboard:
- Spring Boot dashboard ID: **11378** (JVM micrometer)
- Node Exporter dashboard ID: **1860** (system resources)

---

## Troubleshooting

### App won't start
```bash
docker compose -f /opt/mip/deploy/oci/docker-compose.oci.yml logs app | tail -50
# Common causes: wrong POSTGRES_PASSWORD, Kafka not ready, Ollama not started
```

### Out of memory
```bash
free -h
docker stats --no-stream
# Solution: switch to llama3.2:3b (uses 2GB vs 5GB for 8b)
# Or: reduce JAVA_OPTS Xmx to -Xmx2g
```

### Ollama slow / not responding
```bash
systemctl status ollama
curl http://localhost:11434/api/tags
# If model not loaded yet: tail -f /var/log/ollama-pull.log
```

### SSL certificate issues
```bash
# Check certificate status
docker compose -f /opt/mip/deploy/oci/docker-compose.oci.yml run --rm certbot certificates
# Renew manually
docker compose -f /opt/mip/deploy/oci/docker-compose.oci.yml run --rm certbot renew
docker exec mip-nginx nginx -s reload
```

### Port not accessible from internet
```bash
# Check OCI Security List (most common issue)
# Console → Networking → VCN → Security Lists → Verify ingress rules

# Check VM firewall
sudo firewall-cmd --list-ports
# Should show 80/tcp, 443/tcp, 8080/tcp
```

### A1 capacity not available
```bash
# OCI A1 regions with best availability:
# - ap-singapore-1 (Singapore, close to India)
# - us-ashburn-1 (US East, highest availability)
# - eu-frankfurt-1 (Europe)
# You can change region but Mumbai gives best latency to NSE/MCX
```

---

## Cost Summary

| Resource | Cost |
|---|---|
| VM.Standard.A1.Flex (4 OCPU/24GB) | **$0/month — always free** |
| 100 GB Boot Volume | **$0/month — always free** |
| Object Storage (20 GB) | **$0/month — always free** |
| Public IP | **$0/month — always free** |
| Ollama (local LLM) | **$0 — no API cost** |
| Groq API (optional) | **$0 — 14,400 req/day free** |
| **Total** | **$0/month** |

> The only cost is your domain name (~₹800–1,200/year from GoDaddy/Namecheap), which is optional — you can use the public IP directly.

---

*Deployment files: `deploy/oci/` · Guide version: 1.0 · Platform: OCI Always Free Tier*
