#!/usr/bin/env bash
# 用 adb 驱动 HSJ 画笔颜色模块（模块 App 里的按钮等价物）
# 前置：LSPosed 启用 com.penfix.hsjcolor，作用域勾 net.huanci.hsjpro，且画世界Pro 已在跑
set -euo pipefail

ADB="${ADB:-adb}"
ACT=com.penfix.hsjcolor.CMD
PKG=net.huanci.hsjpro

send() { "$ADB" shell am broadcast -a "$ACT" -p "$PKG" "$@" >/dev/null; echo "[sent] $*"; }

case "${1:-help}" in
  get)   send --es cmd get ;;
  dump)  send --es cmd dump ;;
  set)   send --es cmd set --es hex "${2:?需要颜色 #RRGGBB}" ;;
  setall) send --es cmd setall --es hex "${2:?需要颜色 #RRGGBB}" ;;
  paint) send --es cmd paint --es hex "${2:?需要颜色 #RRGGBB}" ;;
  snap)  send --es cmd snap ;;
  diff)  send --es cmd diff ;;
  lock)  send --es cmd lock ;;
  unlock) send --es cmd unlock ;;
  diag)  send --es cmd diag ;;
  off)   send --es cmd off ;;
  trace) send --es cmd trace --ez on "${2:-true}" ;;
  log)   "$ADB" logcat -c; echo "开始抓 PF-HSJ（Ctrl-C 结束）"; "$ADB" logcat -s PF-HSJ:V ;;
  *) cat <<EOF
用法: $0 <cmd>
  get            读当前候选颜色
  dump           全量候选 + 字段路径
  set '#FF3366'  写活跃画笔（真状态，UI 会变）
  setall '#FF3366' 写全部高分候选（含列表预览）
  paint '#FF3366' Canvas 层覆盖（像素级，只影响落笔颜色）
  snap           拍字段快照（基线）
  diff           与基线对比，列出变了的字段
  lock           把变过且像颜色的字段锁成写入目标
  unlock         解锁
  diag           各层 hook 命中计数 + 根对象
  off            关覆盖
  trace on|off   开关 Paint.setColor 来源追踪
  log            跟日志
EOF
  ;;
esac
