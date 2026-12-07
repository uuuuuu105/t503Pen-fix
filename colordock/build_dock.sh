#!/usr/bin/env bash
# 构建 ColorDock 的两个 APK：
#   ../PenFix-ColorDock.apk        悬浮窗本体（正常装到系统，要悬浮窗权限）
#   ../PenFix-ColorDock-Hook.apk   Xposed 模块（装进容器，作用域勾两个 App）
set -euo pipefail

HERE="$(cd "$(dirname "$0")" && pwd)"
BT="${BT:-/home/user/sdkdl/bt/android-14}"
AJ="${AJ:-/home/user/sdkdl/pf/android-13/android.jar}"
ECJ="${ECJ:-/home/user/sdkdl/ecj.jar}"
KS="${KS:-$HERE/../keystore/penfix.jks}"
KS_PASS="${KS_PASS:-penfix123}"
AAR="$HERE/../../PenFixContainer/app/sdk/lib-release.aar"
XCP=/tmp/pf-xposed-api.jar

if [ ! -f "$XCP" ] || [ "$AAR" -nt "$XCP" ]; then
  rm -rf /tmp/pf-vaar && mkdir -p /tmp/pf-vaar
  unzip -o -q "$AAR" classes.jar -d /tmp/pf-vaar
  cp /tmp/pf-vaar/classes.jar "$XCP"
fi

build() {
  local dir="$1" out="$2" extra_cp="$3" extra_args="$4"
  echo "==== $dir"
  cd "$HERE/$dir"
  rm -rf build && mkdir -p build/classes build/dex

  # shellcheck disable=SC2086
  "$BT/aapt2" link -o build/base.apk -I "$AJ" \
    --manifest AndroidManifest.xml \
    --min-sdk-version 24 --target-sdk-version 33 \
    $extra_args --auto-add-overlay

  # shellcheck disable=SC2086
  java -jar "$ECJ" -1.8 -source 1.8 -target 1.8 -encoding UTF-8 \
    -bootclasspath "$AJ" -cp "$AJ:$extra_cp" -nowarn \
    -d build/classes $(find src -name '*.java')

  "$BT/d8" --min-api 24 --lib "$AJ" --output build/dex $(find build/classes -name '*.class')

  python3 - <<'PY'
import zipfile, shutil
shutil.copy('build/base.apk', 'build/unsigned.apk')
with zipfile.ZipFile('build/unsigned.apk', 'a', zipfile.ZIP_DEFLATED) as z:
    z.write('build/dex/classes.dex', 'classes.dex')
PY

  "$BT/zipalign" -f -p 4 build/unsigned.apk build/aligned.apk
  "$BT/apksigner" sign --ks "$KS" --ks-pass "pass:$KS_PASS" --key-pass "pass:$KS_PASS" \
    --ks-key-alias penfix --v1-signing-enabled true --v2-signing-enabled true \
    --out "$out" build/aligned.apk
  "$BT/apksigner" verify "$out" >/dev/null && echo "OK -> $out"
  ls -lh "$out"
}

build app   "$HERE/../PenFix-ColorDock.apk"      ""                ""
build hook  "$HERE/../PenFix-ColorDock-Hook.apk" "$XCP"            "-A assets"
