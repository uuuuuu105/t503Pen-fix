#!/usr/bin/env bash
# 在你自己电脑上运行，不要在任何聊天/云端环境里跑。
# 用法：./push.sh git@github.com:你的用户名/PenFix.git
set -euo pipefail
URL="${1:?用法: ./push.sh <仓库地址>}"

if [ -n "$(git status --porcelain)" ]; then
  echo "有未提交改动，先 commit"
  exit 1
fi

git remote remove origin 2>/dev/null || true
git remote add origin "$URL"
git push -u origin main
echo "完成。去 GitHub 打 tag 发 Release："
echo "  git tag v1.1 && git push origin v1.1"
