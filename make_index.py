#!/usr/bin/env python3
"""扫描 modules_dist/ 下的模块 jar，生成 index.json（同一 id 只留最高版本）。"""
import hashlib
import json
import os
import zipfile

HERE = os.path.dirname(os.path.abspath(__file__))
DIST = os.path.join(HERE, "modules_dist")

best = {}
for name in sorted(os.listdir(DIST)):
    if not name.endswith(".jar"):
        continue
    path = os.path.join(DIST, name)
    with zipfile.ZipFile(path) as z:
        meta = json.loads(z.read("module.json").decode("utf-8"))
    mid = meta["id"]
    ver = int(meta["version"])
    if mid in best and best[mid]["version"] >= ver:
        continue
    h = hashlib.sha256(open(path, "rb").read()).hexdigest()
    entry = {
        "id": mid,
        "name": meta.get("name", mid),
        "version": ver,
        "entry": meta["entry"],
        "file": name,
        "size": os.path.getsize(path),
        "sha256": h,
    }
    pmod = os.path.join(DIST, "%s-%s.pmod" % (mid, ver))
    if os.path.exists(pmod):
        entry["enc"] = {
            "file": os.path.basename(pmod),
            "size": os.path.getsize(pmod),
            "sha256": hashlib.sha256(open(pmod, "rb").read()).hexdigest(),
            "min_host": "3.16.10",
        }
    best[mid] = entry

out = {"modules": [best[k] for k in sorted(best)]}
open(os.path.join(DIST, "index.json"), "w", encoding="utf-8").write(
    json.dumps(out, ensure_ascii=False, indent=1) + "\n")
print("index.json:", ", ".join("%s v%s" % (m["id"], m["version"]) for m in out["modules"]))
