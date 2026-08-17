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

users_status="$(status /api/users/me "$tmp_dir/users.json")"
sessions_status="$(status /api/auth/sessions "$tmp_dir/sessions.json")"
legacy_upload_status="$(status /upload/security-probe.html "$tmp_dir/legacy-upload.html")"
missing_file_status="$(status /api/files/999999999/download "$tmp_dir/file.json")"
reset_status="$(curl -sS -o "$tmp_dir/reset.json" -w '%{http_code}' \
  -H 'Content-Type: application/json' \
  -d '{"identifier":"does-not-exist@example.invalid"}' \
  "$base_url/api/auth/password-reset/request")"

test "$users_status" = "401"
test "$sessions_status" = "401"
test "$legacy_upload_status" != "200"
test "$missing_file_status" = "404"
test "$reset_status" = "200"
if grep -Eqi '<script|<svg|onload=' "$tmp_dir/legacy-upload.html"; then
  echo "旧上传路径返回了可执行主动内容" >&2
  exit 1
fi

printf '动态安全检查通过：users=%s sessions=%s legacy-upload=%s missing-file=%s reset=%s\n' \
  "$users_status" "$sessions_status" "$legacy_upload_status" "$missing_file_status" "$reset_status"
