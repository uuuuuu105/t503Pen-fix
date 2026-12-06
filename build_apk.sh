#!/usr/bin/env bash
# PenFix 一键出包：缺什么下载什么，第二次起全走缓存。
# 用法：
#   ./build_apk.sh                 # 用默认缓存目录 ~/sdkdl
#   PENFIX_SDK_CACHE=/x/y ./build_apk.sh
set -euo pipefail

# 密钥口令从环境变量读，不写进仓库
if [ -z "${KS_PASS:-}" ]; then
  read -r -s -p "keystore 口令（keystore/README.txt 里有）: " KS_PASS
  echo
fi

VN="${1:-1.1}"          # 版本名
VC="${2:-2}"            # versionCode，每次发版必须递增，否则装不上
if ! grep -q "NOTES.put(\"$VN\"" app/src/main/java/com/penfix/Changelog.java 2>/dev/null; then
  echo "!! Changelog.java 缺少 $VN 条目：更新后首次启动会显示「本次更新没有登记说明」" >&2
  if [ "${PENFIX_STRICT_CHANGELOG:-0}" = "1" ]; then
    exit 1
  fi
fi

CACHE="${PENFIX_SDK_CACHE:-$HOME/sdkdl}"
BT="$CACHE/bt/android-14"
AJ="$CACHE/pf/android-13/android.jar"
HERE="$(cd "$(dirname "$0")" && pwd)"
BASE="https://dl.google.com/android/repository"

mkdir -p "$CACHE"

need() { [ -e "$1" ] || return 0; return 1; }

# ---------- 1. build-tools ----------
if [ ! -x "$BT/aapt2" ]; then
  echo "[1/4] 下载 build-tools 34 (~59MB)"
  [ -f "$CACHE/build-tools.zip" ] || curl -# -L -o "$CACHE/build-tools.zip" "$BASE/build-tools_r34-linux.zip"
  rm -rf "$CACHE/bt" && mkdir -p "$CACHE/bt"
  unzip -q "$CACHE/build-tools.zip" -d "$CACHE/bt"
else
  echo "[1/4] build-tools 已就绪"
fi

# ---------- 2. android platform ----------
if [ ! -f "$AJ" ]; then
  echo "[2/4] 下载 android-33 platform (~65MB)"
  [ -f "$CACHE/platform33.zip" ] || curl -# -L -o "$CACHE/platform33.zip" "$BASE/platform-33-ext3_r03.zip"
  rm -rf "$CACHE/pf" && mkdir -p "$CACHE/pf"
  unzip -q "$CACHE/platform33.zip" -d "$CACHE/pf"
else
  echo "[2/4] platform 已就绪"
fi

# ---------- 3. ecj 编译器（3MB，替代 javac） ----------
if [ ! -f "$CACHE/ecj.jar" ]; then
  echo "[3/4] 下载 ecj 编译器 (~3MB)"
  curl -# -L -o "$CACHE/ecj.jar" \
    "https://repo1.maven.org/maven2/org/eclipse/jdt/ecj/3.33.0/ecj-3.33.0.jar"
else
  echo "[3/4] ecj 已就绪"
fi

# ---------- 4. 编译 ----------
echo "[4/4] 编译打包"
cd "$HERE"
rm -rf build && mkdir -p build/gen build/classes build/dex

python3 - <<'PY'
s = open('app/src/main/AndroidManifest.xml', encoding='utf-8').read()
s = s.replace('<manifest xmlns:android="http://schemas.android.com/apk/res/android">',
              '<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="com.penfix">')
open('build/AndroidManifest.xml', 'w', encoding='utf-8').write(s)
PY

# 历史版本索引：assets/history 里的 APK 增删后自动更新
if [ -f tools/gen_history_index.py ]; then
  AAPT2="$BT/aapt2" python3 tools/gen_history_index.py
fi

"$BT/aapt2" compile --dir app/src/main/res -o build/res.zip
# 模块加密密钥：只存在本机 ~/.config/penfix/module_secret，生成到 build/，不进仓库/源码包
python3 - <<'PY'
import os, secrets
p = os.path.expanduser('~/.config/penfix/module_secret')
os.makedirs(os.path.dirname(p), exist_ok=True)
if not os.path.exists(p) or len(open(p).read().strip()) < 64:
    open(p, 'w').write(secrets.token_hex(32) + "\n")
sec = bytes.fromhex(open(p).read().strip())
vals = ','.join(str(b ^ 0x5A) for b in sec)
os.makedirs('build/gen/com/penfix', exist_ok=True)
open('build/gen/com/penfix/ModuleKey.java', 'w').write(
    'package com.penfix;\n\npublic final class ModuleKey {\n'
    '    private static final int[] X = {%s};\n\n'
    '    public static byte[] secret() {\n'
    '        byte[] o = new byte[X.length];\n'
    '        for (int i = 0; i < X.length; i++) o[i] = (byte) (X[i] ^ 0x5A);\n'
    '        return o;\n'
    '    }\n}\n' % vals)
PY

"$BT/aapt2" link -o build/base.apk -I "$AJ" \
  --manifest build/AndroidManifest.xml --java build/gen \
  --min-sdk-version 24 --target-sdk-version 33 \
  --version-code "$VC" --version-name "$VN" \
  -A app/src/main/assets \
  -R build/res.zip --auto-add-overlay

java -jar "$CACHE/ecj.jar" -1.8 -source 1.8 -target 1.8 -encoding UTF-8 \
  -bootclasspath "$AJ" -cp "$AJ" -nowarn -proceedOnError \
  -d build/classes \
  $(find app/src/main/java -name '*.java') build/gen/com/penfix/R.java build/gen/com/penfix/ModuleKey.java

"$BT/d8" --min-api 24 --lib "$AJ" --output build/dex $(find build/classes -name '*.class')

python3 - <<'PY'
import zipfile, shutil
shutil.copy('build/base.apk', 'build/unsigned.apk')
with zipfile.ZipFile('build/unsigned.apk', 'a', zipfile.ZIP_DEFLATED) as z:
    z.write('build/dex/classes.dex', 'classes.dex')
PY

"$BT/zipalign" -f -p 4 build/unsigned.apk build/aligned.apk

if [ ! -f keystore/penfix.jks ]; then
  keytool -genkeypair -keystore keystore/penfix.jks -storepass "$KS_PASS" -keypass "$KS_PASS" \
    -alias penfix -keyalg RSA -keysize 2048 -validity 10950 \
    -dname "CN=PenFix, OU=Dev, O=PenFix, L=NA, S=NA, C=CN" >/dev/null 2>&1
fi

"$BT/apksigner" sign --ks keystore/penfix.jks --ks-pass "pass:$KS_PASS" \
  --v1-signing-enabled true --v2-signing-enabled true --v3-signing-enabled true \
  --key-pass "pass:$KS_PASS" --ks-key-alias penfix \
  --out "PenFix-v$VN.apk" build/aligned.apk

"$BT/apksigner" verify "PenFix-v$VN.apk" && echo "OK -> $HERE/PenFix-v$VN.apk"
ls -lh "PenFix-v$VN.apk"
