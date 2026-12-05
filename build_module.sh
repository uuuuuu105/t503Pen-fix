#!/usr/bin/env bash
# 编译一个模块为可热更新的 jar：classes.dex + module.json
# 用法：./build_module.sh <id> <version> <显示名> <入口类> <源码目录>
# 例：./build_module.sh notes 1 便签 com.penfix.modules.notes.NotesModule modules/notes/v1/src
set -euo pipefail

ID="${1:?id}"
VER="${2:?version}"
NAME="${3:?name}"
ENTRY="${4:?entry}"
SRC="${5:?src dir}"

CACHE="${PENFIX_SDK_CACHE:-$HOME/sdkdl}"
BT="$CACHE/bt/android-14"
AJ="$CACHE/pf/android-13/android.jar"
HERE="$(cd "$(dirname "$0")" && pwd)"
OUT="$HERE/build_module/$ID-$VER"
DIST="$HERE/modules_dist"

if [ ! -d "$HERE/build/classes" ]; then
  echo "先跑 ./build_apk.sh，模块要链接宿主的 com.penfix.module.Module"
  exit 1
fi

rm -rf "$OUT"
mkdir -p "$OUT/classes" "$OUT/dex" "$DIST"

echo "[1/3] ecj 编译 $ID v$VER"
java -jar "$CACHE/ecj.jar" -1.8 -source 1.8 -target 1.8 -encoding UTF-8 \
  -bootclasspath "$AJ" -cp "$AJ:$HERE/build/classes" -nowarn \
  -d "$OUT/classes" $(find "$SRC" -name '*.java')

echo "[2/3] d8"
"$BT/d8" --min-api 24 --lib "$AJ" --classpath "$HERE/build/classes" \
  --output "$OUT/dex" $(find "$OUT/classes" -name '*.class')

cp "$OUT/dex/classes.dex" "$OUT/classes.dex"

python3 - "$OUT" "$ID" "$NAME" "$VER" "$ENTRY" <<'PY'
import json, sys
out, mid, name, ver, entry = sys.argv[1:6]
meta = {"id": mid, "name": name, "version": int(ver), "entry": entry}
open(out + "/module.json", "w", encoding="utf-8").write(
    json.dumps(meta, ensure_ascii=False, indent=1))
PY

echo "[3/3] 打包"
rm -f "$DIST/$ID-$VER.jar"
( cd "$OUT" && zip -q "$DIST/$ID-$VER.jar" classes.dex module.json )
# 同时出加密包：密钥只在本机，源码/仓库里都没有
if [ -f "$HOME/.config/penfix/module_secret" ]; then
  python3 "$HERE/tools/encrypt_module.py" "$DIST/$ID-$VER.jar" "$DIST/$ID-$VER.pmod"
else
  echo "  (跳过加密：没有 ~/.config/penfix/module_secret)"
fi
python3 "$HERE/make_index.py"
echo "OK -> $DIST/$ID-$VER.jar"
