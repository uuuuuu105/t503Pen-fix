package com.penfix;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

/** 开机后恢复：投射自动下发 + keyboardfix 常驻。 */
public class BootReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(final Context ctx, Intent intent) {
        String a = intent == null ? null : intent.getAction();
        if (!Intent.ACTION_BOOT_COMPLETED.equals(a)
                && !"android.intent.action.QUICKBOOT_POWERON".equals(a)) {
            return;
        }
        final PendingResult pr = goAsync();
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    if (AreaConfig.isEnabled(ctx) && AreaConfig.isAuto(ctx)) {
                        AreaConfig.applyIfSameDevice(ctx);
                    }
                } catch (Throwable ignored) {
                }
                try {
                    if (KbConfig.wantRun(ctx)) {
                        Intent s = new Intent(ctx, KbService.class);
                        s.setAction(KbService.ACTION_START);
                        if (Build.VERSION.SDK_INT >= 26) {
                            ctx.startForegroundService(s);
                        } else {
                            ctx.startService(s);
                        }
                    }
                } catch (Throwable ignored) {
                }
                pr.finish();
            }
        }).start();
    }
}
