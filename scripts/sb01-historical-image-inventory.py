#!/usr/bin/env python3
"""SB-01 historical image inventory with aggregate-only, read-only output.

The MySQL result may contain internal stored-file identifiers while held in memory so
that a deterministic manifest hash can be produced. Identifiers, names, URLs and user
data are never written to stdout or stderr.
"""

from __future__ import annotations

import hashlib
import json
import os
import subprocess
import sys
from collections import Counter
from pathlib import Path


ROW_COLUMNS = 9


def load_config() -> dict[str, str]:
    values: dict[str, str] = {}
    dotenv = Path(".env")
    if dotenv.is_file():
        for raw_line in dotenv.read_text(encoding="utf-8").splitlines():
            line = raw_line.strip()
            if not line or line.startswith("#") or "=" not in line:
                continue
            key, value = line.split("=", 1)
            values[key.strip()] = value.strip().strip('"').strip("'")
    values.update({key: value for key, value in os.environ.items() if value is not None})
    return values


def inventory_query() -> str:
    return r"""
SET SESSION TRANSACTION READ ONLY;
START TRANSACTION WITH CONSISTENT SNAPSHOT, READ ONLY;
SELECT 'ROW', f.id, f.status, f.visibility, f.size_bytes,
       (SELECT COUNT(*) FROM user u
        WHERE u.avatar = CONCAT('/api/files/', f.id, '/download?inline=true')) AS avatar_refs,
       (SELECT COUNT(*) FROM subject s
        WHERE s.cover_url = CONCAT('/api/public/files/', f.id)) AS cover_refs,
       ((SELECT COUNT(*) FROM document_import_task t WHERE t.stored_file_id=f.id)
        + (SELECT COUNT(*) FROM learning_resource r WHERE r.stored_file_id=f.id)
        + (SELECT COUNT(*) FROM question q WHERE q.source_stored_file_id=f.id)) AS business_refs,
       COALESCE((SELECT a.action FROM stored_file_publication_audit a
                 WHERE a.stored_file_id=f.id ORDER BY a.created_at DESC,a.id DESC LIMIT 1),'NONE')
FROM stored_file f
WHERE f.purpose='IMAGE'
ORDER BY f.id;

SELECT 'SUMMARY','legacy_avatar_upload',COUNT(*),'','','','','',''
FROM user WHERE avatar LIKE '/upload/%'
UNION ALL
SELECT 'SUMMARY','legacy_subject_upload',COUNT(*),'','','','','',''
FROM subject WHERE cover_url LIKE '/upload/%'
UNION ALL
SELECT 'SUMMARY','unmapped_avatar_route',COUNT(*),'','','','','',''
FROM user u LEFT JOIN stored_file f
  ON u.avatar=CONCAT('/api/files/',f.id,'/download?inline=true')
WHERE u.avatar IS NOT NULL AND u.avatar<>'' AND u.avatar NOT LIKE '/upload/%' AND f.id IS NULL
UNION ALL
SELECT 'SUMMARY','unmapped_subject_route',COUNT(*),'','','','','',''
FROM subject s LEFT JOIN stored_file f
  ON s.cover_url=CONCAT('/api/public/files/',f.id)
WHERE s.cover_url IS NOT NULL AND s.cover_url<>'' AND s.cover_url NOT LIKE '/upload/%' AND f.id IS NULL;
ROLLBACK;
"""


def classify(row: list[str]) -> str:
    avatar_refs = int(row[5])
    cover_refs = int(row[6])
    business_refs = int(row[7])
    total_refs = avatar_refs + cover_refs + business_refs
    if total_refs > 1:
        return "shared_reference_conflict"
    if avatar_refs:
        return "private_avatar"
    if cover_refs:
        return "subject_cover"
    if business_refs:
        return "other_business_reference"
    return "unreferenced_image"


def summarize(lines: list[str]) -> dict[str, object]:
    categories: Counter[str] = Counter()
    states: Counter[str] = Counter()
    anomalies: Counter[str] = Counter()
    external: Counter[str] = Counter()
    manifest_rows: list[str] = []
    total_bytes = 0

    for line in lines:
        fields = line.rstrip("\n").split("\t")
        if not fields or fields[0] == "":
            continue
        if fields[0] == "SUMMARY":
            external[fields[1]] += int(fields[2])
            continue
        if fields[0] != "ROW" or len(fields) != ROW_COLUMNS:
            raise ValueError("unexpected inventory result shape")

        categories[classify(fields)] += 1
        states[f"{fields[2]}:{fields[3]}"] += 1
        total_bytes += int(fields[4])
        latest_action = fields[8]
        if fields[3] == "PUBLISHED_PUBLIC" and latest_action != "PUBLISH":
            anomalies["published_without_current_publish_audit"] += 1
        if fields[3] == "PRIVATE" and latest_action == "PUBLISH":
            anomalies["private_with_current_publish_audit"] += 1
        if int(fields[6]) > 0 and (fields[2] != "SAFE" or fields[3] != "PUBLISHED_PUBLIC"):
            anomalies["subject_cover_not_safely_public"] += 1
        if int(fields[5]) > 0 and fields[3] != "PRIVATE":
            anomalies["avatar_not_private"] += 1
        manifest_rows.append("|".join(fields[1:]))

    manifest = "\n".join(manifest_rows).encode("utf-8")
    return {
        "schemaVersion": 1,
        "mode": "READ_ONLY_AGGREGATE",
        "imageCount": sum(categories.values()),
        "imageBytes": total_bytes,
        "categories": dict(sorted(categories.items())),
        "stateDistribution": dict(sorted(states.items())),
        "anomalies": dict(sorted((anomalies + external).items())),
        "manifestSha256": hashlib.sha256(manifest).hexdigest(),
        "sensitiveDetailsEmitted": False,
    }


def self_test() -> None:
    rows = [
        "ROW\t101\tSAFE\tPRIVATE\t100\t1\t0\t0\tNONE",
        "ROW\t102\tSAFE\tPUBLISHED_PUBLIC\t200\t0\t1\t0\tPUBLISH",
        "ROW\t103\tSAFE\tPRIVATE\t300\t0\t0\t0\tNONE",
        "SUMMARY\tlegacy_avatar_upload\t2\t\t\t\t\t\t",
    ]
    result = summarize(rows)
    rendered = json.dumps(result, ensure_ascii=False, sort_keys=True)
    assert result["imageCount"] == 3
    assert result["categories"] == {
        "private_avatar": 1,
        "subject_cover": 1,
        "unreferenced_image": 1,
    }
    assert "101" not in rendered and "/api/" not in rendered
    print("SB-01 inventory self-test passed")


def main() -> None:
    if sys.argv[1:] == ["--self-test"]:
        self_test()
        return
    if len(sys.argv) != 1:
        raise SystemExit("Usage: sb01-historical-image-inventory.py [--self-test]")

    config = load_config()
    required = ("DB_NAME", "DB_USERNAME", "DB_PASSWORD")
    if any(not config.get(key) for key in required):
        raise SystemExit("Missing database configuration; no connection attempted")

    process_env = os.environ.copy()
    process_env["MYSQL_PWD"] = config["DB_PASSWORD"]
    result = subprocess.run(
        [
            "mysql", "--no-defaults", "--protocol=TCP", "--batch", "--raw", "--skip-column-names",
            "--default-character-set=utf8mb4", "--connect-timeout=10",
            "-h", config.get("DB_HOST", "localhost"), "-P", str(config.get("DB_PORT", "3306")),
            "-u", config["DB_USERNAME"], config["DB_NAME"],
        ],
        input=inventory_query(), text=True, encoding="utf-8", capture_output=True, env=process_env,
    )
    if result.returncode:
        raise SystemExit(f"Read-only inventory failed (mysql exit {result.returncode}); no evidence accepted")
    try:
        report = summarize(result.stdout.splitlines())
    except (ValueError, IndexError) as exception:
        raise SystemExit("Read-only inventory returned an unexpected shape; no evidence accepted") from exception
    print(json.dumps(report, ensure_ascii=False, sort_keys=True, indent=2))


if __name__ == "__main__":
    main()
