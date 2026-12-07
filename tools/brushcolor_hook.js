// brushcolor_hook.js —— 定位"当前画笔颜色"的探针，不是成品同步器。
//
// 用法：
//   frida -U -f <包名> -l brushcolor_hook.js --no-pause
//   frida -U -n <进程名> -l brushcolor_hook.js            // 已开着的 App
//
// 它做三件事：
//   1) 列出所有 native 模块，用来判断引擎（Qt/Krita、Unity、Flutter、Xamarin…）
//   2) Java 层：hook Paint.setColor / setARGB / Color.rgb / argb，带调用栈去重
//   3) Native 层：在 libkrita*/libQt* 里搜 *ForegroundColor* 符号并挂上，
//      把 KoColor 指针前 48 字节按 float4 / u8x4 两种解读都打出来
//
// 读到的值要"人肉判一次"：谁在用户点色板时被调用、谁的值和屏幕上的色块一致，
// 那个才是要长期 hook 的点。

'use strict';

function hex32(c) {
    return '#' + ('00000000' + (c >>> 0).toString(16)).slice(-8).toUpperCase();
}

// ---------------- 1. 引擎指纹 ----------------
function dumpModules() {
    var list = Process.enumerateModules();
    console.log('[modules] ' + list.length);
    var hints = [];
    list.forEach(function (m) {
        var n = m.name;
        if (/libil2cpp|libunity/i.test(n)) hints.push('Unity? -> ' + n);
        if (/libflutter/i.test(n)) hints.push('Flutter? -> ' + n);
        if (/libmonosgen|libmonodroid/i.test(n)) hints.push('Xamarin? -> ' + n);
        if (/libkrita|libkis|libQt[56]Core/i.test(n)) hints.push('Qt/Krita? -> ' + n);
        if (/libhermes|libreactnative/i.test(n)) hints.push('RN? -> ' + n);
    });
    hints.forEach(function (h) { console.log('[engine] ' + h); });
    console.log('[modules] ' + list.map(function (m) { return m.name; }).join(' '));
}

// ---------------- 2. Java 层 ----------------
var seen = {};          // key -> {count, stack, color}
var javaReady = false;

function noteColor(tag, color, thin) {
    var key = tag + '|' + (color >>> 0);
    var e = seen[key];
    if (!e) {
        e = seen[key] = { count: 0, stack: '', color: color >>> 0, tag: tag };
    }
    e.count++;
    // 只给前几次抓栈，避免每帧都构造 Throwable 把 App 拖卡
    if (!e.stack && e.count <= 3 && thin) {
        try {
            var Th = Java.use('java.lang.Throwable');
            var st = Th.$new().getStackTrace();
            var out = [];
            for (var i = 0; i < st.length && out.length < 7; i++) {
                var s = st[i].toString();
                if (s.indexOf('com.android.internal') >= 0) continue;
                out.push(s);
            }
            e.stack = out.join('\n    ');
        } catch (err) {
            e.stack = '(stack failed: ' + err + ')';
        }
    }
}

function hookJava() {
    if (!Java.available) {
        console.log('[java] not available');
        return;
    }
    Java.perform(function () {
        javaReady = true;

        var Paint = Java.use('android.graphics.Paint');

        var setColor = Paint.setColor.overload('int');
        setColor.implementation = function (c) {
            noteColor('Paint.setColor', c, true);
            return this.setColor(c);
        };

        var setARGB = Paint.setARGB.overload('int', 'int', 'int', 'int');
        setARGB.implementation = function (a, r, g, b) {
            noteColor('Paint.setARGB', ((a & 0xff) << 24) | ((r & 0xff) << 16) | ((g & 0xff) << 8) | (b & 0xff), true);
            return this.setARGB(a, r, g, b);
        };

        try {
            var Color = Java.use('android.graphics.Color');
            ['rgb', 'argb'].forEach(function (name) {
                var o = Color[name].overload.apply(Color[name],
                    name === 'rgb' ? ['int', 'int', 'int'] : ['int', 'int', 'int', 'int']);
                o.implementation = function () {
                    var n = arguments.length;
                    // 这里只记调用，不重复计算颜色；rgb() 的返回值由 setColor 侧回收
                    noteColor('Color.' + name + '/' + n, 0, false);
                    return o.apply(this, arguments);
                };
            });
        } catch (e) {
            console.log('[java] Color hook skipped: ' + e);
        }

        console.log('[java] hooks installed: Paint.setColor / setARGB / Color.rgb / argb');
    });
}

// ---------------- 3. Native 层（Qt/Krita） ----------------
function looksLikePtr(p) {
    try {
        if (p.isNull()) return false;
        var r = Process.findRangeByAddress(p);
        return !!r;
    } catch (e) {
        return false;
    }
}

function decodeKoColor(p) {
    // KoColor 常见布局：[0..7] KoColorSpace*  [8..] 像素缓冲（RGBA float32 或 u8x4）
    var cs = p.readPointer();
    var f = [];
    var u = [];
    for (var i = 0; i < 4; i++) {
        f.push(p.add(8 + i * 4).readFloat());
        u.push(p.add(8 + i).readU8());
    }
    var asFloat = f.map(function (v) { return Math.max(0, Math.min(255, Math.round(v * 255))); });
    var asByte = u.slice(0, 4);
    return {
        cs: cs,
        csValid: looksLikePtr(cs),
        floatRGBA: asFloat,
        floatHex: '#' + asFloat.slice(0, 3).map(function (v) {
            return ('0' + v.toString(16)).slice(-2).toUpperCase();
        }).join(''),
        byteRGBA: asByte,
        byteHex: '#' + asByte.slice(0, 3).map(function (v) {
            return ('0' + v.toString(16)).slice(-2).toUpperCase();
        }).join('')
    };
}

function hookKrita() {
    var mods = Process.enumerateModules().filter(function (m) {
        return /libkrita|libkis|libQt[56]Core/i.test(m.name);
    });
    if (!mods.length) {
        console.log('[native] 没有 Krita/Qt 模块，跳过');
        return;
    }
    var hung = 0;
    mods.forEach(function (m) {
        var syms;
        try {
            syms = m.enumerateSymbols();
        } catch (e) {
            return;
        }
        syms.forEach(function (s) {
            if (!/ForegroundColor|foregroundColor/.test(s.name)) return;
            try {
                Interceptor.attach(s.address, {
                    onEnter: function (args) {
                        // C++ 成员函数：args[0]=this，args[1]=&KoColor（若为 setter）
                        var cand = args[1];
                        if (!looksLikePtr(cand)) return;
                        var d = decodeKoColor(cand);
                        console.log('[krita] ' + s.name +
                            ' float=' + d.floatHex + ' ' + JSON.stringify(d.floatRGBA) +
                            ' byte=' + d.byteHex + ' ' + JSON.stringify(d.byteRGBA) +
                            ' cs=' + d.cs + (d.csValid ? ' (valid)' : ' (?)'));
                    }
                });
                hung++;
                console.log('[native] hooked ' + m.name + '!' + s.name);
            } catch (e) {
                console.log('[native] attach failed ' + s.name + ': ' + e);
            }
        });
    });
    if (!hung) {
        console.log('[native] 模块在但没找到 ForegroundColor 符号（符号被 strip）。' +
            '退回 Frida stalker 或直接走像素采样。');
    }
}

// ---------------- 周期汇总 ----------------
function report() {
    var rows = Object.keys(seen).map(function (k) { return seen[k]; });
    rows.sort(function (a, b) { return b.count - a.count; });
    if (!rows.length) return;
    console.log('\n===== top colors (count / tag / value) =====');
    rows.slice(0, 12).forEach(function (r) {
        console.log(r.count + '\t' + r.tag + '\t' + hex32(r.color) +
            (r.stack ? '\n    ' + r.stack : ''));
    });
    console.log('===========================================\n');
}

rpc.exports = {
    dump: function () {
        return Object.keys(seen).map(function (k) {
            return { count: seen[k].count, tag: seen[k].tag, color: hex32(seen[k].color), stack: seen[k].stack };
        }).sort(function (a, b) { return b.count - a.count; });
    },
    reset: function () { seen = {}; return true; }
};

setImmediate(function () {
    dumpModules();
    hookJava();
    hookKrita();
    setInterval(report, 4000);
});
