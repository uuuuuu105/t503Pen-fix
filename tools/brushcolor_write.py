#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
brushcolor_write.py — 把颜色"写"进绘制 App（走它自己的取色对话框，不注入）

为什么不用注入写：Qt/Krita 这类 App 的当前色是 C++ 堆上的 KoColor，
从 Frida 构造一个合法 KoColor 需要处理 sret 返回 + 色彩空间，极易崩；
而它们自己的取色面板本来就有 hex/RGB 输入框，走 UI 是最稳的写路径。
写完立刻截图回读校验，形成 写→验 闭环。

用法：
  # 1) 录一次坐标，写成 profile（见 tools/profiles/reveriepaint.json 模板）
  # 2) 写色
  python3 tools/brushcolor_write.py --profile tools/profiles/reveriepaint.json --hex FF3A7BD5
  # 3) 只回读校验（用 profile 里的 verify_rect）
  python3 tools/brushcolor_write.py --profile ... --read
  # 4) 面板坐标没对准时，加 --dry-run 只打印将要执行的动作
  python3 tools/brushcolor_write.py --profile ... --hex FF3A7BD5 --dry-run

profile 结构：
{
  "name": "reveriepaint",
  "verify_rect": [40, 120, 56, 56],
  "steps": [
    {"tap": [72, 148]},          # 点前景色块，打开取色器
    {"wait": 400},
    {"tap": [520, 860]},         # 点 hex 输入框
    {"wait": 250},
    {"key": "MOVE_END"},
    {"del": 12},                 # 清空旧值
    {"text": "{hex}"},           # {hex} 会被替换成不带 # 的 6/8 位
    {"wait": 120},
    {"key": "ENTER"},
    {"wait": 300},
    {"key": "BACK"}              # 关掉取色器；走不到就删掉这步
  ]
}

slot 语义：{hex} 是纯 hex；{hex8} 是 #AARRGGBB；{r} {g} {b} 是十进制。
"""

import argparse
import json
import os
import subprocess
import sys
import time

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from brushcolor_sample import sample  # noqa: E402


def adb(serial, *args):
    cmd = ["adb"]
    if serial:
        cmd += ["-s", serial]
    cmd += list(args)
    r = subprocess.run(cmd, stdout=subprocess.PIPE, stderr=subprocess.PIPE)
    if r.returncode != 0:
        raise RuntimeError(r.stderr.decode("utf-8", "replace").strip() or "adb failed")
    return r.stdout.decode("utf-8", "replace")


def parse_hex(s):
    s = s.strip().lstrip("#")
    if len(s) == 6:
        return (255, int(s[0:2], 16), int(s[2:4], 16), int(s[4:6], 16))
    if len(s) == 8:
        return (int(s[0:2], 16), int(s[2:4], 16), int(s[4:6], 16), int(s[6:8], 16))
    raise ValueError("hex 需要 6 位或 8 位")


def run_steps(serial, steps, rgba, dry, slow_text=False):
    a, r, g, b = rgba
    pure = "%02X%02X%02X" % (r, g, b)
    hex8 = "%02X%02X%02X%02X" % (a, r, g, b)

    for st in steps:
        if "tap" in st:
            x, y = st["tap"]
            print("  tap %d,%d" % (x, y))
            if not dry:
                adb(serial, "shell", "input", "tap", str(x), str(y))
        elif "swipe" in st:
            x1, y1, x2, y2, ms = st["swipe"]
            print("  swipe %d,%d -> %d,%d (%dms)" % (x1, y1, x2, y2, ms))
            if not dry:
                adb(serial, "shell", "input", "swipe",
                    str(x1), str(y1), str(x2), str(y2), str(ms))
        elif "wait" in st:
            ms = int(st["wait"])
            print("  wait %dms" % ms)
            if not dry:
                time.sleep(ms / 1000.0)
        elif "key" in st:
            k = st["key"]
            print("  key %s" % k)
            if not dry:
                adb(serial, "shell", "input", "keyevent", k)
        elif "del" in st:
            n = int(st["del"])
            print("  del x%d" % n)
            if not dry:
                for _ in range(n):
                    adb(serial, "shell", "input", "keyevent", "KEYCODE_DEL")
                    time.sleep(0.02)
        elif "text" in st:
            tpl = st["text"]
            s = (tpl.replace("{hex}", pure)
                    .replace("{hex8}", hex8)
                    .replace("{r}", str(r))
                    .replace("{g}", str(g))
                    .replace("{b}", str(b)))
            print("  text %r" % s)
            if not dry:
                if slow_text:
                    # Qt 的输入框偶发吞整串，逐字符发更稳
                    for ch in s:
                        adb(serial, "shell", "input", "text", ch)
                        time.sleep(0.03)
                else:
                    adb(serial, "shell", "input", "text", s)
        else:
            raise ValueError("不认识的 step: %r" % st)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--profile", required=True)
    ap.add_argument("--hex")
    ap.add_argument("--read", action="store_true", help="只回读校验")
    ap.add_argument("--dry-run", action="store_true")
    ap.add_argument("--slow-text", action="store_true")
    ap.add_argument("--serial")
    ap.add_argument("--expect-tol", type=int, default=6,
                    help="通道容差，默认 6（8bit）")
    a = ap.parse_args()

    prof = json.load(open(a.profile, encoding="utf-8"))
    serial = a.serial
    rect = prof.get("verify_rect")
    if not rect:
        ap.error("profile 缺 verify_rect，没法回读校验")

    if a.hex:
        rgba = parse_hex(a.hex)
        print("[write] %s -> #%02X%02X%02X (a=%d)" % (prof.get("name", "?"), rgba[1], rgba[2], rgba[3], rgba[0]))
        run_steps(serial, prof.get("steps", []), rgba, a.dry_run, a.slow_text)

    if a.dry_run:
        return

    time.sleep(0.15)
    got = sample(serial, rect[0], rect[1], rect[2], rect[3])
    print("[read ] %s  rgb%s" % (got["hex"], tuple(got["rgb"])))

    if a.hex:
        want = (rgba[1], rgba[2], rgba[3])
        got_rgb = tuple(got["rgb"])
        diff = max(abs(want[i] - got_rgb[i]) for i in range(3))
        ok = diff <= a.expect_tol
        print("[check] want %s got %s  maxdiff=%d  %s" %
              ("#%02X%02X%02X" % want, got["hex"], diff, "PASS" if ok else "FAIL"))
        sys.exit(0 if ok else 2)


if __name__ == "__main__":
    main()
