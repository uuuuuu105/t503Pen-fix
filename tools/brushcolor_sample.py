#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
brushcolor_sample.py — 读绘制 App 当前画笔颜色（不注入、不改对端进程）

原理：root 只用来 screencap，取屏幕原始 RGBA，裁出前景色小方块，取中位数。
对 ReveriePaint(Krita 内核) / Procraft / 任何自绘或原生 UI 都成立，
因为它读的是"最终显示出来的那个颜色"，与 App 内部用什么色彩空间无关。

用法：
  # 先量一次色块坐标（开发者选项里开"指针位置"最省事），再填 --rect
  python3 brushcolor_sample.py --rect 40,120,56,56
  python3 brushcolor_sample.py --pixel 68,148 --watch 0.3
  python3 brushcolor_sample.py --rect 40,120,56,56 --json
  python3 brushcolor_sample.py --rect 40,120,56,56 --serial 192.168.1.20:5555

参数：
  --rect x,y,w,h   采样矩形（设备物理像素，左上角原点）
  --pixel x,y      单像素模式（等价于 1x1 rect）
  --watch 秒       持续采样，行内刷新，Ctrl-C 退出
  --json           输出 JSON，方便 PenFix/adb forward 那条链路直接吃

依赖：adb 在 PATH 里；设备已 root（su 可用）。不需要 PIL。
"""

import argparse
import json
import struct
import subprocess
import sys
import time


def adb(serial, *args, binary=False):
    cmd = ["adb"]
    if serial:
        cmd += ["-s", serial]
    cmd += list(args)
    out = subprocess.run(cmd, stdout=subprocess.PIPE, stderr=subprocess.PIPE)
    if out.returncode != 0:
        raise RuntimeError(out.stderr.decode("utf-8", "replace").strip() or "adb failed")
    return out.stdout if binary else out.stdout.decode("utf-8", "replace")


def screencap_raw(serial):
    """返回 (w, h, pixels_bytes)，像素为 RGBA_8888，行优先。"""
    # 必须走 su：非 root 的 screencap 在部分 ROM 上直接拒绝
    data = adb(serial, "exec-out", "su -c screencap", binary=True)
    if len(data) < 16:
        raise RuntimeError("screencap 返回空数据，检查 su 授权")
    w, h, fmt = struct.unpack_from("<III", data, 0)
    if not (0 < w <= 8192 and 0 < h <= 8192):
        raise RuntimeError("screencap 头解析失败：%d x %d" % (w, h))
    # Android 9+ 头部多一个 colorspace 字段，用总长度反推，别写死 12/16
    header = len(data) - w * h * 4
    if header not in (12, 16):
        raise RuntimeError("screencap 头的长度异常：%d" % header)
    return w, h, data[header:]


def crop(w, h, buf, x, y, cw, ch):
    x = max(0, min(x, w - 1))
    y = max(0, min(y, h - 1))
    cw = max(1, min(cw, w - x))
    ch = max(1, min(ch, h - y))
    px = []
    for row in range(y, y + ch):
        base = (row * w + x) * 4
        for i in range(cw):
            o = base + i * 4
            r, g, b, a = buf[o], buf[o + 1], buf[o + 2], buf[o + 3]
            if a >= 200:  # 丢半透明，避免取到阴影/高光叠加
                px.append((r, g, b))
    return px


def median_color(px):
    if not px:
        return None
    n = len(px) // 2
    r = sorted(p[0] for p in px)[n]
    g = sorted(p[1] for p in px)[n]
    b = sorted(p[2] for p in px)[n]
    return r, g, b


def to_hsv(r, g, b):
    mx, mn = max(r, g, b), min(r, g, b)
    d = mx - mn
    if d == 0:
        hh = 0.0
    elif mx == r:
        hh = (60 * ((g - b) / d)) % 360
    elif mx == g:
        hh = 60 * ((b - r) / d) + 120
    else:
        hh = 60 * ((r - g) / d) + 240
    s = 0.0 if mx == 0 else d / mx
    return round(hh, 1), round(s * 100, 1), round(mx / 255 * 100, 1)


def sample(serial, x, y, cw, ch):
    w, h, buf = screencap_raw(serial)
    px = crop(w, h, buf, x, y, cw, ch)
    med = median_color(px)
    if med is None:
        return None
    r, g, b = med
    hh, ss, vv = to_hsv(r, g, b)
    return {
        "hex": "#%02X%02X%02X" % (r, g, b),
        "rgb": [r, g, b],
        "hsv": [hh, ss, vv],
        "samples": len(px),
        "screen": [w, h],
    }


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--rect", help="x,y,w,h（设备像素）")
    ap.add_argument("--pixel", help="x,y 单像素")
    ap.add_argument("--watch", type=float, default=0)
    ap.add_argument("--json", action="store_true")
    ap.add_argument("--serial")
    a = ap.parse_args()

    if a.rect:
        x, y, cw, ch = [int(v) for v in a.rect.split(",")]
    elif a.pixel:
        x, y = [int(v) for v in a.pixel.split(",")]
        cw = ch = 1
    else:
        ap.error("需要 --rect 或 --pixel")

    if a.watch <= 0:
        r = sample(a.serial, x, y, cw, ch)
        print(json.dumps(r, ensure_ascii=False) if a.json
              else "%s  rgb%s  HSV %s  n=%d" % (r["hex"], tuple(r["rgb"]), tuple(r["hsv"]), r["samples"]))
        return

    try:
        while True:
            r = sample(a.serial, x, y, cw, ch)
            if a.json:
                print(json.dumps(r, ensure_ascii=False), flush=True)
            else:
                sys.stdout.write("\r%s  rgb%-16s HSV %-22s n=%d   " %
                                 (r["hex"], str(tuple(r["rgb"])), str(tuple(r["hsv"])), r["samples"]))
                sys.stdout.flush()
            time.sleep(a.watch)
    except KeyboardInterrupt:
        print()


if __name__ == "__main__":
    main()
