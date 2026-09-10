#!/usr/bin/env bash
# Invalidate only the four W0 caches after an approved purge; never flush the Redis database.
set -euo pipefail

if [ "$#" -ne 1 ] || [[ ! "$1" =~ ^[0-9a-f]{64}$ ]]; then
  echo "用法: $0 <approved-manifest-sha256>" >&2
  exit 64
fi
manifest_hash="$1"
host="${REDIS_HOST:-localhost}"
port="${REDIS_PORT:-6379}"
redis_args=(--raw -h "$host" -p "$port")
if [ "${REDIS_TLS:-false}" = "true" ]; then
  redis_args+=(--tls)
fi
if [ -n "${REDIS_PASSWORD_FILE:-}" ]; then
  [ -r "$REDIS_PASSWORD_FILE" ] || { echo "Redis 受控凭据文件不可读" >&2; exit 66; }
  REDISCLI_AUTH="$(tr -d '\r\n' < "$REDIS_PASSWORD_FILE")"
  export REDISCLI_AUTH
fi
command -v redis-cli >/dev/null 2>&1 || { echo "缺少命令: redis-cli" >&2; exit 69; }

caches=(categories studyStats adminOverview adminTrend)
deleted=0
for cache_name in "${caches[@]}"; do
  while IFS= read -r cache_key; do
    [ -n "$cache_key" ] || continue
    affected="$(redis-cli "${redis_args[@]}" UNLINK "$cache_key")"
    case "$affected" in
      ''|*[!0-9]*) echo "Redis UNLINK 结果格式无效" >&2; exit 65 ;;
    esac
    deleted=$((deleted + affected))
  done < <(redis-cli "${redis_args[@]}" --scan --pattern "learning:cache:${cache_name}::*")
done

remaining=0
for cache_name in "${caches[@]}"; do
  while IFS= read -r cache_key; do
    [ -n "$cache_key" ] && remaining=$((remaining + 1))
  done < <(redis-cli "${redis_args[@]}" --scan --pattern "learning:cache:${cache_name}::*")
done
printf 'CACHE_INVALIDATION_EVIDENCE manifest_sha256=%s deleted=%s remaining=%s\n' \
  "$manifest_hash" "$deleted" "$remaining"
[ "$remaining" -eq 0 ] || exit 1