#!/usr/bin/env bash
# Production gate: refuse plaintext targets, then run the complete Actuator permission matrix.
set -euo pipefail

if [ "$#" -ne 1 ]; then
  echo "用法: PROMETHEUS_ADMIN_JWT_FILE=/secure/admin.jwt PROMETHEUS_USER_JWT_FILE=/secure/user.jwt $0 <https://app.example>" >&2
  exit 64
fi

case "$1" in
  https://*) ;;
  *)
    echo "生产 Prometheus 门禁只接受 https:// 目标" >&2
    exit 64
    ;;
esac

script_dir="$(cd "$(dirname "$0")" && pwd)"
exec "$script_dir/prometheus-scrape-check.sh" "$1"