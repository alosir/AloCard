#!/usr/bin/env bash
# AloCard → GitHub 自动同步。
# 用法：bash scripts/sync-github.sh ["提交说明"]   （无参数则用带时间戳的默认说明）
set -euo pipefail
cd "$(dirname "$0")/.."

MSG="${1:-chore: 自动同步 $(date '+%Y-%m-%d %H:%M')}"

git add -A
if git diff --cached --quiet; then
  echo "无变更，跳过提交"
else
  git commit -m "$MSG"
fi

# 先 rebase 远程变更，避免本地落后时 push 被拒（无远程变更时自然无操作）
if ! git pull --rebase origin main; then
  echo "错误：git pull --rebase 失败，可能是远程有新提交且与本地修改冲突。" >&2
  echo "请人工处理：git pull --rebase origin main 解决冲突后 git rebase --continue（或 git rebase --abort 放弃），再重新运行本脚本。" >&2
  exit 1
fi

git push origin main
echo "已同步到 GitHub main"
