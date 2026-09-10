#!/usr/bin/env bash
# Static W0 gate: runtime Java and MyBatis code must not read legacy import-task file_url.
set -euo pipefail
repo_root="$(cd "$(dirname "$0")/.." && pwd)"
cd "$repo_root"
pattern='getQuestionSourceKey|\.getFileUrl\(\)|find[A-Za-z0-9_]*By[A-Za-z0-9_]*FileUrl|count[A-Za-z0-9_]*By[A-Za-z0-9_]*FileUrl|document_import_task[^\n]*file_url|file_url[^\n]*document_import_task'
if matches="$(git grep -n -E "$pattern" -- src/main/java src/main/resources/mapper)"; then
  echo "发现 document_import_task.file_url 运行读取：" >&2
  echo "$matches" >&2
  exit 1
fi
if matches="$(git grep -n -E 'fileUrl|file_url' -- src/main/java/com/example/learning/document/entity/DocumentImportTask.java)"; then
  echo "发现 DocumentImportTask 仍映射 legacy file_url：" >&2
  echo "$matches" >&2
  exit 1
fi
echo "IMPORT_TASK_FILE_URL_RUNTIME_READS=0"