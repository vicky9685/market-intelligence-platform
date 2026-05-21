#!/usr/bin/env bash
# ═══════════════════════════════════════════════════════════════════════════════
# OCI Always-Free Tier — Full Stack Bootstrap
# VM: Ampere A1.Flex · 4 OCPU · 24 GB RAM · Oracle Linux 9 · ARM64
#
# Run ONCE after first SSH login as opc:
#   chmod +x bootstrap.sh && sudo bash bootstrap.sh
#
# What this does:
#   1. System updates + required packages
#   2. Docker Engine + Compose plugin (latest)
#   3. Firewall rules (80 / 443 / 8080)
#   4. Git clone your repo
#   5. Install Ollama natively (ARM-optimised, faster than Docker on A1)
#   6. Pull llama3.1:8b or llama3.2:3b model
#   7. Install systemd service for auto-restart
#   8. First-run docker compose
# ═══════════════════════════════════════════════════════════════════════════════

set -euo pipefail

# ── Config ────────────────────────────────────────────────────────────────────
REPO_URL="${REPO_URL:-https://github.com/YOUR_USERNAME/market-intelligence-platform.git}"
APP_DIR="/opt/mip"
OLLAMA_MODEL="${OLLAMA_MODEL:-llama3.2:3b}"   # 3b fits in 4GB; use llama3.1:8b if you want more power
OPC_USER="opc"

RED='\033[0;31m'; GREEN='\033[0;32m'; YELLOW='\033[1;33m'; NC='\033[0m'
log()  { echo -e "${GREEN}[$(date +%H:%M:%S)] ✓ $*${NC}"; }
warn() { echo -e "${YELLOW}[$(date +%H:%M:%S)] ⚠ $*${NC}"; }
die()  { echo -e "${RED}[$(date +%H:%M:%S)] ✗ $*${NC}"; exit 1; }

[[ $EUID -ne 0 ]] && die "Run as root: sudo bash bootstrap.sh"

# ── 1. System Update ──────────────────────────────────────────────────────────
log "Updating system packages..."
dnf update -y -q
dnf install -y -q git curl wget unzip htop tmux nc jq net-tools

# ── 2. Docker Engine ──────────────────────────────────────────────────────────
log "Installing Docker Engine..."
dnf config-manager --add-repo https://download.docker.com/linux/rhel/docker-ce.repo
dnf install -y -q docker-ce docker-ce-cli containerd.io docker-compose-plugin
systemctl enable --now docker
usermod -aG docker ${OPC_USER}
log "Docker $(docker --version | cut -d' ' -f3) installed"

# ── 3. Firewall ───────────────────────────────────────────────────────────────
log "Opening firewall ports 80, 443, 8080..."
firewall-cmd --permanent --add-port=80/tcp
firewall-cmd --permanent --add-port=443/tcp
firewall-cmd --permanent --add-port=8080/tcp
firewall-cmd --permanent --add-port=9090/tcp    # Prometheus (internal only — remove after setup)
firewall-cmd --permanent --add-port=3001/tcp    # Grafana  (internal only — remove after setup)
firewall-cmd --reload
# OCI Security List must also allow 80, 443 — done in OCI Console (see OCI_DEPLOY.md)
log "Firewall configured. Remember to also open ports in OCI Security List!"

# ── 4. Clone repo ─────────────────────────────────────────────────────────────
log "Cloning repository..."
if [[ -d "${APP_DIR}/.git" ]]; then
  warn "Repo already exists at ${APP_DIR}, pulling latest..."
  git -C "${APP_DIR}" pull
else
  git clone "${REPO_URL}" "${APP_DIR}"
fi
chown -R ${OPC_USER}:${OPC_USER} "${APP_DIR}"

# ── 5. Ollama (native ARM — faster than container on A1) ──────────────────────
log "Installing Ollama (native ARM64)..."
curl -fsSL https://ollama.ai/install.sh | sh
systemctl enable --now ollama
sleep 5

# Pull the model in background (takes 5-15 min depending on model size)
log "Pulling Ollama model: ${OLLAMA_MODEL} (this runs in background)..."
nohup ollama pull "${OLLAMA_MODEL}" > /var/log/ollama-pull.log 2>&1 &
OLLAMA_PULL_PID=$!
log "Model pull PID: ${OLLAMA_PULL_PID}. Track with: tail -f /var/log/ollama-pull.log"

# ── 6. Environment file ───────────────────────────────────────────────────────
if [[ ! -f "${APP_DIR}/.env" ]]; then
  log "Creating .env from OCI template..."
  cp "${APP_DIR}/deploy/oci/.env.oci" "${APP_DIR}/.env"
  warn "⚠ IMPORTANT: Edit ${APP_DIR}/.env and set your real passwords and API keys!"
  warn "   Run: nano ${APP_DIR}/.env"
else
  log ".env already exists — skipping copy"
fi

# ── 7. Systemd service ────────────────────────────────────────────────────────
log "Installing MIP systemd service..."
cat > /etc/systemd/system/mip.service << 'SYSTEMD'
[Unit]
Description=Market Intelligence Platform
Requires=docker.service ollama.service
After=docker.service ollama.service network-online.target

[Service]
Type=oneshot
RemainAfterExit=yes
WorkingDirectory=/opt/mip
EnvironmentFile=/opt/mip/.env
ExecStart=/usr/bin/docker compose -f deploy/oci/docker-compose.oci.yml up -d --remove-orphans
ExecStop=/usr/bin/docker compose -f deploy/oci/docker-compose.oci.yml down
ExecReload=/usr/bin/docker compose -f deploy/oci/docker-compose.oci.yml pull && \
           /usr/bin/docker compose -f deploy/oci/docker-compose.oci.yml up -d --remove-orphans
TimeoutStartSec=300
TimeoutStopSec=60
Restart=on-failure
RestartSec=30
StandardOutput=journal
StandardError=journal

[Install]
WantedBy=multi-user.target
SYSTEMD
systemctl daemon-reload
systemctl enable mip.service
log "Systemd service installed. Auto-starts on reboot."

# ── 8. OCI Object Storage CLI (for backups) ───────────────────────────────────
log "Installing OCI CLI..."
dnf install -y -q python3-pip
pip3 install oci-cli -q
log "OCI CLI installed. Configure with: oci setup config"

# ── 9. Swap file (safety net for OOM) ────────────────────────────────────────
if ! swapon --show | grep -q /swapfile; then
  log "Creating 4GB swap file..."
  dd if=/dev/zero of=/swapfile bs=1M count=4096 status=none
  chmod 600 /swapfile
  mkswap /swapfile -q
  swapon /swapfile
  echo '/swapfile none swap sw 0 0' >> /etc/fstab
  log "Swap enabled: $(free -h | grep Swap)"
fi

# ── 10. First launch ──────────────────────────────────────────────────────────
log "Starting application stack..."
warn "Waiting for Ollama model pull to finish before starting app..."
wait "${OLLAMA_PULL_PID}" || warn "Model pull already done or running in background"

cd "${APP_DIR}"
sudo -u "${OPC_USER}" docker compose -f deploy/oci/docker-compose.oci.yml up -d --build

log "═══════════════════════════════════════════════════════════"
log " Bootstrap complete!"
log ""
log " Next steps:"
log "   1. Edit /opt/mip/.env (set passwords, domain, API keys)"
log "   2. Set up SSL:  bash /opt/mip/deploy/oci/setup-ssl.sh"
log "   3. Check logs:  docker compose -f /opt/mip/deploy/oci/docker-compose.oci.yml logs -f"
log "   4. Health:      curl http://localhost:8080/actuator/health"
log ""
log " Public IP:  $(curl -s ifconfig.me)"
log "═══════════════════════════════════════════════════════════"
