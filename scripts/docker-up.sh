#!/usr/bin/env bash

set -Eeuo pipefail

SCRIPT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_DIR="$(cd -- "$SCRIPT_DIR/.." && pwd)"
WAIT_TIMEOUT="${DOCKER_WAIT_TIMEOUT:-900}"

cd "$PROJECT_DIR"

if [[ ! -f .env ]]; then
  echo "错误：缺少 $PROJECT_DIR/.env" >&2
  echo "请先复制 .env.example 为 .env，并填写 DB_PASSWORD 与至少 32 字节的 JWT_SECRET。" >&2
  exit 1
fi

if ! docker info >/dev/null 2>&1; then
  echo "错误：Docker 引擎不可用，请先启动 Docker Desktop。" >&2
  exit 1
fi

echo "正在构建并启动前端、后端、MySQL、Redis 和 ClamAV……"

if ! docker compose --profile app up -d --build --wait --wait-timeout "$WAIT_TIMEOUT"; then
  echo "错误：全栈服务未能在 ${WAIT_TIMEOUT} 秒内全部启动并通过健康检查。" >&2
  docker compose --profile app ps >&2 || true
  exit 1
fi

published_port() {
  local service="$1"
  local container_port="$2"
  local address

  address="$(docker compose --profile app port "$service" "$container_port" | head -n 1)"
  if [[ ! "$address" =~ :([0-9]+)$ ]]; then
    echo "错误：无法取得 $service 的宿主机端口，实际输出：$address" >&2
    return 1
  fi

  printf '%s' "${BASH_REMATCH[1]}"
}

WEB_PORT="$(published_port frontend 8080)"
BACKEND_PORT="$(published_port backend 8080)"

echo
echo "Docker 全栈服务已启动并通过健康检查。"
echo "前端地址：     http://localhost:${WEB_PORT}"
echo "后端地址：     http://localhost:${BACKEND_PORT}"
echo "Swagger 地址： http://localhost:${BACKEND_PORT}/swagger-ui.html"
echo "健康检查地址： http://localhost:${BACKEND_PORT}/actuator/health/readiness"
echo
echo "查看状态：docker compose --profile app ps"
echo "查看日志：docker compose --profile app logs -f backend frontend mysql redis clamav"
