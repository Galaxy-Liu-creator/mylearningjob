#!/usr/bin/env python3
"""Capture or verify redacted daily W0 post-purge observation evidence."""
from __future__ import annotations

import argparse
import datetime as dt
import importlib.util
import json
import subprocess
import sys
from pathlib import Path

SCRIPT_DIR = Path(__file__).resolve().parent
SPEC = importlib.util.spec_from_file_location("w0_purge", SCRIPT_DIR / "w0-legacy-question-purge.py")
if SPEC is None or SPEC.loader is None:
    raise RuntimeError("cannot load W0 purge helpers")
PURGE = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(PURGE)


def collect(selection: dict) -> dict:
    config = PURGE.load_config()
    statements = [
        "SET SESSION TRANSACTION ISOLATION LEVEL REPEATABLE READ;",
        "SET SESSION TRANSACTION READ ONLY;",
        "START TRANSACTION WITH CONSISTENT SNAPSHOT, READ ONLY;",
    ]
    for keeper in selection["keepStoredFileIds"]:
        statements.append(
            "SELECT 'K',"
            f"(SELECT COUNT(*) FROM document_import_task WHERE stored_file_id={keeper} "
            "AND import_type='QUESTION_BANK' AND status='PUBLISHED'),"
            f"(SELECT COUNT(*) FROM question WHERE source_stored_file_id={keeper}),"
            f"(SELECT COUNT(*) FROM answer_record ar JOIN question q ON q.id=ar.question_id "
            f"WHERE q.source_stored_file_id={keeper}),"
            f"(SELECT COUNT(*) FROM wrong_question w JOIN question q ON q.id=w.question_id "
            f"WHERE q.source_stored_file_id={keeper});"
        )
    statements.extend([
        f"SELECT 'M','legacy',COUNT(*) FROM question q WHERE {PURGE.target_predicate()};",
        "SELECT 'M','archived',COUNT(DISTINCT t.id) FROM document_import_task t "
        "JOIN import_task_audit_log a ON a.task_id=t.id "
        f"WHERE t.status='ARCHIVED' AND a.action='{PURGE.ACTION}';",
        "ROLLBACK;",
        "SET SESSION TRANSACTION READ WRITE;",
    ])
    rows = [line.split("\t") for line in PURGE.mysql(config, "\n".join(statements)).splitlines() if line]
    keepers = []
    metrics = {}
    for row in rows:
        if row[0] == "K" and len(row) == 5:
            keepers.append({
                "slot": len(keepers) + 1,
                "publishedTaskCount": int(row[1]),
                "questionCount": int(row[2]),
                "answerRecordCount": int(row[3]),
                "wrongQuestionCount": int(row[4]),
            })
        elif row[0] == "M" and len(row) == 3:
            metrics[row[1]] = int(row[2])
    if len(keepers) != 2 or any(item["publishedTaskCount"] != 1 for item in keepers):
        raise PURGE.GateError("keeper task mapping changed")
    if sum(item["questionCount"] for item in keepers) != selection["expectedKeeperQuestionCount"]:
        raise PURGE.GateError("keeper question count changed")
    if metrics.get("legacy") != 0:
        raise PURGE.GateError("LEGACY_URL_MATCHED is not zero")
    if metrics.get("archived", 0) < 1:
        raise PURGE.GateError("archived purge audit is missing")
    static_checks = (
        (
            r"getQuestionSourceKey|\.getFileUrl\(\)|find[A-Za-z0-9_]*By[A-Za-z0-9_]*FileUrl|"
            r"count[A-Za-z0-9_]*By[A-Za-z0-9_]*FileUrl|document_import_task[^\n]*file_url|"
            r"file_url[^\n]*document_import_task",
            ("src/main/java", "src/main/resources/mapper"),
        ),
        (
            r"fileUrl|file_url",
            ("src/main/java/com/example/learning/document/entity/DocumentImportTask.java",),
        ),
    )
    for pattern, paths in static_checks:
        static_gate = subprocess.run(
            ["git", "grep", "-n", "-E", pattern, "--", *paths],
            cwd=SCRIPT_DIR.parent,
            text=True,
            capture_output=True,
            check=False,
        )
        if static_gate.returncode == 0:
            raise PURGE.GateError("runtime import-task file_url read was detected")
        if static_gate.returncode != 1:
            raise PURGE.GateError("runtime import-task file_url scan could not complete")
    payload = {
        "schemaVersion": 1,
        "scope": "W0_POST_PURGE_OBSERVATION",
        "capturedAt": dt.datetime.now(dt.timezone.utc).isoformat(timespec="seconds"),
        "selectionSha256": PURGE.sha256(selection),
        "legacyUrlMatchedCount": metrics["legacy"],
        "archivedTaskCount": metrics["archived"],
        "keeperMetrics": keepers,
        "runtimeFileUrlReadCount": 0,
    }
    payload["observationSha256"] = PURGE.sha256(payload)
    return payload


def validate_baseline(baseline: dict, current: dict) -> None:
    digest = baseline.get("observationSha256")
    unsigned = {key: value for key, value in baseline.items() if key != "observationSha256"}
    if not isinstance(digest, str) or PURGE.sha256(unsigned) != digest:
        raise PURGE.GateError("observation baseline hash is invalid")
    if baseline.get("scope") != current.get("scope") or baseline.get("selectionSha256") != current.get("selectionSha256"):
        raise PURGE.GateError("observation baseline scope or selection differs")
    if baseline.get("legacyUrlMatchedCount") != 0 or current.get("legacyUrlMatchedCount") != 0:
        raise PURGE.GateError("LEGACY_URL_MATCHED must remain zero")
    if baseline.get("archivedTaskCount") != current.get("archivedTaskCount"):
        raise PURGE.GateError("archived task count changed")
    previous = baseline.get("keeperMetrics")
    latest = current.get("keeperMetrics")
    if not isinstance(previous, list) or len(previous) != 2 or len(latest) != 2:
        raise PURGE.GateError("keeper observation is incomplete")
    for before, after in zip(previous, latest, strict=True):
        if before.get("slot") != after.get("slot") or before.get("questionCount") != after.get("questionCount"):
            raise PURGE.GateError("keeper identity slot or question count changed")
        for counter in ("answerRecordCount", "wrongQuestionCount"):
            if int(after.get(counter, -1)) < int(before.get(counter, -1)):
                raise PURGE.GateError(f"keeper {counter} decreased")


def parser() -> argparse.ArgumentParser:
    root = argparse.ArgumentParser(description="W0 seven-day observation evidence")
    sub = root.add_subparsers(dest="command", required=True)
    capture = sub.add_parser("capture")
    capture.add_argument("--selection-file", required=True)
    verify = sub.add_parser("verify")
    verify.add_argument("--selection-file", required=True)
    verify.add_argument("--baseline", required=True)
    return root


def main() -> int:
    args = parser().parse_args()
    try:
        selection = PURGE.validate_selection(PURGE.load_json(args.selection_file))
        current = collect(selection)
        if args.command == "verify":
            validate_baseline(PURGE.load_json(args.baseline), current)
            current["status"] = "STABLE"
        print(json.dumps(current, ensure_ascii=False, sort_keys=True))
        return 0
    except PURGE.GateError as exc:
        print(f"W0 observation gate failed: {exc}", file=sys.stderr)
        return 2


if __name__ == "__main__":
    raise SystemExit(main())