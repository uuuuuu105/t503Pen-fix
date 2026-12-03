#!/usr/bin/env bash
# 交叉编译 fixkey 到三个 ABI，产物直接落进 app/src/main/assets/bin/
set -euo pipefail
NDK="${ANDROID_NDK_HOME:-${ANDROID_NDK_ROOT:-}}"
if [ -z "$NDK" ] || [ ! -d "$NDK" ]; then
  echo "请先设置 ANDROID_NDK_HOME 指向 NDK r26+ 目录"
  exit 1
fi
BIN="$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin"
OUT="$(cd "$(dirname "$0")/.." && pwd)/app/src/main/assets/bin"
mkdir -p "$OUT"
$BIN/aarch64-linux-android24-clang      -O2 -Wall -s -o "$OUT/fixkey-arm64" "$(dirname "$0")/fixkey.c"
$BIN/armv7a-linux-androideabi24-clang   -O2 -Wall -s -o "$OUT/fixkey-arm"   "$(dirname "$0")/fixkey.c"
$BIN/x86_64-linux-android24-clang       -O2 -Wall -s -o "$OUT/fixkey-x64"   "$(dirname "$0")/fixkey.c"
ls -lh "$OUT"
