#!/usr/bin/env bash
set -euo pipefail

base_url="${1:-http://127.0.0.1:8080}"
tmp_dir="$(mktemp -d)"
trap 'rm -rf -- "$tmp_dir"' EXIT

status() {
  local path="$1"
  local output="$2"
  curl -sS -o "$output" -w '%{http_code}' "$base_url$path"
}

expect_status() {
  local name="$1"
  local actual="$2"
  local expected="$3"
  if [ "$actual" != "$expected" ]; then
    printf '动态安全检查失败：%s 期望状态码 %s，实际为 %s\n' "$name" "$expected" "$actual" >&2
    return 1
  fi
}

users_status="$(curl -sS -D "$tmp_dir/users.headers" -o "$tmp_dir/users.json" -w '%{http_code}' "$base_url/api/users/me")"
sessions_status="$(status /api/auth/sessions "$tmp_dir/sessions.json")"
legacy_upload_status="$(status /upload/security-probe.html "$tmp_dir/legacy-upload.html")"
missing_file_status="$(status /api/files/999999999/download "$tmp_dir/file.json")"
reset_status="$(curl -sS -o "$tmp_dir/reset.json" -w '%{http_code}' \
  -H 'Content-Type: application/json' \
  -d '{"email":"does-not-exist@example.invalid"}' \
  "$base_url/api/auth/password-reset/request")"

expect_status '未认证用户资料接口' "$users_status" '401'
expect_status '未认证会话接口' "$sessions_status" '401'
if [ "$legacy_upload_status" = '200' ]; then
  printf '动态安全检查失败：旧上传路径不应返回 200\n' >&2
  exit 1
fi
# `/api/**` is authenticated by default. An anonymous request must therefore be
# rejected before resource lookup, including when the requested file ID is absent.
expect_status '未认证不存在文件下载接口' "$missing_file_status" '401'
expect_status '密码重置申请接口' "$reset_status" '200'
if grep -Eqi '<script|<svg|onload=' "$tmp_dir/legacy-upload.html"; then
  echo "旧上传路径返回了可执行主动内容" >&2
  exit 1
fi
users_csp="$(grep -i '^Content-Security-Policy:' "$tmp_dir/users.headers" | tr -d '\r' | head -n 1 || true)"
if [ -z "$users_csp" ] || ! printf '%s' "$users_csp" | grep -Fq "style-src 'self';" || printf '%s' "$users_csp" | grep -Fqi 'unsafe-inline'; then
  printf '动态安全检查失败：业务接口 /api/users/me 的 CSP 未禁止 unsafe-inline，实际为：%s\n' "$users_csp" >&2
  exit 1
fi

printf '动态安全检查通过：users=%s sessions=%s legacy-upload=%s missing-file=%s reset=%s\n' \
  "$users_status" "$sessions_status" "$legacy_upload_status" "$missing_file_status" "$reset_status"
