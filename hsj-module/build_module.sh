#!/usr/bin/env bash
# 打包 HSJ 颜色探针 Xposed 模块
# 依赖：build-tools 34、android-33 android.jar、ecj、PenFix keystore
set -euo pipefail

HERE="$(cd "$(dirname "$0")" && pwd)"
BT="${BT:-/home/user/sdkdl/bt/android-14}"
AJ="${AJ:-/home/user/sdkdl/pf/android-13/android.jar}"
ECJ="${ECJ:-/home/user/sdkdl/ecj.jar}"
KS="${KS:-$HERE/../keystore/penfix.jks}"
KS_PASS="${KS_PASS:-penfix123}"
OUT="${1:-$HERE/../PenFix-HSJColorProbe-v1.0.apk}"

# Xposed / SandHook API 从容器引擎的 classes.jar 里取，保证签名一致
AAR="$HERE/../../PenFixContainer/app/sdk/lib-release.aar"
CP=/tmp/pf-xposed-api.jar
if [ ! -f "$CP" ] || [ "$AAR" -nt "$CP" ]; then
  rm -rf /tmp/pf-vaar && mkdir -p /tmp/pf-vaar
  unzip -o -q "$AAR" classes.jar -d /tmp/pf-vaar
  cp /tmp/pf-vaar/classes.jar "$CP"
fi

cd "$HERE"
rm -rf build && mkdir -p build/classes build/dex

"$BT/aapt2" link -o build/base.apk -I "$AJ" \
  --manifest AndroidManifest.xml \
  --min-sdk-version 24 --target-sdk-version 33 \
  -A assets --auto-add-overlay

java -jar "$ECJ" -1.8 -source 1.8 -target 1.8 -encoding UTF-8 \
  -bootclasspath "$AJ" -cp "$AJ:$CP" -nowarn \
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
  --out "$OUT" build/aligned.apk
"$BT/apksigner" verify "$OUT" && echo "OK -> $OUT"
ls -lh "$OUT"
