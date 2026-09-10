#!/usr/bin/env bash
# Read the answer-graded consumer-group pending count without printing message IDs or payloads.
set -euo pipefail

for command_name in redis-cli date; do
  command -v "$command_name" >/dev/null 2>&1 || { echo "缺少命令: $command_name" >&2; exit 69; }
done

host="${REDIS_HOST:-localhost}"
port="${REDIS_PORT:-6379}"
stream="${W0_REDIS_STREAM:-learning:stream:answer-graded}"
group="${W0_REDIS_GROUP:-wrong-book-group}"
redis_args=(--raw -h "$host" -p "$port")
if [ "${REDIS_TLS:-false}" = "true" ]; then
  redis_args+=(--tls)
fi
if [ -n "${REDIS_PASSWORD_FILE:-}" ]; then
  [ -r "$REDIS_PASSWORD_FILE" ] || { echo "Redis 受控凭据文件不可读" >&2; exit 66; }
  REDISCLI_AUTH="$(tr -d '\r\n' < "$REDIS_PASSWORD_FILE")"
  export REDISCLI_AUTH
fi

pending_output="$(redis-cli "${redis_args[@]}" XPENDING "$stream" "$group" 2>/dev/null)" || {
  echo "无法读取 Redis Stream consumer group" >&2
  exit 70
}
pending_count="$(printf '%s\n' "$pending_output" | sed -n '1p')"
case "$pending_count" in
  ''|*[!0-9]*) echo "Redis pending 结果格式无效" >&2; exit 65 ;;
esac
at="$(date -u '+%Y-%m-%dT%H:%M:%SZ')"
printf 'REDIS_PENDING_EVIDENCE at=%s pending=%s\n' "$at" "$pending_count"

if [ "$pending_count" -ne 0 ]; then
  echo "Redis Stream pending 非零，禁止进入 W0 删除事务" >&2
  exit 1
fi