// hsj_color_probe.js —— 画世界Pro (net.huanci.hsjpro v3.4.6) 颜色字段探测器
//
// 依据：HuashijieLibre 补丁集（GPL-3.0）里已经确认的类和字段定位方式。
//   类名未混淆，方法名部分混淆（如 PaintActivity.initView 是真名，
//   ChooseBrushFragment.OoooOO0 是混淆名）。PaintActivity 里的 PaintView 字段
//   名字也是混淆的，但类型是 net.huanci.paintlib.views.PaintView，
//   所以按"字段类型"找，不按名字找 —— 这正是补丁作者用的办法。
//
// 用法：
//   frida -U -f net.huanci.hsjpro -l hsj_color_probe.js --no-pause
//   然后在画布里点开调色盘、拖一下色相/明度，回控制台看输出。
//
// 输出三块：
//   1) 目标类的字段表（名字/类型），用来找那个装颜色的 int 或 PAINT_PARAMS
//   2) 活着的 HSVSeekbarView 实例（色相/饱和度/明度三根条）的字段快照
//   3) PaintView 上所有 (I)V / (III)V / (FFFF)V 方法的调用流水 —— setColor 必然在这类签名里

'use strict';

var PKG = 'net.huanci.hsjpro';
var CLS_ACT = 'net.huanci.hsjpro.activities.PaintActivity';
var CLS_PV = 'net.huanci.paintlib.views.PaintView';
var CLS_HSV = 'net.huanci.hsjpro.paint.views.HSVSeekbarView';
var CLS_LEFT = 'net.huanci.hsjpro.paint.views.PaintLeftSettingView';
var CLS_PARAMS = 'net.huanci.paintlib.views.PAINT_PARAMS';
var CLS_BRUSH = 'net.huanci.paintlib.model.BrushModel$Brush';

var paintView = null;
var logColors = false;

function fieldsOf(clsName) {
    var out = [];
    try {
        var c = Java.use(clsName).class;
        while (c !== null) {
            var fs = c.getDeclaredFields();
            for (var i = 0; i < fs.length; i++) {
                var f = fs[i];
                out.push(c.getSimpleName() + '.' + f.getName() + ' : ' + f.getType().getName());
            }
            c = c.getSuperclass();
        }
    } catch (e) {
        out.push('(无法解析 ' + clsName + ': ' + e + ')');
    }
    return out;
}

function dumpFieldTables() {
    [CLS_ACT, CLS_PV, CLS_PARAMS, CLS_HSV, CLS_LEFT, CLS_BRUSH].forEach(function (n) {
        console.log('\n=== ' + n + ' ===');
        fieldsOf(n).forEach(function (s) { console.log('  ' + s); });
    });
}

function findPaintView() {
    if (paintView) return paintView;
    var act = null;
    Java.choose(CLS_ACT, {
        onMatch: function (a) { if (act === null) act = a; },
        onComplete: function () {}
    });
    if (!act) { console.log('[!] 没有活着的 PaintActivity，先打开一张画'); return null; }
    var c = act.getClass();
    while (c !== null && paintView === null) {
        var fs = c.getDeclaredFields();
        for (var i = 0; i < fs.length; i++) {
            if (fs[i].getType().getName() === CLS_PV) {
                fs[i].setAccessible(true);
                paintView = fs[i].get(act);
                console.log('[+] PaintView 字段 = ' + fs[i].getName() + ' (' + c.getSimpleName() + ')');
                break;
            }
        }
        c = c.getSuperclass();
    }
    if (!paintView) console.log('[!] PaintActivity 里没找到 PaintView 类型字段');
    return paintView;
}

function snapshotObject(obj, label) {
    if (!obj) return;
    console.log('\n--- ' + label + ' ---');
    var c = obj.getClass();
    var depth = 0;
    while (c !== null && depth < 3) {
        var fs = c.getDeclaredFields();
        for (var i = 0; i < fs.length; i++) {
            var f = fs[i];
            var t = f.getType().getName();
            if (t !== 'int' && t !== 'float' && t !== 'java.lang.String' &&
                t !== 'boolean' && t !== 'long') continue;
            try {
                f.setAccessible(true);
                var v = f.get(obj);
                if (t === 'int' && v !== null) {
                    var n = v & 0xffffffff;
                    var hex = ('0000000' + n.toString(16)).slice(-8).toUpperCase();
                    console.log('  ' + f.getName() + ' = ' + v + '  #' + hex);
                } else {
                    console.log('  ' + f.getName() + ' = ' + v);
                }
            } catch (e) { /* 静态字段或不可读，跳过 */ }
        }
        c = c.getSuperclass();
        depth++;
    }
}

function snapAll() {
    var pv = findPaintView();
    if (pv) snapshotObject(pv, 'PaintView');

    var n = 0;
    Java.choose(CLS_HSV, {
        onMatch: function (v) {
            if (n < 6) snapshotObject(v, 'HSVSeekbarView #' + n);
            n++;
        },
        onComplete: function () { console.log('\n[HSV] 实例数 = ' + n + '（正常应为 3：H/S/V）'); }
    });
}

// 颜色 setter 一定落在 (I)V / (III)V / (IIII)V / (FFFF)V 这类签名里
function hookSetters() {
    var pv = findPaintView();
    if (!pv) return;
    var want = ['(I)V', '(II)V', '(III)V', '(IIII)V', '(FFFF)V', '(FFF)V'];
    var c = pv.getClass();
    var hooked = 0;
    while (c !== null) {
        var ms = c.getDeclaredMethods();
        for (var i = 0; i < ms.length; i++) {
            var m = ms[i];
            var sig = '(' + m.getParameterTypes().map(function (t) { return t.getName(); })
                .join(',').replace(/int/g, 'I').replace(/float/g, 'F') + ')V';
            if (want.indexOf(sig) < 0) continue;
            try {
                var overload = Java.use(c.getName())[m.getName()].overload.apply(
                    Java.use(c.getName())[m.getName()],
                    m.getParameterTypes().map(function (t) {
                        return t.getName() === 'int' ? 'int' : (t.getName() === 'float' ? 'float' : 'java.lang.Object');
                    }));
                (function (name, sig2) {
                    overload.implementation = function () {
                        if (logColors) {
                            console.log('[call] ' + name + sig2 + ' ' +
                                Array.prototype.slice.call(arguments).join(','));
                        }
                        return overload.apply(this, arguments);
                    };
                })(m.getName(), sig);
                hooked++;
            } catch (e) { /* 同名多签名冲突，跳过 */ }
        }
        c = c.getSuperclass();
    }
    console.log('[+] 挂了 ' + hooked + ' 个疑似 setter');
}

rpc.exports = {
    tables: function () { dumpFieldTables(); return true; },
    snap: function () { snapAll(); return true; },
    trace: function (on) { logColors = !!on; return logColors; },
    pv: function () { return findPaintView() !== null; }
};

Java.perform(function () {
    var app = Java.use('android.app.ActivityThread').currentApplication().getPackageName().value;
    console.log('[pkg] ' + app);
    if (app !== PKG) { console.log('[!] 不是画世界Pro，退出'); return; }
    dumpFieldTables();
    setTimeout(function () { snapAll(); hookSetters(); }, 800);
});
