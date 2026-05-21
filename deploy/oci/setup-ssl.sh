#!/usr/bin/env bash
# ═══════════════════════════════════════════════════════════════════════════════
# Let's Encrypt SSL Setup for OCI VM
# Run AFTER bootstrap.sh and AFTER your domain DNS is pointing to this VM's IP
#
# Prerequisites:
#   1. bootstrap.sh already run
#   2. .env file has DOMAIN= and CERTBOT_EMAIL= set
#   3. DNS A record: yourdomain.com → YOUR_OCI_PUBLIC_IP
#   4. Ports 80 and 443 open in OCI Security List AND VM firewall
#
# Usage:
#   cd /opt/mip && bash deploy/oci/setup-ssl.sh
# ═══════════════════════════════════════════════════════════════════════════════

set -euo pipefail
cd /opt/mip

RED='\033[0;31m'; GREEN='\033[0;32m'; YELLOW='\033[1;33m'; NC='\033[0m'
log()  { echo -e "${GREEN}[SSL] ✓ $*${NC}"; }
warn() { echo -e "${YELLOW}[SSL] ⚠ $*${NC}"; }
die()  { echo -e "${RED}[SSL] ✗ $*${NC}"; exit 1; }

# Load .env
[[ -f .env ]] || die ".env file not found. Copy deploy/oci/.env.oci to .env and fill in values."
source .env

[[ -z "${DOMAIN:-}" ]]         && die "DOMAIN is not set in .env"
[[ -z "${CERTBOT_EMAIL:-}" ]]  && die "CERTBOT_EMAIL is not set in .env"

log "Setting up SSL for domain: ${DOMAIN}"
log "Certificate email: ${CERTBOT_EMAIL}"

# ── 1. Verify DNS ─────────────────────────────────────────────────────────────
PUBLIC_IP=$(curl -s --max-time 5 ifconfig.me || echo "unknown")
RESOLVED_IP=$(dig +short "${DOMAIN}" A 2>/dev/null | tail -1 || echo "unresolved")

log "VM Public IP:      ${PUBLIC_IP}"
log "Domain resolves to: ${RESOLVED_IP}"

if [[ "${RESOLVED_IP}" != "${PUBLIC_IP}" ]]; then
  warn "DNS mismatch! ${DOMAIN} resolves to ${RESOLVED_IP} but VM IP is ${PUBLIC_IP}"
  warn "SSL will fail if DNS is wrong. Continue anyway? (y/N)"
  read -r CONFIRM
  [[ "${CONFIRM}" =~ ^[Yy]$ ]] || die "Aborted. Fix DNS first."
fi

# ── 2. Patch nginx.conf with actual domain ────────────────────────────────────
log "Patching nginx.conf with domain ${DOMAIN}..."
sed -i "s/\\\$DOMAIN/${DOMAIN}/g" deploy/oci/nginx.conf

# ── 3. Temporarily start nginx with HTTP only (for ACME challenge) ────────────
log "Starting nginx in HTTP-only mode for ACME challenge..."
# Create a minimal HTTP-only nginx config
cat > /tmp/nginx-http-only.conf << EOF
server {
    listen 80;
    server_name ${DOMAIN};
    location /.well-known/acme-challenge/ { root /var/www/certbot; }
    location / { return 200 'SSL setup in progress...'; add_header Content-Type text/plain; }
}
EOF

docker compose -f deploy/oci/docker-compose.oci.yml up -d nginx
sleep 3

# Temporarily use HTTP-only config
docker exec mip-nginx cp /etc/nginx/conf.d/default.conf /tmp/default.conf.bak 2>/dev/null || true
docker cp /tmp/nginx-http-only.conf mip-nginx:/etc/nginx/conf.d/default.conf
docker exec mip-nginx nginx -s reload

# ── 4. Obtain certificate ─────────────────────────────────────────────────────
log "Requesting Let's Encrypt certificate..."
docker compose -f deploy/oci/docker-compose.oci.yml run --rm certbot certonly \
  --webroot \
  --webroot-path=/var/www/certbot \
  --email "${CERTBOT_EMAIL}" \
  --agree-tos \
  --no-eff-email \
  --domains "${DOMAIN}" \
  --domains "www.${DOMAIN}" || \
docker compose -f deploy/oci/docker-compose.oci.yml run --rm certbot certonly \
  --webroot \
  --webroot-path=/var/www/certbot \
  --email "${CERTBOT_EMAIL}" \
  --agree-tos \
  --no-eff-email \
  --domains "${DOMAIN}"

# ── 5. Download recommended SSL options ───────────────────────────────────────
log "Downloading SSL best-practice options from Let's Encrypt..."
docker compose -f deploy/oci/docker-compose.oci.yml run --rm certbot \
  certonly --dry-run 2>/dev/null || true

# Download options-ssl-nginx.conf if not already present
if ! docker compose -f deploy/oci/docker-compose.oci.yml run --rm --entrypoint "" certbot \
     test -f /etc/letsencrypt/options-ssl-nginx.conf 2>/dev/null; then
  docker compose -f deploy/oci/docker-compose.oci.yml run --rm --entrypoint "" certbot \
    curl -s https://raw.githubusercontent.com/certbot/certbot/master/certbot-nginx/certbot_nginx/_internal/tls_configs/options-ssl-nginx.conf \
    -o /etc/letsencrypt/options-ssl-nginx.conf || true
  docker compose -f deploy/oci/docker-compose.oci.yml run --rm --entrypoint "" certbot \
    openssl dhparam -out /etc/letsencrypt/ssl-dhparams.pem 2048 || true
fi

# ── 6. Restore full nginx config and reload ───────────────────────────────────
log "Switching to full HTTPS nginx config..."
docker cp /tmp/default.conf.bak mip-nginx:/etc/nginx/conf.d/default.conf 2>/dev/null || \
docker cp deploy/oci/nginx.conf mip-nginx:/etc/nginx/conf.d/default.conf
docker exec mip-nginx nginx -s reload

# ── 7. Setup auto-renewal cron ────────────────────────────────────────────────
log "Setting up certificate auto-renewal..."
(crontab -l 2>/dev/null; echo "0 3 * * * cd /opt/mip && docker compose -f deploy/oci/docker-compose.oci.yml run --rm certbot renew --quiet && docker exec mip-nginx nginx -s reload") | crontab -

log "═══════════════════════════════════════════════════════════"
log " SSL setup complete!"
log " Your app is now live at: https://${DOMAIN}"
log " Certificate auto-renews daily at 3 AM"
log ""
log " Test SSL:  curl -I https://${DOMAIN}/actuator/health"
log " SSL grade: https://www.ssllabs.com/ssltest/analyze.html?d=${DOMAIN}"
log "═══════════════════════════════════════════════════════════"
