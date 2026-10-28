#!/usr/bin/env bash
set -euo pipefail

release_tag=${1:?Usage: deploy.sh COMMIT_SHA [PUBLIC_IP]}
public_ip=${2:-150.158.179.219}
deploy_root=/home/ubuntu/learning-deploy
source_root=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/../.." && pwd)

python3 "$source_root/deploy/tencent/configure.py" \
  --root "$deploy_root" --ip "$public_ip" --release "$release_tag"
compose=(docker compose --env-file "$deploy_root/.env" -f "$source_root/deploy/tencent/compose.yml")
"${compose[@]}" config --quiet

# Build sequentially to fit the server's 4 GB memory budget.
"${compose[@]}" build backend
"${compose[@]}" build frontend
"${compose[@]}" up -d --wait --wait-timeout 1200 mysql redis clamav

# Only stop the temporary ACME web server created for this deployment.
if docker container inspect learning-acme >/dev/null 2>&1; then
  docker stop learning-acme >/dev/null
fi
"${compose[@]}" up -d --wait --wait-timeout 600 backend frontend

python3 "$source_root/deploy/tencent/configure.py" \
  --root "$deploy_root" --ip "$public_ip" --release "$release_tag" --finalize
"${compose[@]}" up -d --wait --wait-timeout 600 backend frontend

if [[ -e "$deploy_root/current" && ! -L "$deploy_root/current" ]]; then
  printf 'Refusing to replace a non-symlink current path\n' >&2
  exit 1
fi
ln -sfn "$source_root" "$deploy_root/current"
printf '%s\n' "$release_tag" > "$deploy_root/DEPLOYED_COMMIT"

sudo -n install -m 0644 "$source_root/deploy/tencent/learning-certificate.service" /etc/systemd/system/learning-certificate.service
sudo -n install -m 0644 "$source_root/deploy/tencent/learning-certificate.timer" /etc/systemd/system/learning-certificate.timer
sudo -n systemctl daemon-reload
sudo -n systemctl enable --now learning-certificate.timer

"${compose[@]}" ps
curl --fail --silent --show-error --connect-timeout 5 --max-time 20 \
  --resolve "$public_ip:443:127.0.0.1" "https://$public_ip/healthz"
printf 'Deployment ready: https://%s\n' "$public_ip"
