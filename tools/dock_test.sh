#!/usr/bin/env bash
# 不开悬浮窗也能验证 hook 是否在跑：adb 把端口转到本机，直接发一行命令
#
#   ./dock_test.sh reverie          读 ReveriePaint 当前色
#   ./dock_test.sh procraft         读 ProCraft 当前色
#   ./dock_test.sh reverie '#FF3366' 写
set -euo pipefail

ADB="${ADB:-adb}"
which_="$1"
[ $# -ge 2 ] && hex="$2" || hex=""

case "$which_" in
  rev*|reverie*) PORT=47311; PKG=com.reverie.paint ;;
  pro*)          PORT=47312; PKG=io.github.artcraftandroid.procraft ;;
  *) echo "用法: $0 reverie|procraft [#RRGGBB]"; exit 1 ;;
esac

$ADB forward "tcp:$PORT" "tcp:$PORT" >/dev/null

send() {
  python3 - "$PORT" "$1" <<'PY'
import socket, sys
port = int(sys.argv[1]); cmd = sys.argv[2]
s = socket.create_connection(("127.0.0.1", port), timeout=2)
s.sendall((cmd + "\n").encode())
print(s.recv(4096).decode().strip())
s.close()
PY
}

echo -n "PING -> "; send PING || true
if [ -n "$hex" ]; then
  echo -n "SET  -> "; send "SET $hex"
fi
echo -n "GET  -> "; send GET
