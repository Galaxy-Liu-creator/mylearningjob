#!/usr/bin/env bash
set -euo pipefail
deploy_root=/home/ubuntu/learning-deploy
docker run --rm \
  -v "$deploy_root/certificates:/etc/letsencrypt" \
  -v "$deploy_root/acme-webroot:/var/www/acme" \
  certbot/certbot:v5.4.0 renew --quiet --webroot --webroot-path /var/www/acme
docker compose --env-file "$deploy_root/.env" \
  -f "$deploy_root/current/deploy/tencent/compose.yml" exec -T frontend nginx -s reload
