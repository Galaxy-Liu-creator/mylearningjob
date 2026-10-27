#!/usr/bin/env python3
"""用最小合成提示词检查 River Chat 接口；不输出密钥或响应正文。"""

import argparse
import json
import os
from pathlib import Path
import shlex
import sys
import time
from urllib.error import HTTPError, URLError
from urllib.parse import urlsplit
from urllib.request import HTTPRedirectHandler, Request, build_opener


class NoRedirect(HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None


def open_request(request):
    # 诊断只访问配置的端点，避免重定向转发 Bearer 头。
    return build_opener(NoRedirect()).open(request, timeout=20)


def load_config(env_file):
    values = {
        "AI_BASE_URL": "https://api.river.ai/v1",
        "AI_MODEL": "deepseek-ai/DeepSeek-V4.1-Flash-1017",
        "AI_API_KEY": "",
    }
    if env_file.exists():
        for line in env_file.read_text(encoding="utf-8-sig").splitlines():
            name, sep, raw = line.strip().removeprefix("export ").partition("=")
            name = name.strip()
            if sep and name in values:
                parts = shlex.split(raw, comments=True)
                if len(parts) > 1:
                    raise ValueError("AI 配置格式错误，请使用双引号包裹含空格的值")
                values[name] = parts[0] if parts else ""
    for name in values:
        if name in os.environ:
            values[name] = os.environ[name]
    values = {name: value.strip() for name, value in values.items()}
    base = urlsplit(values["AI_BASE_URL"])
    if (base.scheme not in ("http", "https") or not base.hostname
            or base.username is not None or base.password is not None or base.query or base.fragment):
        raise ValueError("AI_BASE_URL 应为不含凭据、查询参数和片段的 HTTP(S) 基础地址")
    if not values["AI_MODEL"]:
        raise ValueError("请设置 AI_MODEL")
    return values


def check(config):
    key = config["AI_API_KEY"]
    headers = {"Content-Type": "application/json", "Accept": "text/event-stream",
               "User-Agent": "EliteAcademy/1.0"}
    if key:
        headers["Authorization"] = "Bearer " + key
    payload = {"model": config["AI_MODEL"], "messages": [{"role": "user", "content": "Reply only OK."}],
               "max_tokens": 64, "reasoning_effort": "none", "stream": True}
    request = Request(config["AI_BASE_URL"].rstrip("/") + "/chat/completions",
                      data=json.dumps(payload).encode(), headers=headers, method="POST")
    try:
        with open_request(request) as response:
            if not key:
                print(f"HTTP {response.status}；尚未填写 AI_API_KEY，认证生成测试待执行。")
                return 2
            done = False
            has_content = False
            started = time.monotonic()
            for raw in response:
                if time.monotonic() - started > 30:
                    raise TimeoutError()
                line = raw.decode("utf-8").strip()
                if not line.startswith("data:"):
                    continue
                data = line[5:].strip()
                if data == "[DONE]":
                    done = True
                    break
                node = json.loads(data)
                if "error" in node:
                    raise ValueError("AI 返回错误事件，请检查账户、模型和配额")
                choices = node.get("choices")
                if not isinstance(choices, list):
                    raise ValueError("AI 响应缺少 choices 数组")
                if not choices and "usage" in node:
                    continue
                if not choices:
                    raise ValueError("AI 响应的 choices 为空")
                choice = choices[0]
                if choice.get("finish_reason") not in (None, "stop"):
                    raise ValueError("AI 输出被截断或未正常完成")
                content = choice["delta"].get("content")
                if content is not None and not isinstance(content, str):
                    raise ValueError("AI 响应 content 类型错误")
                has_content |= bool(content and content.strip())
            if not done or not has_content:
                raise ValueError("AI 响应为空或缺少 [DONE] 结束帧")
        print("成功：Bearer 认证、Chat 流式生成和 [DONE] 结束帧均通过。")
        return 0
    except HTTPError as error:
        status = error.code
        error.close()
        if not key and status in (401, 403):
            print(f"连接成功：服务返回 HTTP {status}；请填写 AI_API_KEY 后重跑认证生成测试。")
            return 2
        print(f"接口返回 HTTP {status}；请检查 Key、模型权限及账户额度。")
    except (URLError, TimeoutError, OSError):
        print("连接失败或超时；请检查网络和 AI_BASE_URL。")
    except (ValueError, KeyError, TypeError, AttributeError, IndexError):
        print("响应校验失败：需要非空回答、正常完成状态和 [DONE] 结束帧。")
    return 1


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--env-file", type=Path,
                        default=Path(__file__).resolve().parents[1] / ".env")
    args = parser.parse_args()
    try:
        return check(load_config(args.env_file))
    except (ValueError, OSError):
        print("配置读取失败；请检查 .env 的 AI_BASE_URL、AI_MODEL 和 AI_API_KEY。")
        return 1


if __name__ == "__main__":
    sys.exit(main())
