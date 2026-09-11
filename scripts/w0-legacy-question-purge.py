#!/usr/bin/env python3
"""Controlled W0 purge for URL-only historical questions.

The command never prints database credentials, row IDs, stored-file IDs, or source URLs.
Dry-run emits a redacted manifest. Apply requires that exact manifest plus independent
backup/restore and approval evidence, then performs all deletes, archival, and audit
writes in one transaction.
"""

from __future__ import annotations

import argparse
import datetime as dt
import hashlib
import json
import os
import re
import subprocess
import sys
from pathlib import Path
from typing import Any

DEPENDENCY_TABLES = (
    "review_card",
    "user_favorite",
    "wrong_question",
    "answer_record",
    "question_ai_explanation",
    "question_option",
)
MANIFEST_VERSION = 1
ACTION = "W0_LEGACY_PURGE_ARCHIVE"


class GateError(RuntimeError):
    pass


def mysql_failure_details(stderr: str) -> str:
    """Return diagnostics that cannot expose query values, URLs, IDs, or credentials."""
    match = re.search(r"ERROR\s+(\d+)\s+\(([0-9A-Z]+)\)(?:\s+at line\s+(\d+))?", stderr)
    if not match:
        return ""
    details = f", mysql error {match.group(1)}, SQLSTATE {match.group(2)}"
    if match.group(3):
        details += f", statement line {match.group(3)}"
    return details


def canonical(value: Any) -> bytes:
    return json.dumps(value, ensure_ascii=False, sort_keys=True, separators=(",", ":")).encode("utf-8")


def sha256(value: Any) -> str:
    return hashlib.sha256(canonical(value)).hexdigest()


def locked_selection_sha256(identities: list[tuple[str, str, str]]) -> str:
    tokens = [f"{kind}:{row_id}:{row_hash}" for kind, row_id, row_hash in
              sorted(identities, key=lambda item: (item[0], int(item[1])))]
    return hashlib.sha256("|".join(tokens).encode("utf-8")).hexdigest()


def load_json(path_value: str) -> dict[str, Any]:
    path = Path(path_value)
    try:
        value = json.loads(path.read_text(encoding="utf-8"))
    except (OSError, json.JSONDecodeError) as exc:
        raise GateError(f"Cannot read valid JSON evidence file: {path.name}") from exc
    if not isinstance(value, dict):
        raise GateError(f"JSON evidence must be an object: {path.name}")
    return value


def load_config() -> dict[str, str]:
    config: dict[str, str] = {}
    dotenv = Path(".env")
    if dotenv.is_file():
        for raw in dotenv.read_text(encoding="utf-8").splitlines():
            line = raw.strip()
            if not line or line.startswith("#") or "=" not in line:
                continue
            key, value = line.split("=", 1)
            config[key.strip()] = value.strip().strip("'\"")
    config.update({key: value for key, value in os.environ.items() if value is not None})
    if not config.get("DB_NAME"):
        raise GateError("Missing database configuration; no connection attempted")
    defaults_file = config.get("MYSQL_DEFAULTS_FILE")
    if defaults_file:
        if not Path(defaults_file).is_file():
            raise GateError("MySQL defaults file is not readable; no connection attempted")
    elif not config.get("DB_USERNAME") or not config.get("DB_PASSWORD"):
        raise GateError("Missing database credentials; no connection attempted")
    return config


def validate_selection(value: dict[str, Any]) -> dict[str, Any]:
    expected_keys = {
        "keepStoredFileIds",
        "expectedLegacyQuestionCount",
        "expectedKeeperQuestionCount",
        "actorUserId",
    }
    if set(value) != expected_keys:
        raise GateError("Selection file has missing or unsupported fields")
    keepers = value["keepStoredFileIds"]
    if not isinstance(keepers, list) or len(keepers) != 2 or len(set(keepers)) != 2:
        raise GateError("Selection must contain exactly two distinct keeper stored-file IDs")
    numeric = keepers + [
        value["expectedLegacyQuestionCount"],
        value["expectedKeeperQuestionCount"],
        value["actorUserId"],
    ]
    if any(type(item) is not int or item <= 0 for item in numeric):
        raise GateError("Selection IDs and expected counts must be positive integers")
    if value["expectedLegacyQuestionCount"] != 71:
        raise GateError("W0 gate requires expectedLegacyQuestionCount=71")
    if value["expectedKeeperQuestionCount"] != 78:
        raise GateError("W0 gate requires expectedKeeperQuestionCount=78")
    return value


def mysql(config: dict[str, str], sql: str) -> str:
    env = os.environ.copy()
    defaults_file = config.get("MYSQL_DEFAULTS_FILE")
    if defaults_file:
        command = ["mysql", f"--defaults-extra-file={defaults_file}"]
    else:
        env["MYSQL_PWD"] = config["DB_PASSWORD"]
        command = ["mysql", "--no-defaults"]
    command.extend([
        "--protocol=TCP",
        "--batch",
        "--raw",
        "--skip-column-names",
        "--default-character-set=utf8mb4",
        "--connect-timeout=10",
        "-h",
        config.get("DB_HOST", "localhost"),
        "-P",
        str(config.get("DB_PORT", "3306")),
    ])
    if not defaults_file:
        command.extend(["-u", config["DB_USERNAME"]])
    command.append(config["DB_NAME"])
    result = subprocess.run(command, input=sql, text=True, encoding="utf-8",
                            capture_output=True, env=env)
    if result.returncode:
        details = mysql_failure_details(result.stderr)
        raise GateError(
            f"Database operation failed (mysql exit {result.returncode}{details}); no evidence accepted"
        )
    return result.stdout


def target_predicate(alias: str = "q") -> str:
    return f"""{alias}.source_stored_file_id IS NULL
      AND {alias}.source_file_url IS NOT NULL
      AND (SELECT COUNT(*) FROM document_import_task tm
           WHERE tm.stored_file_id IS NULL
             AND tm.file_url = {alias}.source_file_url
             AND tm.import_type = 'QUESTION_BANK'
             AND tm.status = 'PUBLISHED') = 1"""


def dry_run_rows(config: dict[str, str], selection: dict[str, Any]) -> list[list[str]]:
    keeper_sql = ",".join(str(item) for item in selection["keepStoredFileIds"])
    statements = [
        "SET SESSION TRANSACTION ISOLATION LEVEL REPEATABLE READ;",
        "SET SESSION TRANSACTION READ ONLY;",
        "START TRANSACTION WITH CONSISTENT SNAPSHOT, READ ONLY;",
    ]
    for keeper in selection["keepStoredFileIds"]:
        statements.append(
            "SELECT 'K', {0},"
            "(SELECT COUNT(*) FROM document_import_task WHERE stored_file_id={0} "
            "AND import_type='QUESTION_BANK' AND status='PUBLISHED'),"
            "(SELECT COUNT(*) FROM question WHERE source_stored_file_id={0});".format(keeper)
        )
    pred = target_predicate()
    statements.extend([
        f"SELECT 'M','actor',COUNT(*) FROM user WHERE id={selection['actorUserId']};",
        "SELECT 'M','totalQuestions',COUNT(*) FROM question;",
        f"SELECT 'M','keeperQuestions',COUNT(*) FROM question WHERE source_stored_file_id IN ({keeper_sql});",
        f"SELECT 'M','targetQuestions',COUNT(*) FROM question q WHERE {pred};",
        f"SELECT 'M','archiveTasks',COUNT(DISTINCT t.id) FROM document_import_task t "
        f"JOIN question q ON q.source_stored_file_id IS NULL AND t.stored_file_id IS NULL "
        f"AND t.file_url=q.source_file_url WHERE {pred};",
        "SELECT 'M','duplicateStoredFileTaskGroups',COUNT(*) FROM "
        "(SELECT stored_file_id FROM document_import_task WHERE stored_file_id IS NOT NULL "
        "GROUP BY stored_file_id HAVING COUNT(*) > 1) duplicate_sources;",
        f"SELECT 'M','otherQuestions',COUNT(*) FROM question q WHERE "
        f"NOT (q.source_stored_file_id IS NOT NULL AND q.source_stored_file_id IN ({keeper_sql})) "
        f"AND NOT ({pred});",
    ])
    for table in DEPENDENCY_TABLES:
        statements.append(
            f"SELECT 'D','{table}',COUNT(*) FROM {table} d WHERE d.question_id IN "
            f"(SELECT q.id FROM question q WHERE {pred});"
        )
    statements.extend([
        f"SELECT 'R','question',q.id,SHA2(CONCAT_WS('|',q.id,q.status,"
        f"COALESCE(q.source_file_url,''),COALESCE(q.created_at,''),COALESCE(q.updated_at,'')),256) "
        f"FROM question q WHERE {pred} ORDER BY q.id;",
        f"SELECT 'R','document_import_task',t.id,SHA2(CONCAT_WS('|',t.id,t.status),256) "
        f"FROM document_import_task t JOIN question q ON q.source_stored_file_id IS NULL "
        f"AND t.stored_file_id IS NULL AND t.file_url=q.source_file_url WHERE {pred} "
        f"GROUP BY t.id,t.status ORDER BY t.id;",
    ])
    for table in DEPENDENCY_TABLES:
        statements.append(
            f"SELECT 'R','{table}',d.id,SHA2(CONCAT_WS('|',d.id,d.question_id),256) "
            f"FROM {table} d WHERE d.question_id IN (SELECT q.id FROM question q WHERE {pred}) ORDER BY d.id;"
        )
    statements.extend(["ROLLBACK;", "SET SESSION TRANSACTION READ WRITE;"])
    output = mysql(config, "\n".join(statements))
    return [line.split("\t") for line in output.splitlines() if line]


def build_manifest(config: dict[str, str], selection: dict[str, Any]) -> dict[str, Any]:
    rows = dry_run_rows(config, selection)
    keepers: dict[int, tuple[int, int]] = {}
    metrics: dict[str, int] = {}
    dependencies: dict[str, int] = {}
    identities: list[tuple[str, str, str]] = []
    for row in rows:
        if row[0] == "K" and len(row) == 4:
            keepers[int(row[1])] = (int(row[2]), int(row[3]))
        elif row[0] == "M" and len(row) == 3:
            metrics[row[1]] = int(row[2])
        elif row[0] == "D" and len(row) == 3:
            dependencies[row[1]] = int(row[2])
        elif row[0] == "R" and len(row) == 4:
            identities.append((row[1], row[2], row[3]))
    if len(keepers) != 2 or any(task_count != 1 or question_count <= 0
                                 for task_count, question_count in keepers.values()):
        raise GateError("Each keeper must map to exactly one published question-bank task with questions")
    if metrics.get("actor") != 1:
        raise GateError("Selection actor does not exist")
    if metrics.get("keeperQuestions") != selection["expectedKeeperQuestionCount"]:
        raise GateError("Keeper question count differs from the approved expectation")
    if metrics.get("targetQuestions") != selection["expectedLegacyQuestionCount"]:
        raise GateError("LEGACY_URL_MATCHED count differs from the approved expectation")
    if metrics.get("otherQuestions") != 0:
        raise GateError("Orphan, ambiguous, sourceless, or additional-source questions remain")
    if metrics.get("duplicateStoredFileTaskGroups") != 0:
        raise GateError("Duplicate stored-file task groups block the persistent uniqueness migration")
    if set(dependencies) != set(DEPENDENCY_TABLES):
        raise GateError("Dependency count evidence is incomplete")
    payload: dict[str, Any] = {
        "schemaVersion": MANIFEST_VERSION,
        "scope": "W0_LEGACY_QUESTION_PURGE",
        "createdAt": dt.datetime.now(dt.timezone.utc).isoformat(timespec="seconds"),
        "selectionSha256": sha256(selection),
        "keeperSetCount": len(keepers),
        "keeperQuestionCount": metrics["keeperQuestions"],
        "targetQuestionCount": metrics["targetQuestions"],
        "archiveTaskCount": metrics["archiveTasks"],
        "duplicateStoredFileTaskGroupCount": metrics["duplicateStoredFileTaskGroups"],
        "dependentCounts": {name: dependencies[name] for name in DEPENDENCY_TABLES},
        "lockedSelectionSha256": locked_selection_sha256(identities),
        "dataSummarySha256": sha256(sorted(identities)),
    }
    payload["manifestSha256"] = sha256(payload)
    return payload


def validate_manifest(value: dict[str, Any]) -> dict[str, Any]:
    expected_hash = value.get("manifestSha256")
    unsigned = {key: item for key, item in value.items() if key != "manifestSha256"}
    if not isinstance(expected_hash, str) or not re.fullmatch(r"[0-9a-f]{64}", expected_hash):
        raise GateError("Manifest hash is missing or invalid")
    if sha256(unsigned) != expected_hash:
        raise GateError("Manifest hash verification failed")
    if value.get("schemaVersion") != MANIFEST_VERSION or value.get("scope") != "W0_LEGACY_QUESTION_PURGE":
        raise GateError("Unsupported manifest schema or scope")
    return value


def validate_approval(value: dict[str, Any], manifest_hash: str) -> None:
    required = {
        "scope",
        "manifestSha256",
        "approvedAt",
        "approvedBy",
        "backupRestoreVerified",
        "writeTrafficStopped",
        "redisPendingCount",
    }
    if set(value) != required:
        raise GateError("Approval file has missing or unsupported fields")
    if value["scope"] != "W0_LEGACY_QUESTION_PURGE" or value["manifestSha256"] != manifest_hash:
        raise GateError("Approval does not match this purge manifest")
    if not isinstance(value["approvedBy"], str) or not value["approvedBy"].strip():
        raise GateError("Approval identity is missing")
    if value["backupRestoreVerified"] is not True or value["writeTrafficStopped"] is not True:
        raise GateError("Backup restore and stopped-write gates must both be true")
    if type(value["redisPendingCount"]) is not int or value["redisPendingCount"] != 0:
        raise GateError("Redis Stream pending count must be zero")
    try:
        dt.datetime.fromisoformat(str(value["approvedAt"]).replace("Z", "+00:00"))
    except ValueError as exc:
        raise GateError("Approval timestamp is invalid") from exc


def same_live_evidence(manifest: dict[str, Any], live: dict[str, Any]) -> bool:
    fields = (
        "selectionSha256",
        "keeperSetCount",
        "keeperQuestionCount",
        "targetQuestionCount",
        "archiveTaskCount",
        "duplicateStoredFileTaskGroupCount",
        "dependentCounts",
        "lockedSelectionSha256",
        "dataSummarySha256",
    )
    return all(manifest.get(field) == live.get(field) for field in fields)


def already_applied(config: dict[str, str], manifest: dict[str, Any]) -> bool:
    marker = "manifest=" + manifest["manifestSha256"]
    escaped = marker.replace("'", "''")
    output = mysql(config,
        "SET SESSION TRANSACTION READ ONLY; START TRANSACTION READ ONLY; "
        f"SELECT COUNT(*) FROM import_task_audit_log WHERE action='{ACTION}' "
        f"AND after_summary LIKE '%{escaped}%'; "
        f"SELECT COUNT(*) FROM document_import_task t JOIN import_task_audit_log a ON a.task_id=t.id "
        f"WHERE a.action='{ACTION}' AND a.after_summary LIKE '%{escaped}%' AND t.status='ARCHIVED'; "
        f"SELECT COUNT(*) FROM question q WHERE {target_predicate()}; ROLLBACK;")
    try:
        counts = [int(line) for line in output.splitlines() if line]
        expected = int(manifest["archiveTaskCount"])
        return counts == [expected, expected, 0] and expected > 0
    except ValueError as exc:
        raise GateError("Could not verify prior purge audit") from exc


def apply_purge(config: dict[str, str], selection: dict[str, Any], manifest: dict[str, Any],
                backup_evidence: str) -> dict[str, Any]:
    if not re.fullmatch(r"[A-Za-z0-9_.:-]{3,100}", backup_evidence):
        raise GateError("Backup evidence number has an invalid format")
    expected_questions = int(manifest["targetQuestionCount"])
    expected_tasks = int(manifest["archiveTaskCount"])
    actor = int(selection["actorUserId"])
    pred = target_predicate()
    digest = manifest["manifestSha256"]
    locked_digest = manifest["lockedSelectionSha256"]
    summary = f"ARCHIVED manifest={digest} questions={expected_questions} backup={backup_evidence}"
    locked_identity_inserts = [
        "INSERT INTO w0_locked_identity SELECT 'question',q.id,"
        "SHA2(CONCAT_WS('|',q.id,q.status,COALESCE(q.source_file_url,''),"
        "COALESCE(q.created_at,''),COALESCE(q.updated_at,'')),256) "
        "FROM question q JOIN w0_target_question x ON x.id=q.id;",
        "INSERT INTO w0_locked_identity SELECT 'document_import_task',t.id,"
        "SHA2(CONCAT_WS('|',t.id,t.status),256) "
        "FROM document_import_task t JOIN w0_target_task x ON x.id=t.id;",
    ]
    for table in DEPENDENCY_TABLES:
        locked_identity_inserts.append(
            f"INSERT INTO w0_locked_identity SELECT '{table}',d.id,"
            f"SHA2(CONCAT_WS('|',d.id,d.question_id),256) "
            f"FROM {table} d JOIN w0_target_question x ON x.id=d.question_id;"
        )
    statements = [
        "SET SESSION group_concat_max_len=16777216;",
        "SET SESSION TRANSACTION ISOLATION LEVEL SERIALIZABLE;",
        "START TRANSACTION;",
        "CREATE TEMPORARY TABLE w0_guard (ok TINYINT NOT NULL CHECK (ok=1)) ENGINE=MEMORY;",
        "CREATE TEMPORARY TABLE w0_target_question (id BIGINT PRIMARY KEY) ENGINE=MEMORY;",
        f"INSERT INTO w0_target_question SELECT q.id FROM question q WHERE {pred};",
        "CREATE TEMPORARY TABLE w0_target_task (id BIGINT PRIMARY KEY) ENGINE=MEMORY;",
        "INSERT INTO w0_target_task SELECT DISTINCT t.id FROM document_import_task t "
        "JOIN question q ON q.source_stored_file_id IS NULL AND t.stored_file_id IS NULL "
        f"AND t.file_url=q.source_file_url WHERE {pred};",
        f"INSERT INTO w0_guard VALUES (IF((SELECT COUNT(*) FROM w0_target_question)={expected_questions} "
        f"AND (SELECT COUNT(*) FROM w0_target_task)={expected_tasks} "
        f"AND (SELECT COUNT(*) FROM user WHERE id={actor})=1,1,0));",
        "SELECT q.id FROM question q JOIN w0_target_question x ON x.id=q.id FOR UPDATE;",
        "SELECT t.id FROM document_import_task t JOIN w0_target_task x ON x.id=t.id FOR UPDATE;",
        "CREATE TEMPORARY TABLE w0_locked_identity (kind VARCHAR(64) NOT NULL,"
        "row_id BIGINT NOT NULL,row_hash CHAR(64) NOT NULL,PRIMARY KEY (kind,row_id)) ENGINE=MEMORY;",
        *locked_identity_inserts,
        "SELECT LOWER(SHA2(COALESCE(GROUP_CONCAT(CONCAT(kind,':',row_id,':',row_hash) "
        "ORDER BY kind,row_id SEPARATOR '|'),''),256)) INTO @locked_selection_sha256 "
        "FROM w0_locked_identity;",
        f"INSERT INTO w0_guard VALUES (IF(@locked_selection_sha256='{locked_digest}',1,0));",
    ]
    for table in DEPENDENCY_TABLES:
        expected = int(manifest["dependentCounts"][table])
        statements.extend([
            f"DELETE d FROM {table} d JOIN w0_target_question x ON x.id=d.question_id;",
            f"SET @affected_{table}=ROW_COUNT();",
            f"INSERT INTO w0_guard VALUES (IF(@affected_{table}={expected},1,0));",
            f"SELECT 'A','{table}',@affected_{table};",
        ])
    escaped_summary = summary.replace("'", "''")
    statements.extend([
        "DELETE q FROM question q JOIN w0_target_question x ON x.id=q.id;",
        "SET @affected_question=ROW_COUNT();",
        f"INSERT INTO w0_guard VALUES (IF(@affected_question={expected_questions},1,0));",
        "SELECT 'A','question',@affected_question;",
        "UPDATE document_import_task t JOIN w0_target_task x ON x.id=t.id SET t.status='ARCHIVED';",
        "SET @affected_task=ROW_COUNT();",
        f"INSERT INTO w0_guard VALUES (IF(@affected_task={expected_tasks},1,0));",
        "SELECT 'A','document_import_task',@affected_task;",
        "INSERT INTO import_task_audit_log "
        "(task_id,actor_user_id,action,before_summary,after_summary,client_ip,created_at) "
        f"SELECT id,{actor},'{ACTION}','PUBLISHED','{escaped_summary}',NULL,NOW(6) FROM w0_target_task;",
        "SET @affected_audit=ROW_COUNT();",
        f"INSERT INTO w0_guard VALUES (IF(@affected_audit={expected_tasks},1,0));",
        "SELECT 'A','import_task_audit_log',@affected_audit;",
        "COMMIT;",
    ])
    output = mysql(config, "\n".join(statements))
    affected: dict[str, int] = {}
    for line in output.splitlines():
        row = line.split("\t")
        if len(row) == 3 and row[0] == "A":
            affected[row[1]] = int(row[2])
    expected_names = set(DEPENDENCY_TABLES) | {"question", "document_import_task", "import_task_audit_log"}
    if set(affected) != expected_names:
        raise GateError("Purge committed but affected-row evidence is incomplete; investigate before retrying")
    return {
        "status": "APPLIED",
        "manifestSha256": digest,
        "affectedCounts": affected,
        "cacheInvalidationRequired": ["categories", "studyStats", "adminOverview", "adminTrend"],
    }


def parser() -> argparse.ArgumentParser:
    root = argparse.ArgumentParser(description="W0 controlled legacy question purge")
    sub = root.add_subparsers(dest="command", required=True)
    dry = sub.add_parser("dry-run")
    dry.add_argument("--selection-file", required=True)
    apply_cmd = sub.add_parser("apply")
    apply_cmd.add_argument("--selection-file", required=True)
    apply_cmd.add_argument("--manifest", required=True)
    apply_cmd.add_argument("--backup-evidence", required=True)
    apply_cmd.add_argument("--approval-file", required=True)
    return root


def main() -> int:
    args = parser().parse_args()
    try:
        selection = validate_selection(load_json(args.selection_file))
        config = load_config()
        if args.command == "dry-run":
            print(json.dumps(build_manifest(config, selection), ensure_ascii=False, sort_keys=True))
            return 0
        manifest = validate_manifest(load_json(args.manifest))
        if manifest.get("selectionSha256") != sha256(selection):
            raise GateError("Manifest does not match the selection file")
        validate_approval(load_json(args.approval_file), manifest["manifestSha256"])
        if already_applied(config, manifest):
            print(json.dumps({"status": "ALREADY_APPLIED",
                              "manifestSha256": manifest["manifestSha256"]}, sort_keys=True))
            return 0
        live = build_manifest(config, selection)
        if not same_live_evidence(manifest, live):
            raise GateError("Database state changed after dry-run; create a new manifest and approval")
        print(json.dumps(apply_purge(config, selection, manifest, args.backup_evidence),
                         ensure_ascii=False, sort_keys=True))
        return 0
    except GateError as exc:
        print(f"W0 purge gate failed: {exc}", file=sys.stderr)
        return 2


if __name__ == "__main__":
    raise SystemExit(main())