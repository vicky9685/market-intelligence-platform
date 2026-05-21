#!/usr/bin/env bash
# ═══════════════════════════════════════════════════════════════════════════════
# PostgreSQL Backup → OCI Object Storage (Free Tier: 20GB storage included)
#
# Runs daily via cron. Add to crontab:
#   0 2 * * * bash /opt/mip/deploy/oci/backup.sh >> /var/log/mip-backup.log 2>&1
#
# Retention: keeps last 7 daily + 4 weekly backups (auto-cleanup in OCI)
# ═══════════════════════════════════════════════════════════════════════════════

set -euo pipefail

APP_DIR="/opt/mip"
TIMESTAMP=$(date +%Y%m%d_%H%M%S)
BACKUP_FILE="/tmp/mip_backup_${TIMESTAMP}.sql.gz"

source "${APP_DIR}/.env"

log() { echo "[$(date '+%Y-%m-%d %H:%M:%S')] $*"; }

log "Starting backup: ${BACKUP_FILE}"

# ── 1. Dump PostgreSQL ────────────────────────────────────────────────────────
log "Dumping database..."
docker exec mip-postgres pg_dump \
  -U "${POSTGRES_USER:-trading}" \
  -d "${POSTGRES_DB:-trading_db}" \
  --no-password \
  --format=plain \
  | gzip > "${BACKUP_FILE}"

BACKUP_SIZE=$(du -sh "${BACKUP_FILE}" | cut -f1)
log "Dump complete: ${BACKUP_SIZE}"

# ── 2. Upload to OCI Object Storage ──────────────────────────────────────────
if [[ -n "${OCI_BUCKET_NAME:-}" && -n "${OCI_NAMESPACE:-}" ]]; then
  log "Uploading to OCI Object Storage: ${OCI_BUCKET_NAME}..."
  oci os object put \
    --namespace  "${OCI_NAMESPACE}" \
    --bucket-name "${OCI_BUCKET_NAME}" \
    --file        "${BACKUP_FILE}" \
    --name        "postgres/$(date +%Y/%m)/mip_backup_${TIMESTAMP}.sql.gz" \
    --region      "${OCI_REGION:-ap-mumbai-1}" \
    --force
  log "Upload complete."

  # ── 3. Clean up old backups (keep last 30 days) ───────────────────────────
  log "Cleaning up backups older than 30 days..."
  CUTOFF=$(date -d '30 days ago' +%Y-%m-%dT%H:%M:%S 2>/dev/null || \
           date -v-30d +%Y-%m-%dT%H:%M:%S 2>/dev/null || echo "")

  if [[ -n "${CUTOFF}" ]]; then
    oci os object list \
      --namespace   "${OCI_NAMESPACE}" \
      --bucket-name "${OCI_BUCKET_NAME}" \
      --prefix      "postgres/" \
      --region      "${OCI_REGION:-ap-mumbai-1}" \
      --query       "data[?\"time-modified\" < '${CUTOFF}'].name" \
      --output      json 2>/dev/null | \
    jq -r '.[]' | \
    while read -r obj; do
      oci os object delete \
        --namespace   "${OCI_NAMESPACE}" \
        --bucket-name "${OCI_BUCKET_NAME}" \
        --name        "${obj}" \
        --region      "${OCI_REGION:-ap-mumbai-1}" \
        --force 2>/dev/null && log "Deleted old backup: ${obj}"
    done
  fi
else
  warn "OCI_BUCKET_NAME not set — backup saved locally only at ${BACKUP_FILE}"
  # Keep last 5 local backups
  ls -t /tmp/mip_backup_*.sql.gz 2>/dev/null | tail -n +6 | xargs rm -f
fi

# ── 4. Remove local temp file ─────────────────────────────────────────────────
rm -f "${BACKUP_FILE}"
log "Backup complete."

# ── 5. Health summary ─────────────────────────────────────────────────────────
log "Container health:"
docker ps --format "table {{.Names}}\t{{.Status}}" | grep -E "mip-|NAMES" || true
