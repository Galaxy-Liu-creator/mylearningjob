#!/usr/bin/env bash
set -euo pipefail

# 仅阻断可直接登录的历史演示凭据/示例 JWT；测试专用值与原始风险基线另行保留。
pattern='admin123|student123|dev-only-elite-academy-jwt-secret-change-before-sharing-2026|ci-only-randomized-jwt-key-material-32-bytes-minimum'

if matches="$(git grep -n -E "$pattern" -- . \
  ':(exclude)src/test/**' \
  ':(exclude)scripts/check-no-demo-credentials.sh' \
  ':(exclude)docs/代码整改方案/第一阶段/未关闭项解决计划.md' \
  ':(exclude)docs/代码整改方案/第一阶段/生产安全基线.md' \
  ':(exclude)docs/代码审查/**')"; then
  echo "发现生产范围或非归档文档中的固定演示凭据/示例 JWT：" >&2
  echo "$matches" >&2
  exit 1
fi

echo "演示凭据与示例 JWT 源码扫描通过"
