#!/usr/bin/env bash
# 目标环境 Actuator/Prometheus 受控抓取验证。
# 不接受 JWT 明文参数或环境变量；令牌仅从受控文件读取，脚本不打印令牌或响应正文。
set -euo pipefail

if [ "$#" -ne 1 ]; then
  echo "用法: PROMETHEUS_ADMIN_JWT_FILE=/secure/admin.jwt PROMETHEUS_USER_JWT_FILE=/secure/user.jwt $0 <https://app.example>" >&2
  exit 64
fi

base_url="${1%/}"
admin_file="${PROMETHEUS_ADMIN_JWT_FILE:?必须设置 PROMETHEUS_ADMIN_JWT_FILE}"
user_file="${PROMETHEUS_USER_JWT_FILE:?必须设置 PROMETHEUS_USER_JWT_FILE}"

for token_file in "$admin_file" "$user_file"; do
  if [ ! -r "$token_file" ]; then
    echo "JWT 文件不可读: $token_file" >&2
    exit 66
  fi
done

admin_jwt="$(tr -d '\r\n' < "$admin_file")"
user_jwt="$(tr -d '\r\n' < "$user_file")"
if [ -z "$admin_jwt" ] || [ -z "$user_jwt" ]; then
  echo "JWT 文件不能为空" >&2
  exit 65
fi

work_dir="$(mktemp -d)"
trap 'rm -rf "$work_dir"' EXIT

status_for() {
  local output_file="$1"
  shift
  curl --silent --show-error --connect-timeout 10 --max-time 30 \
    --output "$output_file" --write-out '%{http_code}' "$@"
}

expect_status() {
  local expected="$1"
  local actual="$2"
  local description="$3"
  if [ "$actual" != "$expected" ]; then
    echo "$description：期望 HTTP $expected，实际 $actual" >&2
    exit 1
  fi
}

health_status="$(status_for "$work_dir/health" "$base_url/actuator/health")"
expect_status 200 "$health_status" "匿名 health"

anonymous_status="$(status_for "$work_dir/prometheus-anonymous" "$base_url/actuator/prometheus")"
expect_status 401 "$anonymous_status" "匿名 Prometheus"

user_status="$(status_for "$work_dir/prometheus-user" -H "Authorization: Bearer $user_jwt" "$base_url/actuator/prometheus")"
expect_status 403 "$user_status" "普通用户 Prometheus"

admin_status="$(status_for "$work_dir/prometheus-admin" -H "Authorization: Bearer $admin_jwt" "$base_url/actuator/prometheus")"
expect_status 200 "$admin_status" "ADMIN Prometheus"

if ! grep -Eq '^# (HELP|TYPE) ' "$work_dir/prometheus-admin"; then
  echo "ADMIN Prometheus 响应不是非空 exposition 文本" >&2
  exit 1
fi

echo "Actuator/Prometheus 受控抓取验证通过：health=200, anonymous=401, user=403, admin=200。"
