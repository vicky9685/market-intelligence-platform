#!/usr/bin/env bash
# ═══════════════════════════════════════════════════════════════════════════════
# Zero-Downtime Update Script for OCI Deployment
#
# Usage:
#   cd /opt/mip && bash deploy/oci/update.sh
#   bash deploy/oci/update.sh --branch main
#   bash deploy/oci/update.sh --skip-pull   (rebuild without git pull)
# ═══════════════════════════════════════════════════════════════════════════════

set -euo pipefail
APP_DIR="/opt/mip"
cd "${APP_DIR}"

source .env

GREEN='\033[0;32m'; YELLOW='\033[1;33m'; RED='\033[0;31m'; NC='\033[0m'
log()  { echo -e "${GREEN}[UPDATE] ✓ $*${NC}"; }
warn() { echo -e "${YELLOW}[UPDATE] ⚠ $*${NC}"; }
die()  { echo -e "${RED}[UPDATE] ✗ $*${NC}"; exit 1; }

SKIP_PULL=false
BRANCH="main"

while [[ $# -gt 0 ]]; do
  case $1 in
    --skip-pull)  SKIP_PULL=true; shift ;;
    --branch)     BRANCH="$2"; shift 2 ;;
    *) die "Unknown argument: $1" ;;
  esac
done

# ── 1. Backup before update ───────────────────────────────────────────────────
log "Creating pre-update database backup..."
bash deploy/oci/backup.sh

# ── 2. Pull latest code ───────────────────────────────────────────────────────
if [[ "${SKIP_PULL}" == "false" ]]; then
  log "Pulling latest code from branch: ${BRANCH}..."
  git fetch origin
  git checkout "${BRANCH}"
  git pull origin "${BRANCH}"
  log "Now at: $(git log --oneline -1)"
fi

# ── 3. Build new image ────────────────────────────────────────────────────────
log "Building new Docker image..."
docker compose -f deploy/oci/docker-compose.oci.yml build app

# ── 4. Rolling restart (keep old container up during build) ───────────────────
log "Performing rolling restart..."
docker compose -f deploy/oci/docker-compose.oci.yml up -d --no-deps --remove-orphans app

# ── 5. Health check ───────────────────────────────────────────────────────────
log "Waiting for health check..."
MAX_WAIT=120
ELAPSED=0
until curl -sf http://localhost:8080/actuator/health | grep -q '"UP"'; do
  sleep 5
  ELAPSED=$((ELAPSED+5))
  [[ ${ELAPSED} -ge ${MAX_WAIT} ]] && die "Health check failed after ${MAX_WAIT}s. Check: docker logs mip-api"
  warn "Waiting for app to be ready... (${ELAPSED}s)"
done

log "App is healthy!"

# ── 6. Reload nginx (pick up any config changes) ──────────────────────────────
docker exec mip-nginx nginx -s reload 2>/dev/null || true

# ── 7. Clean up old images ────────────────────────────────────────────────────
log "Cleaning up dangling images..."
docker image prune -f

log "═══════════════════════════════════════════════════════════"
log " Update complete!"
log " Version: $(git log --oneline -1)"
log " Health:  $(curl -s http://localhost:8080/actuator/health | jq -r .status 2>/dev/null || echo 'check manually')"
log "═══════════════════════════════════════════════════════════"
