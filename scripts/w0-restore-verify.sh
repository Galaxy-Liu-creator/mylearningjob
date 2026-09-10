#!/usr/bin/env bash
# Restore a GPG backup into an empty isolated database and reproduce the W0 dry-run evidence.
set -euo pipefail

if [ "$#" -ne 5 ]; then
  echo "用法: MYSQL_DEFAULTS_FILE=/secure/mysql.cnf DB_NAME=<name_restore_test> $0 <backup.gpg> <backup-evidence.json> <selection.json> <expected-manifest.json> <restore-evidence.json>" >&2
  exit 64
fi

backup_file="$1"
backup_evidence_file="$2"
selection_file="$3"
expected_manifest_file="$4"
restore_evidence_file="$5"
defaults_file="${MYSQL_DEFAULTS_FILE:?必须设置 MYSQL_DEFAULTS_FILE}"
database="${DB_NAME:?必须设置 DB_NAME}"
host="${DB_HOST:-localhost}"
port="${DB_PORT:-3306}"

case "$database" in
  *_restore_test) ;;
  *) echo "恢复目标库名必须以 _restore_test 结尾" >&2; exit 64 ;;
esac
case "$database" in
  *[!A-Za-z0-9_]*) echo "恢复目标库名包含非法字符" >&2; exit 64 ;;
esac
for command_name in mysql gpg sha256sum python3; do
  command -v "$command_name" >/dev/null 2>&1 || {
    echo "缺少命令: $command_name" >&2
    exit 69
  }
done
for input_file in "$defaults_file" "$backup_file" "$backup_evidence_file" "$selection_file" "$expected_manifest_file"; do
  [ -r "$input_file" ] || { echo "恢复输入文件不可读" >&2; exit 66; }
done
[ ! -e "$restore_evidence_file" ] || { echo "恢复证据文件已存在，拒绝覆盖" >&2; exit 73; }

mysql_base=(mysql --defaults-extra-file="$defaults_file" --protocol=TCP --host="$host" --port="$port" --batch --raw --skip-column-names)
"${mysql_base[@]}" -e "CREATE DATABASE IF NOT EXISTS \`$database\` CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci"
table_count="$("${mysql_base[@]}" -e "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='$database'")"
if [ "$table_count" -ne 0 ]; then
  echo "恢复目标库不是空库，拒绝覆盖" >&2
  exit 65
fi

gpg --batch --no-tty --decrypt "$backup_file" | "${mysql_base[@]}" "$database"

actual_manifest="$(mktemp)"
trap 'rm -f "$actual_manifest"' EXIT
script_dir="$(cd "$(dirname "$0")" && pwd)"
MYSQL_DEFAULTS_FILE="$defaults_file" DB_NAME="$database" DB_HOST="$host" DB_PORT="$port" \
  python3 "$script_dir/w0-legacy-question-purge.py" dry-run --selection-file "$selection_file" > "$actual_manifest"

backup_sha="$(sha256sum "$backup_file" | awk '{print $1}')"
restored_at="$(date -u '+%Y-%m-%dT%H:%M:%SZ')"
W0_BACKUP_SHA="$backup_sha" W0_RESTORED_AT="$restored_at" \
python3 - "$backup_evidence_file" "$expected_manifest_file" "$actual_manifest" "$restore_evidence_file" <<'PY'
import json, os, pathlib, sys
backup = json.loads(pathlib.Path(sys.argv[1]).read_text(encoding="utf-8"))
expected = json.loads(pathlib.Path(sys.argv[2]).read_text(encoding="utf-8"))
actual = json.loads(pathlib.Path(sys.argv[3]).read_text(encoding="utf-8"))
if backup.get("scope") != "W0_LEGACY_QUESTION_PURGE_BACKUP":
    raise SystemExit("backup evidence scope mismatch")
if backup.get("encryptedSha256") != os.environ["W0_BACKUP_SHA"]:
    raise SystemExit("encrypted backup hash mismatch")
fields = (
    "selectionSha256", "keeperSetCount", "keeperQuestionCount", "targetQuestionCount",
    "archiveTaskCount", "duplicateStoredFileTaskGroupCount", "dependentCounts",
    "lockedSelectionSha256", "dataSummarySha256",
)
if any(expected.get(field) != actual.get(field) for field in fields):
    raise SystemExit("restored data evidence differs from approved dry-run")
payload = {
    "schemaVersion": 1,
    "scope": "W0_LEGACY_QUESTION_PURGE_RESTORE",
    "evidenceId": "W0-RESTORE-" + os.environ["W0_RESTORED_AT"].replace("-", "").replace(":", "").replace("T", "").replace("Z", ""),
    "restoredAt": os.environ["W0_RESTORED_AT"],
    "backupEvidenceId": backup["evidenceId"],
    "backupEncryptedSha256": backup["encryptedSha256"],
    "manifestSha256": expected["manifestSha256"],
    "dataSummarySha256": actual["dataSummarySha256"],
    "lockedSelectionSha256": actual["lockedSelectionSha256"],
    "keeperSetCount": actual["keeperSetCount"],
    "keeperQuestionCount": actual["keeperQuestionCount"],
    "targetQuestionCount": actual["targetQuestionCount"],
    "duplicateStoredFileTaskGroupCount": actual["duplicateStoredFileTaskGroupCount"],
    "dependentCounts": actual["dependentCounts"],
    "restoreVerified": True,
}
pathlib.Path(sys.argv[4]).write_text(json.dumps(payload, sort_keys=True, separators=(",", ":")) + "\n", encoding="utf-8")
print("RESTORE_EVIDENCE id={} manifest_sha256={} restore_verified=true".format(payload["evidenceId"], payload["manifestSha256"]))
PY