// brushcolor_bridge.js —— ReveriePaint / ProCraft 画笔颜色 读+写
//
// 依据（直接来自两个开源仓库，非猜）：
//   ReveriePaint  com.reverie.paint.core.PaintViewModel.brushColor  String  #RRGGBB
//                 写：PaintViewModelBrushKt.updateBrushColor(vm, hex, commitBaseline)
//                     → 改 Compose 状态 + ReverieCoreBridge.setBrushColor + 落 prefs
//                 JNI：ReverieCoreBridge.setBrushColor(String)
//   ProCraft      io.github.artcraftandroid.procraft.core.CanvasSession
//                 读：color() -> List<Float> [r,g,b] 0..1
//                 写：setColor(float r, float g, float b)
//                 引擎：crates/core/src/lib.rs impl CanvasSession
//   混淆：ReveriePaint 关；ProCraft 开，但 proguard 保了 core.** → CanvasSession 名不会变，
//         CanvasViewModel 可能被改名，所以优先走 CanvasSession。
//
// 用法：
//   frida -U -f com.reverie.paint -l brushcolor_bridge.js --no-pause
//   frida -U -f io.github.artcraftandroid.procraft -l brushcolor_bridge.js --no-pause
//
// RPC（给 PenFix 侧 python 调）：
//   script.exports_sync.get()        -> "#RRGGBB" | null
//   script.exports_sync.set("#RRGGBB") -> true/false
//   script.exports_sync.watch(300)   -> 开始轮询，变化时 console.log('[color] ...')

'use strict';

var APP = null;          // 'reverie' | 'procraft'
var cachedVm = null;     // Reverie PaintViewModel
var cachedSession = null;// ProCraft CanvasSession
var lastHex = null;
var watchTimer = null;

function pkgName() {
    try {
        return Java.use('android.app.ActivityThread').currentApplication()
            .getPackageName().value;
    } catch (e) {
        return null;
    }
}

function hex2rgb(hex) {
    var s = String(hex).replace('#', '').trim();
    if (s.length === 8) s = s.substring(2);          // 丢掉 AA
    if (s.length !== 6) throw new Error('bad hex: ' + hex);
    return [parseInt(s.substr(0, 2), 16),
            parseInt(s.substr(2, 2), 16),
            parseInt(s.substr(4, 2), 16)];
}

function rgb2hex(r, g, b) {
    function p(v) { var n = Math.max(0, Math.min(255, Math.round(v))).toString(16); return n.length < 2 ? '0' + n : n; }
    return '#' + p(r) + p(g) + p(b);
}

// ---------------- ReveriePaint ----------------
function findReverieVm() {
    if (cachedVm) return cachedVm;
    var found = null;
    Java.choose('com.reverie.paint.core.PaintViewModel', {
        onMatch: function (inst) { if (found === null) found = inst; },
        onComplete: function () {}
    });
    cachedVm = found;
    return found;
}

function reverieGet() {
    var vm = findReverieVm();
    if (!vm) return null;
    return String(vm.getBrushColor());
}

function reverieSet(hex) {
    var vm = findReverieVm();
    if (!vm) { console.log('[reverie] PaintViewModel 还没建出来'); return false; }
    var done = false;
    Java.scheduleOnMainThread(function () {
        try {
            // internal 顶层扩展函数：可能带 $module 后缀，按前缀找，不写死
            var K = Java.use('com.reverie.paint.core.PaintViewModelBrushKt');
            var target = null;
            var ms = K.class.getDeclaredMethods();
            for (var i = 0; i < ms.length; i++) {
                var m = ms[i];
                if (m.getName().indexOf('updateBrushColor') !== 0) continue;
                var t = m.getParameterTypes();
                if (t.length === 3 && t[1].getName() === 'java.lang.String') { target = m; break; }
            }
            if (target) {
                target.invoke(null, [vm, hex, true]);
                done = true;
                return;
            }
            // 兜底：直接写 Compose 状态 + 推引擎（prefs/baseline 不会同步）
            var f = vm.getClass().getDeclaredField('brushColor$delegate');
            f.setAccessible(true);
            var st = f.get(vm);
            st.setValue(hex);
            Java.use('com.reverie.paint.core.ReverieCoreBridge').INSTANCE.setBrushColor(hex);
            done = true;
        } catch (e) {
            console.log('[reverie] set failed: ' + e);
        }
    });
    return done;
}

// ---------------- ProCraft ----------------
function findSession() {
    if (cachedSession) return cachedSession;
    var found = null;
    try {
        Java.choose('io.github.artcraftandroid.procraft.core.CanvasSession', {
            onMatch: function (inst) { if (found === null) found = inst; },
            onComplete: function () {}
        });
    } catch (e) {
        console.log('[procraft] CanvasSession 不可枚举: ' + e);
    }
    cachedSession = found;
    return found;
}

function procraftGet() {
    var s = findSession();
    if (!s) return null;
    try {
        var c = s.color();                 // List<Float> 0..1
        if (!c || c.size() < 3) return null;
        return rgb2hex(c.get(0) * 255, c.get(1) * 255, c.get(2) * 255);
    } catch (e) {
        console.log('[procraft] color() failed: ' + e);
        cachedSession = null;
        return null;
    }
}

function procraftSet(hex) {
    var s = findSession();
    if (!s) { console.log('[procraft] 没有打开的 CanvasSession（先开一张画）'); return false; }
    var rgb = hex2rgb(hex);
    var ok = false;
    Java.scheduleOnMainThread(function () {
        try {
            s.setColor(rgb[0] / 255, rgb[1] / 255, rgb[2] / 255);
            ok = true;
        } catch (e) {
            console.log('[procraft] setColor failed: ' + e);
            return;
        }
        // 未混淆的包（debug/自编译）再顺手同步 UI 的 HSV 与历史，避免色板显示落后
        try {
            var VM = Java.use('io.github.artcraftandroid.procraft.canvas.CanvasViewModel');
            var vm = null;
            Java.choose('io.github.artcraftandroid.procraft.canvas.CanvasViewModel', {
                onMatch: function (i) { if (vm === null) vm = i; },
                onComplete: function () {}
            });
            if (vm) vm.setRgb((rgb[0] << 16) | (rgb[1] << 8) | rgb[2]);
        } catch (e) {
            // 正式包被 R8 改名，走不到这里；引擎色已生效，色板要等下次读色才追平
        }
    });
    return ok;
}

// ---------------- 变化监听 ----------------
function emit(hex) {
    if (hex === lastHex) return;
    lastHex = hex;
    send({ type: 'color', hex: hex });
    console.log('[color] ' + hex);
}

function installHooks() {
    if (APP === 'reverie') {
        try {
            var B = Java.use('com.reverie.paint.core.ReverieCoreBridge');
            B.setBrushColor.implementation = function (c) {
                var r = this.setBrushColor(c);
                emit(String(c));
                return r;
            };
            console.log('[reverie] hook ReverieCoreBridge.setBrushColor');
        } catch (e) {
            console.log('[reverie] hook failed: ' + e);
        }
    } else if (APP === 'procraft') {
        try {
            var S = Java.use('io.github.artcraftandroid.procraft.core.CanvasSession');
            S.setColor.implementation = function (r, g, b) {
                var out = this.setColor(r, g, b);
                emit(rgb2hex(r * 255, g * 255, b * 255));
                return out;
            };
            console.log('[procraft] hook CanvasSession.setColor');
        } catch (e) {
            console.log('[procraft] hook failed: ' + e);
        }
    }
}

function identify() {
    var p = pkgName();
    if (p === 'com.reverie.paint') return 'reverie';
    if (p && p.indexOf('io.github.artcraftandroid.procraft') === 0) return 'procraft';
    return null;
}

rpc.exports = {
    get: function () {
        if (APP === 'reverie') return reverieGet();
        if (APP === 'procraft') return procraftGet();
        return null;
    },
    set: function (hex) {
        if (APP === 'reverie') return reverieSet(hex);
        if (APP === 'procraft') return procraftSet(hex);
        return false;
    },
    watch: function (ms) {
        if (watchTimer) { clearInterval(watchTimer); watchTimer = null; }
        watchTimer = setInterval(function () {
            var h = rpc.exports.get();
            if (h) emit(h);
        }, ms || 300);
        return true;
    },
    whoami: function () { return APP; }
};

Java.perform(function () {
    APP = identify();
    console.log('[app] ' + APP + ' (' + pkgName() + ')');
    if (!APP) {
        console.log('[!] 既不是 com.reverie.paint 也不是 procraft，脚本不做任何事');
        return;
    }
    installHooks();
    var h = rpc.exports.get();
    console.log('[init] 当前颜色 = ' + h);
});
