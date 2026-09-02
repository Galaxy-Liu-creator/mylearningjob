"""W0.5 后续：把两份计算机网络习题 PDF 通过真实 V11+ 导入链路导进 learning_platform。

刻意用 Python 而不是 curl：Git Bash 会把 multipart 的中文文件名和 JSON 里的中文按 GBK 发出，
存进库就是乱码（已实测）。这里全程显式 UTF-8。

流程与 DocumentImportController 一致：
    upload -> createTask -> parse -> ai-extract(异步) -> 轮询 preview -> publish
"""
import io
import json
import mimetypes
import os
import sys
import time
import urllib.request
import uuid

BASE = "http://localhost:8080"
SUBJECT_ID = 6  # 计算机网络原理
SRC_DIR = ("E:\\考试+作业+实验\\计算机网络原理\\考试复习资料\\"
           "《深入浅出计算机网络（微课视频版）》配套习题及答案解析")
FILES = [
    "第1章 概述 习题答案及解析.pdf",
    "第2章 物理层 习题答案及解析.pdf",
]
# 已上传成功的 stored_file_id，复用以免重复上传耗尽每日额度。
EXISTING = {"第1章 概述 习题答案及解析.pdf": 2, "第2章 物理层 习题答案及解析.pdf": 3}
# 已建好的导入任务，复用以免留下一堆废弃任务行。
EXISTING_TASKS = {"第1章 概述 习题答案及解析.pdf": 17, "第2章 物理层 习题答案及解析.pdf": 18}

# 令牌路径由调用方给出（Windows 上的 Python 不认 Git Bash 的 /tmp）。
# 令牌只从受控文件读取，不接受命令行明文参数。
JWT_FILE = os.environ.get("IMPORT_JWT_FILE")
if not JWT_FILE or not os.path.isfile(JWT_FILE):
    sys.exit("需要设置 IMPORT_JWT_FILE 指向可读的令牌文件")
with io.open(JWT_FILE, encoding="utf-8") as fh:
    JWT = fh.read().strip()


def request(method, path, body=None, headers=None, raw=None, content_type=None):
    url = BASE + path
    hdrs = {"Authorization": "Bearer " + JWT}
    if headers:
        hdrs.update(headers)
    if raw is not None:
        data = raw
        hdrs["Content-Type"] = content_type
    elif body is not None:
        data = json.dumps(body, ensure_ascii=False).encode("utf-8")
        hdrs["Content-Type"] = "application/json; charset=utf-8"
    else:
        data = None
    req = urllib.request.Request(url, data=data, headers=hdrs, method=method)
    try:
        with urllib.request.urlopen(req, timeout=600) as resp:
            return resp.status, json.loads(resp.read().decode("utf-8"))
    except urllib.error.HTTPError as exc:
        return exc.code, json.loads(exc.read().decode("utf-8") or "{}")


def upload(path, filename):
    """手写 multipart，确保 filename 以 UTF-8 字节写入。"""
    boundary = "----EliteAcademy" + uuid.uuid4().hex
    with open(path, "rb") as fh:
        payload = fh.read()
    ctype = mimetypes.guess_type(filename)[0] or "application/octet-stream"
    body = io.BytesIO()
    body.write(("--%s\r\n" % boundary).encode("utf-8"))
    body.write(('Content-Disposition: form-data; name="file"; filename="%s"\r\n' % filename).encode("utf-8"))
    body.write(("Content-Type: %s\r\n\r\n" % ctype).encode("utf-8"))
    body.write(payload)
    body.write(("\r\n--%s--\r\n" % boundary).encode("utf-8"))
    return request("POST", "/api/upload", raw=body.getvalue(),
                   content_type="multipart/form-data; boundary=" + boundary)


def run(filename):
    path = os.path.join(SRC_DIR, filename)
    size = os.path.getsize(path)
    print("\n=== %s (%.2f MB) ===" % (filename, size / 1024 / 1024))

    stored_id = EXISTING.get(filename)
    if stored_id:
        print("  复用已上传 stored_file_id=%s" % stored_id)
    else:
        status, res = upload(path, filename)
        if status != 200 or res.get("code") != 200:
            print("  上传失败:", status, res)
            return None
        stored_id = res["data"]["id"]
        print("  上传 OK stored_file_id=%s original_name=%s" % (stored_id, res["data"]["filename"]))

    task_id = EXISTING_TASKS.get(filename)
    if task_id:
        print("  复用已建任务 task_id=%s" % task_id)
    else:
        status, res = request("POST", "/api/import-tasks", {
            "fileName": filename,
            "storedFileId": stored_id,
            "importType": "QUESTION_BANK",
            "subjectId": SUBJECT_ID,
        })
        if status != 200 or res.get("code") != 200:
            print("  建任务失败:", status, res)
            return None
        task_id = res["data"]["id"]
        print("  任务 OK task_id=%s status=%s" % (task_id, res["data"].get("status")))

    status, res = request("POST", "/api/import-tasks/%d/parse" % task_id)
    print("  解析:", status, res.get("code"), res.get("data", {}).get("status") if res.get("data") else res.get("message"))
    if status != 200 or res.get("code") != 200:
        return task_id

    status, res = request("POST", "/api/import-tasks/%d/ai-extract" % task_id)
    print("  抽取已提交:", status, res.get("code"), res.get("message"))
    if status != 200 or res.get("code") != 200:
        return task_id

    for attempt in range(120):
        time.sleep(10)
        status, res = request("GET", "/api/import-tasks/%d/preview" % task_id)
        data = res.get("data") or {}
        st = data.get("status")
        if attempt % 3 == 0:
            print("    轮询 %ds status=%s" % ((attempt + 1) * 10, st))
        if st in ("REVIEWING", "FAILED"):
            print("  抽取结束 status=%s 题目数=%s" % (st, len(data.get("previewQuestions") or [])))
            if st == "FAILED":
                print("  失败原因:", data.get("errorMessage"))
            break
    return task_id


if __name__ == "__main__":
    ids = [run(name) for name in FILES]
    print("\ntask_ids =", ids)
