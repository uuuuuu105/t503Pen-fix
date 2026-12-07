#!/usr/bin/env bash
# 一条命令起 frida 并注入 HSJ 颜色脚本（FolkPatch / KernelPatch / Magisk / KernelSU 通用，只要 su 能用）
#
#   ./hsj_frida.sh              起 frida-server（没起就起）+ spawn 画世界Pro
#   ./hsj_frida.sh attach       注入到已在跑的进程
#   ./hsj_frida.sh setup        只推送/启动 frida-server
set -euo pipefail

ADB="${ADB:-adb}"
PKG=net.huanci.hsjpro
HERE="$(cd "$(dirname "$0")" && pwd)"
JS="$HERE/hsj_color_rw.js"
SRV=/data/local/tmp/frida-server

say() { printf '\033[36m%s\033[0m\n' "$*"; }
die() { printf '\033[31m%s\033[0m\n' "$*"; exit 1; }

[ -f "$JS" ] || die "找不到 $JS"

command -v frida >/dev/null || die "本机没装 frida：pip install frida-tools"

$ADB get-state >/dev/null 2>&1 || die "adb 没连上设备"

setup() {
  if $ADB shell "su -c 'ls $SRV'" >/dev/null 2>&1; then
    say "[1/3] frida-server 已在设备上"
  else
    local VER ARCH ZIP
    VER="$(frida --version)"
    ARCH="$($ADB shell getprop ro.product.cpu.abi | tr -d '\r')"
    case "$ARCH" in
      arm64*) ARCH=arm64 ;;
      armeabi*) ARCH=arm ;;
      x86_64*) ARCH=x86_64 ;;
      *) ARCH=x86 ;;
    esac
    ZIP="frida-server-$VER-android-$ARCH.xz"
    say "[1/3] 推送 frida-server $VER ($ARCH)"
    if [ ! -f "/tmp/$ZIP" ] && [ ! -f "/tmp/${ZIP%.xz}" ]; then
      curl -fL --retry 3 -o "/tmp/$ZIP" \
        "https://github.com/frida/frida/releases/download/$VER/$ZIP" \
        || die "下载失败，手动下 $ZIP 放到 /tmp 再跑一次"
      unxz -f "/tmp/$ZIP"
    fi
    [ -f "/tmp/${ZIP%.xz}" ] || unxz -f "/tmp/$ZIP"
    $ADB push "/tmp/${ZIP%.xz}" /data/local/tmp/fs.tmp >/dev/null
    $ADB shell "su -c 'mv /data/local/tmp/fs.tmp $SRV && chmod 755 $SRV'"
  fi

  say "[2/3] 起 frida-server"
  $ADB shell "su -c 'pkill -f frida-server || true'"
  $ADB shell "su -c '$SRV -D' &" >/dev/null 2>&1 || true
  sleep 2
  $ADB shell "su -c 'ps -A | grep frida-server'" || true

  say "[3/3] 转发端口"
  $ADB forward tcp:27042 tcp:27042 >/dev/null
}

case "${1:-spawn}" in
  setup)
    setup
    ;;
  attach)
    setup >/dev/null 2>&1 || true
    say "注入到已跑的 $PKG"
    frida -U -n "$PKG" -l "$JS"
    ;;
  spawn|*)
    setup
    say "spawn $PKG（帧停在启动前，脚本先挂上去）"
    echo
    echo "  起来后进一张画布，然后在控制台："
    echo "    r.get()            读候选"
    echo "    r.set('#FF3366')   写字段"
    echo "    r.paint('#FF3366') 画笔覆盖"
    echo "    r.off()            关覆盖"
    echo
    frida -U -f "$PKG" -l "$JS"
    ;;
esac
