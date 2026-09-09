"""W0 review: aggregate-only read-only development database evidence.

Credentials use the application's dotenv/environment convention and are never printed.
No row identifiers, source URLs, DDL or DML are emitted or executed.
"""
import os
import subprocess
import sys
from dotenv import dotenv_values


def main():
    config = {**dotenv_values(".env"), **os.environ}
    required = ("DB_NAME", "DB_USERNAME", "DB_PASSWORD")
    if any(not config.get(key) for key in required):
        raise SystemExit("Missing database configuration; no connection attempted")
    env = os.environ.copy()
    env["MYSQL_PWD"] = config["DB_PASSWORD"]
    query = """
SET SESSION TRANSACTION READ ONLY;
START TRANSACTION WITH CONSISTENT SNAPSHOT, READ ONLY;
SELECT VERSION() AS mysql_version, @@session.transaction_read_only AS session_read_only;
SELECT 'questions' AS population, COUNT(*) AS row_count FROM question
UNION ALL SELECT 'tasks', COUNT(*) FROM document_import_task
UNION ALL SELECT 'stored_files', COUNT(*) FROM stored_file
UNION ALL SELECT 'records', COUNT(*) FROM answer_record
UNION ALL SELECT 'wrong_questions', COUNT(*) FROM wrong_question;
SELECT classification, COUNT(*) AS question_count FROM (
 SELECT CASE WHEN q.source_stored_file_id IS NOT NULL THEN
   CASE (SELECT COUNT(*) FROM document_import_task t
     WHERE t.stored_file_id=q.source_stored_file_id AND t.import_type='QUESTION_BANK' AND t.status='PUBLISHED')
   WHEN 0 THEN 'NO_PUBLISHED_TASK' WHEN 1 THEN 'OK_STORED_FILE' ELSE 'MULTIPLE_PUBLISHED_TASKS' END
 WHEN q.source_file_url IS NOT NULL THEN
   CASE (SELECT COUNT(*) FROM document_import_task t
     WHERE t.stored_file_id IS NULL AND t.file_url=q.source_file_url
       AND t.import_type='QUESTION_BANK' AND t.status='PUBLISHED')
   WHEN 0 THEN 'LEGACY_URL_ORPHAN' WHEN 1 THEN 'LEGACY_URL_MATCHED' ELSE 'LEGACY_URL_AMBIGUOUS' END
 ELSE 'NO_SOURCE' END AS classification FROM question q
) classified GROUP BY classification ORDER BY classification;
SELECT COUNT(*) AS id_with_noncanonical_source_url FROM question
WHERE source_stored_file_id IS NOT NULL
AND NOT (source_file_url <=> CONCAT('stored-file:', source_stored_file_id));
SELECT COUNT(*) AS legacy_matched_answer_records FROM answer_record a JOIN question q ON q.id=a.question_id
WHERE q.source_stored_file_id IS NULL AND EXISTS (
 SELECT 1 FROM document_import_task t WHERE t.stored_file_id IS NULL
 AND t.file_url=q.source_file_url AND t.import_type='QUESTION_BANK' AND t.status='PUBLISHED');
SELECT COUNT(*) AS legacy_matched_wrong_rows FROM wrong_question w JOIN question q ON q.id=w.question_id
WHERE q.source_stored_file_id IS NULL AND EXISTS (
 SELECT 1 FROM document_import_task t WHERE t.stored_file_id IS NULL
 AND t.file_url=q.source_file_url AND t.import_type='QUESTION_BANK' AND t.status='PUBLISHED');
ROLLBACK;
"""
    result = subprocess.run([
        "mysql", "--no-defaults", "--protocol=TCP", "--batch", "--default-character-set=utf8mb4",
        "--connect-timeout=10", "-h", config.get("DB_HOST", "localhost"),
        "-P", str(config.get("DB_PORT", "3306")), "-u", config["DB_USERNAME"], config["DB_NAME"],
    ], input=query, text=True, encoding="utf-8", capture_output=True, env=env)
    if result.returncode:
        # Do not forward client diagnostics containing host/user information.
        raise SystemExit(f"Read-only verification failed (mysql exit {result.returncode}); no evidence accepted")
    sys.stdout.write(result.stdout)


if __name__ == "__main__":
    main()
