// hsj_color_rw.js —— 画世界Pro (net.huanci.hsjpro) 画笔颜色 读 / 写
// 不需要 Xposed / LSPosed / Zygisk，只要 root + frida-server。
//
// 起：
//   frida -U -f net.huanci.hsjpro -l hsj_color_rw.js --no-pause
//   起来后在 App 里进一张画布，控制台会自己出候选表。
//
// 控制台命令（也可以由脚本调 rpc）：
//   r.get()              读：候选列表
//   r.dump()             全量
//   r.set('#FF3366')     写字段（真状态，UI 跟着变）
//   r.paint('#FF3366')   Canvas 层覆盖（像素级，只影响落笔）
//   r.off()              关覆盖
//
// 原理两条：
//   A 绘制层  PaintView.onDraw 期间抓 Canvas.drawPath 的 Paint —— 那就是正在落笔的画笔
//   B 状态层  从 Activity / PaintView / Brush 反射走 3 层对象图，捞"像颜色"的字段

'use strict';

var PKG       = 'net.huanci.hsjpro';
var CLS_ACT   = 'net.huanci.hsjpro.activities.PaintActivity';
var CLS_PV    = 'net.huanci.paintlib.views.PaintView';
var CLS_HSV   = 'net.huanci.hsjpro.paint.views.HSVSeekbarView';
var CLS_PARAMS= 'net.huanci.paintlib.views.PAINT_PARAMS';
var CLS_BRUSH = 'net.huanci.paintlib.model.BrushModel$Brush';

var MANAGERS = [
    ['net.huanci.paintlib.manager.o000oOoO', 'ColorSpaceManager'],
    ['net.huanci.paintlib.manager.OooOOOO', 'BrushPkgManager'],
    ['net.huanci.hsjpro.utils.o00OO00O', 'HistoryBrushManager']
];

var activity = null, paintView = null, brush = null;
var hsvList = [];

var overrideColor = 0;
var drawOverride = false;
var traceDraw = true;
var traceSet = true;

var pvDepth = 0;         // 在 PaintView.onDraw 里
var inSelf = false;      // 防止自己的 setColor 触发追踪
var seenDraw = {}, seenSet = {};
var lastDraw = 0, lastSet = 0;
var onDrawHits = 0, drawHits = 0, setColorHits = 0;

function log(s) { console.log('[PF-HSJ] ' + s); }
function hex(v) { v = v >>> 0; var s = v.toString(16).toUpperCase(); while (s.length < 8) s = '0' + s; return '#' + s; }
function hex6(v) { v = v >>> 0; var s = (v & 0xFFFFFF).toString(16).toUpperCase(); while (s.length < 6) s = '0' + s; return '#' + s; }

function clsName(o) {
    try { return o.getClass().getName(); } catch (e) { return ''; }
}

// ---------------------------------------------------------------- 绘制层

function onPaint(paint, via) {
    if (pvDepth <= 0 || paint === null) return;
    drawHits++;
    try {
        if (drawOverride && overrideColor !== 0) {
            inSelf = true;
            paint.setColor(overrideColor);
            inSelf = false;
        }
        if (!traceDraw) return;
        var now = Date.now();
        if (now - lastDraw < 600) return;
        lastDraw = now;
        var c = paint.getColor();
        var key = via + '|' + c;
        if (seenDraw[key]) return;
        seenDraw[key] = 1;
        log('DRAW ' + via + ' color=' + hex(c)
            + ' alpha=' + paint.getAlpha()
            + ' w=' + paint.getStrokeWidth()
            + ' style=' + paint.getStyle()
            + ' shader=' + (paint.getShader() !== null)
            + ' mode=' + paint.getXfermode());
    } catch (e) { }
}

function hookCanvas() {
    var Canvas = Java.use('android.graphics.Canvas');
    try {
        Canvas.drawPath.overload('android.graphics.Path', 'android.graphics.Paint').implementation = function (p, paint) {
            onPaint(paint, 'drawPath');
            return this.drawPath(p, paint);
        };
        log('hook Canvas.drawPath ok');
    } catch (e) { log('drawPath fail: ' + e); }
    try {
        Canvas.drawLines.overload('[F', 'int', 'int', 'android.graphics.Paint').implementation = function (pts, off, cnt, paint) {
            onPaint(paint, 'drawLines');
            return this.drawLines(pts, off, cnt, paint);
        };
    } catch (e) { }
    try {
        Canvas.drawLine.overload('float', 'float', 'float', 'float', 'android.graphics.Paint').implementation = function (a, b, c, d, paint) {
            onPaint(paint, 'drawLine');
            return this.drawLine(a, b, c, d, paint);
        };
    } catch (e) { }
}

function hookPaintView() {
    var PV = Java.use(CLS_PV);
    var ok = false;
    try {
        PV.onDraw.overload('android.graphics.Canvas').implementation = function (c) {
            pvDepth++; onDrawHits++;
            try { return this.onDraw(c); } finally { pvDepth--; }
        };
        ok = true;
        log('hook PaintView.onDraw ok');
    } catch (e) { log('PaintView.onDraw fail: ' + e); }
    return ok;
}

function hookSetColor() {
    try {
        var Paint = Java.use('android.graphics.Paint');
        Paint.setColor.overload('int').implementation = function (c) {
            setColorHits++;
            if (traceSet && !inSelf) {
                var now = Date.now();
                if (now - lastSet >= 250) {
                    lastSet = now;
                    try {
                        var st = Java.use('java.lang.Thread').currentThread().getStackTrace();
                        for (var i = 1; i < st.length && i < 26; i++) {
                            var cn = st[i].getClassName();
                            if (cn.indexOf('net.huanci.') !== 0) continue;
                            var key = cn + '#' + st[i].getMethodName();
                            if (!seenSet[key]) {
                                seenSet[key] = 1;
                                log('SETCOLOR ' + key + ' -> ' + hex(c));
                            }
                            break;
                        }
                    } catch (e) { }
                }
            }
            return this.setColor(c);
        };
        log('hook Paint.setColor ok');
    } catch (e) { log('Paint.setColor fail: ' + e); }
}

// ---------------------------------------------------------------- 状态层

var MAX_DEPTH = 3;

function fieldTypeName(f) {
    try { return f.getType().getName(); } catch (e) { return ''; }
}

function iid(o) {
    try { return Java.use('java.lang.System').identityHashCode(o); } catch (e) { return -1; }
}

function isHexStr(s) {
    if (typeof s !== 'string') return false;
    if (s.length !== 7 && s.length !== 9) return false;
    if (s.charAt(0) !== '#') return false;
    return /^[0-9a-fA-F]+$/.test(s.substring(1));
}

function score(path) {
    var s = 10, p = path.toLowerCase();
    if (p.indexOf('brush') >= 0) s += 30;
    if (p.indexOf('paint') >= 0) s += 12;
    if (p.indexOf('param') >= 0) s += 8;
    var n = p.substring(p.lastIndexOf('.') + 1);
    if (n.indexOf('color') >= 0 || n.indexOf('colour') >= 0) s += 25;
    if (n.indexOf('brush') >= 0) s += 15;
    if (n.indexOf('argb') >= 0 || n.indexOf('rgb') >= 0) s += 20;
    if (n.indexOf('hsv') >= 0) s += 10;
    if (n.indexOf('bg') >= 0 || n.indexOf('background') >= 0) s -= 12;
    return s;
}

function collectRoots() {
    var roots = [];
    if (activity) roots.push({ o: activity, p: 'PaintActivity' });
    if (paintView) roots.push({ o: paintView, p: 'PaintView' });
    if (brush) roots.push({ o: brush, p: 'Brush' });
    for (var i = 0; i < hsvList.length; i++) roots.push({ o: hsvList[i], p: 'HSV' + i });
    try {
        var PP = Java.use(CLS_PARAMS).class;
        var fs = PP.getDeclaredFields();
        for (var k = 0; k < fs.length; k++) {
            try {
                if ((fs[k].getModifiers() & 8) === 0) continue;
                var v = fs[k].get(null);
                if (v !== null && typeof v !== 'number' && typeof v !== 'string' && typeof v !== 'boolean') {
                    roots.push({ o: v, p: 'PAINT_PARAMS.' + fs[k].getName() });
                }
            } catch (e) { }
        }
    } catch (e) { }
    var Modifier = Java.use('java.lang.reflect.Modifier');
    for (var mi = 0; mi < MANAGERS.length; mi++) {
        try {
            var C = Java.use(MANAGERS[mi][0]);
            var ms = C.class.getDeclaredMethods();
            for (var k = 0; k < ms.length; k++) {
                var mm = ms[k];
                if (!Modifier.isStatic(mm.getModifiers())) continue;
                if (mm.getParameterTypes().length !== 0) continue;
                if (!C.class.isAssignableFrom(mm.getReturnType())) continue;
                var inst = mm.invoke(null);
                if (inst !== null) roots.push({ o: inst, p: MANAGERS[mi][1] });
            }
        } catch (e) { }
    }
    return roots;
}

function scan(verbose) {
    var out = [];
    var seen = {};
    var roots = collectRoots();
    if (roots.length === 0) return out;

    var queue = [], head = 0, guard = 0;
    for (var i = 0; i < roots.length; i++) {
        var id = iid(roots[i].o);
        if (seen[id]) continue;
        seen[id] = 1;
        queue.push({ o: roots[i].o, p: roots[i].p, d: 0 });
    }

    while (head < queue.length && guard++ < 6000) {
        var it = queue[head++];
        var o = it.o;
        if (o === null) continue;
        var cls;
        try { cls = o.getClass(); } catch (e) { continue; }
        var lvl = 0;
        while (cls !== null && lvl < 4) {
            var fs;
            try { fs = cls.getDeclaredFields(); } catch (e) { fs = []; }
            for (var j = 0; j < fs.length; j++) {
                var f = fs[j];
                try { if ((f.getModifiers() & 8) !== 0) continue; } catch (e) { continue; }
                var fp = it.p + '.' + f.getName();
                var t = null, tn = '';
                try { t = f.getType(); tn = t.getName(); } catch (e) { continue; }
                var v;
                try { f.setAccessible(true); v = f.get(o); } catch (e) { continue; }
                if (v === null) continue;

                if (tn === 'int') {
                    var iv = v | 0;
                    if ((iv >>> 24) === 0xFF && iv !== -1) {
                        out.push({ obj: o, f: f, path: fp, kind: 0, v: iv, s: score(fp) });
                    }
                    continue;
                }
                if (tn === 'java.lang.String') {
                    if (isHexStr(v)) out.push({ obj: o, f: f, path: fp, kind: 1, v: v, s: score(fp) });
                    continue;
                }
                if (t.isArray && t.isArray()) {
                    if (Array.isArray(v)) {
                        if ((v.length === 3 || v.length === 4) && typeof v[0] === 'number') {
                            var okf = true;
                            for (var q = 0; q < v.length; q++) {
                                if (v[q] < 0 || v[q] > 1) { okf = false; break; }
                            }
                            if (okf) out.push({ obj: o, f: f, path: fp, kind: 2, v: '[' + v.join(', ') + ']', s: score(fp) - 2 });
                        }
                        if (it.d < MAX_DEPTH && v.length <= 48) {
                            for (var q2 = 0; q2 < v.length; q2++) {
                                var e = v[q2];
                                if (e === null || typeof e === 'number' || typeof e === 'string') continue;
                                var cn = clsName(e);
                                if (cn.indexOf('net.huanci.') !== 0) continue;
                                var eid = iid(e);
                                if (seen[eid]) continue;
                                seen[eid] = 1;
                                queue.push({ o: e, p: fp + '[' + q2 + ']', d: it.d + 1 });
                            }
                        }
                    }
                    continue;
                }
                var cn2 = clsName(v);
                if (cn2.indexOf('net.huanci.') !== 0) continue;
                if (verbose) log('  walk ' + fp + ' : ' + cn2);
                if (it.d < MAX_DEPTH) {
                    var vid = iid(v);
                    if (!seen[vid]) {
                        seen[vid] = 1;
                        queue.push({ o: v, p: fp, d: it.d + 1 });
                    }
                }
            }
            try { cls = cls.getSuperclass(); } catch (e) { cls = null; }
            lvl++;
        }
    }
    out.sort(function (a, b) { return b.s - a.s; });
    return out;
}

function fmt(c) {
    if (c.kind === 0) return hex(c.v);
    return String(c.v);
}

// ---------------------------------------------------------------- 快照 / 差分

var baseSnap = null;
var lastDiff = [];
var locked = {};

function repr(tn, v) {
    try {
        if (tn === 'int') return 'i:' + v;
        if (tn === 'float') return 'f:' + v;
        if (tn === 'long') return 'l:' + v;
        if (tn === 'double') return 'd:' + v;
        if (tn === 'boolean') return 'b:' + v;
        if (tn === 'short') return 's:' + v;
        if (tn === 'byte') return 'y:' + v;
        if (tn === 'java.lang.String') return 'S:' + v;
        if (Array.isArray(v)) {
            if (v.length > 64) return null;
            return 'A:' + v.join(',');
        }
    } catch (e) { }
    return null;
}

function walkAll(cb) {
    var roots = collectRoots();
    if (roots.length === 0) return 0;
    var seen = {}, queue = [], head = 0, guard = 0, n = 0;
    for (var i = 0; i < roots.length; i++) {
        var id = iid(roots[i].o);
        if (seen[id]) continue;
        seen[id] = 1;
        queue.push({ o: roots[i].o, p: roots[i].p, h: roots[i].p, d: 0 });
    }
    while (head < queue.length && guard++ < 6000) {
        var it = queue[head++], o = it.o;
        if (o === null) continue;
        var cls;
        try { cls = o.getClass(); } catch (e) { continue; }
        var lvl = 0;
        while (cls !== null && lvl < 4) {
            var fs;
            try { fs = cls.getDeclaredFields(); } catch (e) { fs = []; }
            for (var j = 0; j < fs.length; j++) {
                var f = fs[j];
                try { if ((f.getModifiers() & 8) !== 0) continue; } catch (e) { continue; }
                var fp = it.p + '.' + f.getName(), t, tn;
                try { t = f.getType(); tn = t.getName(); } catch (e) { continue; }
                var v;
                try { f.setAccessible(true); v = f.get(o); } catch (e) { continue; }
                if (v === null) continue;
                cb(o, f, fp, it.h, it.d, v, t, tn);
                n++;
                if (t.isArray && t.isArray()) {
                    if (it.d < MAX_DEPTH && Array.isArray(v) && v.length <= 48) {
                        for (var k = 0; k < v.length; k++) {
                            var e = v[k];
                            if (e === null || typeof e === 'number' || typeof e === 'string') continue;
                            if (clsName(e).indexOf('net.huanci.') !== 0) continue;
                            var eid = iid(e);
                            if (seen[eid]) continue;
                            seen[eid] = 1;
                            queue.push({ o: e, p: fp + '[' + k + ']', h: it.h, d: it.d + 1 });
                        }
                    }
                } else {
                    var cn = clsName(v);
                    if (cn.indexOf('net.huanci.') !== 0) continue;
                    if (it.d < MAX_DEPTH) {
                        var vid = iid(v);
                        if (!seen[vid]) {
                            seen[vid] = 1;
                            queue.push({ o: v, p: fp, h: it.h, d: it.d + 1 });
                        }
                    }
                }
            }
            try { cls = cls.getSuperclass(); } catch (e) { cls = null; }
            lvl++;
        }
    }
    return n;
}

function snapshot() {
    var snap = {};
    walkAll(function (o, f, path, holder, depth, v, t, tn) {
        var s = repr(tn, v);
        if (s !== null) snap[path] = s;
    });
    baseSnap = snap;
    lastDiff = [];
    var keys = Object.keys(snap).length;
    log('SNAP 基线 ' + keys + ' 个字段');
    return keys;
}

function diffOnce() {
    if (!baseSnap) return null;
    var out = [];
    walkAll(function (o, f, path, holder, depth, v, t, tn) {
        var now = repr(tn, v);
        if (now === null) return;
        var old = baseSnap[path];
        if (old === undefined || old === now) return;
        var kind = -1;
        if (tn === 'int' && ((v >>> 24) === 0xFF) && v !== -1) kind = 0;
        else if (tn === 'java.lang.String' && isHexStr(v)) kind = 1;
        else if (Array.isArray(v) && (v.length === 3 || v.length === 4) && typeof v[0] === 'number') {
            var ok = true;
            for (var q = 0; q < v.length; q++) if (v[q] < 0 || v[q] > 1) { ok = false; break; }
            if (ok) kind = 2;
        }
        out.push({
            path: path, holder: holder, cls: clsName(o), fname: f.getName(),
            oldV: old, newV: now, kind: kind,
            s: score(path) + (kind >= 0 ? 25 : 0)
        });
    });
    out.sort(function (a, b) { return b.s - a.s; });
    lastDiff = out;
    return out;
}

function reportDiff() {
    if (!baseSnap) return '先 r.snap() 拍基线';
    var d = diffOnce();
    if (!d || d.length === 0) return '没有字段变化（基线之后改过颜色吗？）';
    var s = '变化 ' + d.length + ' 个：\n';
    var n = Math.min(20, d.length);
    for (var i = 0; i < n; i++) {
        var e = d[i];
        s += '  ' + i + '. ' + e.path + ' : ' + e.oldV + ' -> ' + e.newV
            + (e.kind >= 0 ? '  <-- 像颜色' : '')
            + '  [' + e.cls + '#' + e.fname + ']\n';
    }
    return s;
}

function doLock() {
    var d = lastDiff.length ? lastDiff : diffOnce();
    if (!d) return '先 r.snap()';
    locked = {};
    var n = 0;
    for (var i = 0; i < d.length; i++) {
        if (d[i].kind < 0) continue;
        var key = d[i].cls + '#' + d[i].fname;
        if (!locked[key]) { locked[key] = 1; n++; }
    }
    log('LOCK ' + n + ' 个目标: ' + Object.keys(locked).join(','));
    return Object.keys(locked).join(', ') || '差分里没有像颜色的变化';
}

function report(verbose) {
    var list = scan(verbose);
    if (list.length === 0) return '没有候选（还没进画布？先 r.harvest()）';
    var s = '候选 ' + list.length + ' 个：\n';
    var n = Math.min(12, list.length);
    for (var i = 0; i < n; i++) {
        var c = list[i];
        s += '  ' + (c.s >= 30 ? '* ' : '  ') + c.path + ' = ' + fmt(c)
            + '  [' + c.s + ']\n';
    }
    return s;
}

function applyColor(color) {
    var list = scan(false);
    var hit = 0, tried = 0;
    var useLock = Object.keys(locked).length > 0;
    for (var i = 0; i < list.length && tried < 24; i++) {
        var c = list[i];
        if (useLock) {
            var key = clsName(c.obj) + '#' + c.f.getName();
            if (!locked[key]) continue;
        } else if (c.s < 20) {
            continue;
        }
        tried++;
        try {
            c.f.setAccessible(true);
            if (c.kind === 0) {
                c.f.setInt(c.obj, color | 0);
                var back = c.f.getInt(c.obj);
                hit++;
                log('SET ' + c.path + ' -> ' + hex6(color)
                    + '  回读=' + hex(back) + (back === (color | 0) ? '' : '  !! 不一致'));
            } else if (c.kind === 1) {
                c.f.set(c.obj, Java.use('java.lang.String').$new(hex6(color)));
                hit++;
                log('SET ' + c.path + ' -> ' + hex6(color));
            }
        } catch (e) { log('SET fail ' + c.path + ' : ' + e); }
    }
    return hit;
}

// ---------------------------------------------------------------- 抓现存实例

function harvest() {
    if (activity === null) {
        try {
            Java.choose(CLS_ACT, {
                onMatch: function (a) { if (!activity) { activity = a; log('harvest PaintActivity'); } },
                onComplete: function () { }
            });
        } catch (e) { }
    }
    if (paintView === null && activity !== null) {
        try {
            var cls = activity.getClass();
            var lvl = 0;
            while (cls !== null && lvl < 5 && paintView === null) {
                var fs = cls.getDeclaredFields();
                for (var i = 0; i < fs.length; i++) {
                    if (fieldTypeName(fs[i]) !== CLS_PV) continue;
                    try {
                        fs[i].setAccessible(true);
                        var v = fs[i].get(activity);
                        if (v !== null) { paintView = v; log('harvest PaintView'); break; }
                    } catch (e) { }
                }
                cls = cls.getSuperclass();
                lvl++;
            }
        } catch (e) { }
    }
    try {
        Java.choose(CLS_HSV, {
            onMatch: function (h) {
                if (hsvList.length < 6) hsvList.push(h);
            },
            onComplete: function () { if (hsvList.length) log('harvest HSV x' + hsvList.length); }
        });
    } catch (e) { }
    return (activity ? 'A' : '-') + (paintView ? 'P' : '-') + ' hsv=' + hsvList.length;
}

// ---------------------------------------------------------------- 起

var booted = false;
var tries = 0;
var pvHooked = false;
var initHooked = false;

function hookInitView() {
    var ACT = Java.use(CLS_ACT);
    var ovs = ACT.initView.overloads;
    if (!ovs || ovs.length === 0) throw new Error('no initView');
    for (var i = 0; i < ovs.length; i++) {
        ovs[i].implementation = function () {
            var r = this.initView.apply(this, arguments);
            try {
                activity = this;
                harvest();
                log(report(false));
            } catch (e) { log('post-init: ' + e); }
            return r;
        };
    }
    return ovs.length;
}

function boot() {
    if (!booted) {
        booted = true;
        try { hookCanvas(); } catch (e) { log('canvas: ' + e); }
        try { hookSetColor(); } catch (e) { log('setcolor: ' + e); }
    }
    if (!pvHooked) {
        try { pvHooked = hookPaintView(); } catch (e) { }
    }
    if (!initHooked) {
        try { initHooked = hookInitView() > 0; log('hook PaintActivity.initView ok'); } catch (e) { }
    }
    var done = pvHooked && initHooked;
    if (!done && ++tries < 80) {
        setTimeout(boot, 500);
        if (tries % 6 === 1) harvest();
    } else {
        log('boot 结束 pv=' + pvHooked + ' init=' + initHooked + ' tries=' + tries);
        harvest();
    }
}

Java.perform(function () {
    log('attached pid=' + Process.id + ' frida=' + Frida.version);
    boot();
    setTimeout(function () { log('harvest: ' + harvest()); }, 2000);
});

// ---------------------------------------------------------------- RPC

rpc.exports = {
    status: function () {
        return {
            activity: !!activity,
            paintView: !!paintView,
            hsv: hsvList.length,
            brush: !!brush,
            override: overrideColor ? hex6(overrideColor) : null,
            drawOverride: drawOverride,
            inPaintView: pvDepth,
            onDrawHits: onDrawHits,
            drawHits: drawHits,
            setColorHits: setColorHits
        };
    },
    harvest: function () { return harvest(); },
    get: function () { return report(false); },
    dump: function () { return report(true); },
    scan: function () { return scan(false).length; },
    snap: function () { return '基线 ' + snapshot() + ' 个字段，去 App 里改一次颜色'; },
    diff: function () { return reportDiff(); },
    lock: function () { return doLock(); },
    unlock: function () { locked = {}; return 'unlocked'; },
    set: function (h) {
        var c = parseHex(h);
        if (!c) return 'bad hex';
        var n = applyColor(c);
        return 'wrote ' + n + ' field(s) -> ' + hex6(c)
            + (Object.keys(locked).length ? '  [locked]' : '  [打分猜]');
    },
    setall: function (h) {
        var c = parseHex(h);
        if (!c) return 'bad hex';
        return 'wrote(all) ' + applyColor(c) + ' field(s) -> ' + hex6(c);
    },
    paint: function (h) {
        var c = parseHex(h);
        if (!c) return 'bad hex';
        overrideColor = c;
        drawOverride = true;
        return 'canvas override on -> ' + hex6(c);
    },
    off: function () { drawOverride = false; overrideColor = 0; return 'off'; },
    trace: function (on) { traceDraw = !!on; traceSet = !!on; return 'trace=' + traceDraw; }
};

function parseHex(s) {
    if (!s) return 0;
    s = String(s).replace('#', '').replace(/\s/g, '');
    if (s.length === 6) s = 'FF' + s;
    if (s.length !== 8) return 0;
    var v = parseInt(s, 16);
    return isNaN(v) ? 0 : (v | 0);
}
