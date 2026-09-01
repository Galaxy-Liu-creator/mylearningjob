#!/usr/bin/env bash
# 目标环境 Actuator/Prometheus 受控抓取验证。
# 不接受 JWT 明文参数或环境变量；令牌仅从受控文件读取，脚本不打印令牌或响应正文。
#
# 四项检查全部执行完毕后才判定成败——运维一次执行即可拿到完整状态，
# 排障时不必反复运行、反复暴露短期令牌。
# 末尾输出一行可直接抄进 update 的脱敏证据，避免为了凑「exposition 字节数」而手工另抓一次。
set -euo pipefail

if [ "$#" -ne 1 ]; then
  echo "用法: PROMETHEUS_ADMIN_JWT_FILE=/secure/admin.jwt PROMETHEUS_USER_JWT_FILE=/secure/user.jwt $0 <https://app.example>" >&2
  exit 64
fi

base_url="${1%/}"
admin_file="${PROMETHEUS_ADMIN_JWT_FILE:?必须设置 PROMETHEUS_ADMIN_JWT_FILE}"
user_file="${PROMETHEUS_USER_JWT_FILE:?必须设置 PROMETHEUS_USER_JWT_FILE}"

case "$base_url" in
  https://*) ;;
  http://*)
    # 明文 HTTP 会让 Authorization 头在链路上可见。本机验证栈是已知偏离，
    # 这里显式告警以便证据里如实记录，而不是被静默接受。
    echo "警告：目标使用明文 HTTP，短期令牌将以明文传输；仅限本机/受控回环环境，证据中必须注明。" >&2
    ;;
  *)
    echo "目标地址必须以 https:// 或 http:// 开头: $base_url" >&2
    exit 64
    ;;
esac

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

failures=0

status_for() {
  local output_file="$1"
  shift
  local code
  # 连接失败时 curl 仍会打印 000 并以非零退出，若直接 `|| echo 000` 会得到两个记号。
  # 这里丢弃失败时的部分输出，保证本函数始终只输出一个状态记号。
  if code="$(curl --silent --show-error --connect-timeout 10 --max-time 30 \
      --output "$output_file" --write-out '%{http_code}' "$@")"; then
    printf '%s' "$code"
  else
    printf '000'
  fi
  # 连接失败时 curl 可能根本没建立输出文件，后续字节统计需要它存在。
  [ -f "$output_file" ] || : > "$output_file"
}

check_status() {
  local description="$1"
  local expected="$2"
  local actual="$3"
  if [ "$actual" = "$expected" ]; then
    printf '[OK]   %-22s 期望 %s，实际 %s\n' "$description" "$expected" "$actual"
  else
    printf '[FAIL] %-22s 期望 %s，实际 %s\n' "$description" "$expected" "$actual" >&2
    failures=$((failures + 1))
  fi
}

health_status="$(status_for "$work_dir/health" "$base_url/actuator/health")"
anonymous_status="$(status_for "$work_dir/prometheus-anonymous" "$base_url/actuator/prometheus")"
user_status="$(status_for "$work_dir/prometheus-user" \
  -H "Authorization: Bearer $user_jwt" "$base_url/actuator/prometheus")"
admin_status="$(status_for "$work_dir/prometheus-admin" \
  -H "Authorization: Bearer $admin_jwt" "$base_url/actuator/prometheus")"

check_status '匿名 health' 200 "$health_status"
check_status '匿名 Prometheus' 401 "$anonymous_status"
check_status '普通用户 Prometheus' 403 "$user_status"
check_status 'ADMIN Prometheus' 200 "$admin_status"

# exposition 内容校验：只看是否为 Prometheus 文本格式，不打印任何指标值。
admin_bytes="$(wc -c < "$work_dir/prometheus-admin" | tr -d ' ')"
if grep -Eq '^# (HELP|TYPE) ' "$work_dir/prometheus-admin"; then
  printf '[OK]   %-22s %s 字节\n' 'ADMIN exposition 内容' "$admin_bytes"
else
  printf '[FAIL] %-22s 响应不是非空 exposition 文本（%s 字节）\n' 'ADMIN exposition 内容' "$admin_bytes" >&2
  failures=$((failures + 1))
fi

# ---------------------------------------------------------------------------
# 脱敏证据行：只含时间、目标主机、状态码、字节数与脚本版本，可直接抄进 update。
# 刻意不含 path/query、令牌、响应正文和任何指标名。
# ---------------------------------------------------------------------------
target_host="${base_url#*://}"
target_host="${target_host%%/*}"

script_digest='unavailable'
if command -v sha256sum >/dev/null 2>&1; then
  script_digest="$(sha256sum "$0" | cut -c1-12)"
elif command -v shasum >/dev/null 2>&1; then
  script_digest="$(shasum -a 256 "$0" | cut -c1-12)"
fi

printf 'EVIDENCE at=%s target=%s health=%s anonymous=%s user=%s admin=%s exposition_bytes=%s script_sha256=%s\n' \
  "$(date -u '+%Y-%m-%dT%H:%M:%SZ')" \
  "$target_host" \
  "$health_status" "$anonymous_status" "$user_status" "$admin_status" \
  "$admin_bytes" "$script_digest"

if [ "$failures" -ne 0 ]; then
  echo "Actuator/Prometheus 受控抓取验证失败：$failures 项不符合预期。" >&2
  echo "禁止降级为匿名抓取或把 JWT 写入仓库；先查入口授权、令牌角色、代理路径、TLS 与应用日志。" >&2
  exit 1
fi

echo "Actuator/Prometheus 受控抓取验证通过：health=200, anonymous=401, user=403, admin=200。"
