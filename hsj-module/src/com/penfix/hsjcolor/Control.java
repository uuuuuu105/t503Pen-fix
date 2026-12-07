package com.penfix.hsjcolor;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;

/**
 * 控制通道：模块 App 发广播 -> guest 进程执行 -> 结果广播回去 + 打日志。
 *
 *   cmd=get      读：活跃根附近的候选
 *   cmd=dump     全量：所有候选 + 字段路径
 *   cmd=set      hex=#RRGGBB  只写活跃画笔（真状态，UI 会变）
 *   cmd=setall   hex=#RRGGBB  写全部高分候选（含列表预览）
 *   cmd=paint    hex=#RRGGBB  Canvas 层覆盖（像素级，不改状态）
 *   cmd=off      关掉一切覆盖
 *   cmd=diag     各层 hook 命中计数 + 根对象 + 字段表
 */
public final class Control extends BroadcastReceiver {

    private static boolean installed = false;

    public static void install(final Context ctx) {
        if (installed || ctx == null) return;
        installed = true;
        try {
            IntentFilter f = new IntentFilter(Ctl.ACTION_CMD);
            f.setPriority(1000);
            try {
                // Android 13+ 必须显式声明导出标志 (RECEIVER_EXPORTED = 2)
                ctx.registerReceiver(new Control(), f, 2);
            } catch (Throwable t) {
                ctx.registerReceiver(new Control(), f);
            }
            Ctl.log("控制通道已就绪: " + Ctl.ACTION_CMD);
        } catch (Throwable t) {
            Ctl.log("控制通道注册失败: " + t);
        }
    }

    @Override
    public void onReceive(Context ctx, Intent it) {
        if (it == null) return;
        String cmd = it.getStringExtra("cmd");
        if (cmd == null) cmd = "get";
        Ctl.log("CMD " + cmd);
        try {
            if ("get".equals(cmd)) {
                reply(ctx, "当前活跃候选：\n" + Probe.report(false, true));
            } else if ("dump".equals(cmd)) {
                reply(ctx, Probe.report(true, false));
            } else if ("snap".equals(cmd)) {
                reply(ctx, "已拍快照，记录 " + Probe.snapshot() + " 个字段。\n"
                        + "现在去画世界Pro 里改一次画笔颜色，回来点「对比」。");
            } else if ("diff".equals(cmd)) {
                reply(ctx, Probe.reportDiff());
            } else if ("lock".equals(cmd)) {
                int n = Probe.lock();
                reply(ctx, "锁定 " + n + " 个目标：" + Probe.lockInfo()
                        + (n == 0 ? "（差分里没有像颜色的变化）" : "\n之后 set 只写这几个"));
            } else if ("unlock".equals(cmd)) {
                Probe.unlock();
                reply(ctx, "已解锁，set 回到打分猜");
            } else if ("set".equals(cmd)) {
                int c = parse(it.getStringExtra("hex"));
                if (c == 0) { reply(ctx, "颜色解析失败"); return; }
                int n = Probe.applyColor(c, true);
                reply(ctx, "写入 " + n + " 个字段 -> " + Ctl.hex6(c) + "\n目标："
                        + Probe.lockInfo()
                        + (n == 0 ? "（没命中：先 snap → 改色 → diff → lock，再 set）" : ""));
            } else if ("setall".equals(cmd)) {
                int c = parse(it.getStringExtra("hex"));
                if (c == 0) { reply(ctx, "颜色解析失败"); return; }
                int n = Probe.applyColor(c, false);
                reply(ctx, "写入全部 " + n + " 个字段 -> " + Ctl.hex6(c));
            } else if ("paint".equals(cmd)) {
                int c = parse(it.getStringExtra("hex"));
                if (c == 0) { reply(ctx, "颜色解析失败"); return; }
                Ctl.overrideColor = c;
                Ctl.drawOverride = true;
                reply(ctx, "Canvas 覆盖开启 -> " + Ctl.hex6(c) + "（只影响落笔，不改状态）");
            } else if ("off".equals(cmd)) {
                Ctl.drawOverride = false;
                Ctl.overrideColor = 0;
                reply(ctx, "覆盖已关闭");
            } else if ("diag".equals(cmd)) {
                reply(ctx, Hook.diagnose());
            } else if ("trace".equals(cmd)) {
                Ctl.tracePaint = it.getBooleanExtra("on", !Ctl.tracePaint);
                Ctl.traceDraw = Ctl.tracePaint;
                reply(ctx, "追踪=" + Ctl.tracePaint);
            } else {
                reply(ctx, "未知命令 " + cmd);
            }
        } catch (Throwable t) {
            reply(ctx, "err: " + t);
        }
    }

    private void reply(Context ctx, String text) {
        Ctl.log(text);
        try {
            Intent r = new Intent(Ctl.ACTION_RESULT);
            r.setPackage("com.penfix.hsjcolor");
            r.putExtra("text", text);
            ctx.sendBroadcast(r);
        } catch (Throwable ignored) {
        }
    }

    public static int parse(String s) {
        if (s == null) return 0;
        s = s.trim();
        if (s.startsWith("#")) s = s.substring(1);
        s = s.replaceAll("\\s", "");
        if (s.length() == 6) s = "FF" + s;
        if (s.length() != 8) return 0;
        try {
            long v = Long.parseLong(s, 16);
            return (int) v;
        } catch (Throwable t) {
            return 0;
        }
    }
}
