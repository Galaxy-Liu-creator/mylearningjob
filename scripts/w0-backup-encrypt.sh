#!/usr/bin/env bash
# Stream a transaction-consistent MySQL backup directly into GPG encryption.
set -euo pipefail

if [ "$#" -ne 2 ]; then
  echo "用法: MYSQL_DEFAULTS_FILE=/secure/mysql.cnf W0_GPG_RECIPIENT=<fingerprint> DB_NAME=<database> $0 <backup.gpg> <evidence.json>" >&2
  exit 64
fi

output_file="$1"
evidence_file="$2"
defaults_file="${MYSQL_DEFAULTS_FILE:?必须设置 MYSQL_DEFAULTS_FILE}"
recipient="${W0_GPG_RECIPIENT:?必须设置 W0_GPG_RECIPIENT}"
database="${DB_NAME:?必须设置 DB_NAME}"
host="${DB_HOST:-localhost}"
port="${DB_PORT:-3306}"

for command_name in mysqldump gpg sha256sum python3; do
  command -v "$command_name" >/dev/null 2>&1 || {
    echo "缺少命令: $command_name" >&2
    exit 69
  }
done
if [ ! -r "$defaults_file" ]; then
  echo "MySQL 受控凭据文件不可读" >&2
  exit 66
fi
if [ -e "$output_file" ] || [ -e "$evidence_file" ]; then
  echo "输出文件已存在，拒绝覆盖" >&2
  exit 73
fi

umask 077
partial="$output_file.partial"
trap 'rm -f "$partial"' EXIT

mysqldump --defaults-extra-file="$defaults_file" \
  --protocol=TCP --host="$host" --port="$port" \
  --single-transaction --quick --routines --triggers --events --hex-blob \
  --set-gtid-purged=OFF --default-character-set=utf8mb4 "$database" \
  | gpg --batch --no-tty --encrypt --recipient "$recipient" --output "$partial"

mv "$partial" "$output_file"
trap - EXIT
backup_sha="$(sha256sum "$output_file" | awk '{print $1}')"
backup_bytes="$(wc -c < "$output_file" | tr -d ' ')"
created_at="$(date -u '+%Y-%m-%dT%H:%M:%SZ')"
evidence_id="W0-BACKUP-${created_at//[-:TZ]/}-${backup_sha:0:12}"

W0_EVIDENCE_ID="$evidence_id" W0_CREATED_AT="$created_at" \
W0_BACKUP_SHA="$backup_sha" W0_BACKUP_BYTES="$backup_bytes" \
python3 - "$evidence_file" <<'PY'
import json, os, pathlib, sys
path = pathlib.Path(sys.argv[1])
payload = {
    "schemaVersion": 1,
    "scope": "W0_LEGACY_QUESTION_PURGE_BACKUP",
    "evidenceId": os.environ["W0_EVIDENCE_ID"],
    "createdAt": os.environ["W0_CREATED_AT"],
    "encryptedSha256": os.environ["W0_BACKUP_SHA"],
    "encryptedBytes": int(os.environ["W0_BACKUP_BYTES"]),
    "encryption": "GPG",
    "consistentSnapshot": True,
}
path.write_text(json.dumps(payload, sort_keys=True, separators=(",", ":")) + "\n", encoding="utf-8")
PY

printf 'BACKUP_EVIDENCE id=%s encrypted_sha256=%s encrypted_bytes=%s\n' \
  "$evidence_id" "$backup_sha" "$backup_bytes"