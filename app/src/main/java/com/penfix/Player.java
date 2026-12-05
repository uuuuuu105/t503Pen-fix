package com.penfix;

import android.content.Context;
import android.graphics.Bitmap;
import android.content.Intent;
import android.os.Build;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

/**
 * 播放器的进程内状态 + 控制入口。
 *
 * 歌单直接放静态队列里（宿主和模块同一个进程），service 只负责真正解码播放；
 * UI 拿 {@link #ACTION_STATE} 广播来刷新。
 */
public final class Player {

    public static final String ACTION_STATE = "com.penfix.action.PLAYER";
    public static final String A_PLAY = "com.penfix.player.PLAY";
    public static final String A_TOGGLE = "com.penfix.player.TOGGLE";
    public static final String A_NEXT = "com.penfix.player.NEXT";
    public static final String A_PREV = "com.penfix.player.PREV";
    public static final String A_STOP = "com.penfix.player.STOP";
    public static final String A_VOLUME = "com.penfix.player.VOLUME";
    public static final String P_VOL = "player_vol";
    public static final String P_ORDER = "player_order";
    public static final int ORDER_SHUFFLE = 0;
    public static final int ORDER_SEQUENTIAL = 1;
    public static final int ORDER_REPEAT = 2;
    public static final String[] ORDER_NAME = {"乱序", "顺序", "循环"};

    public static final List<NetEase.Song> queue = new ArrayList<NetEase.Song>();
    public static volatile int index = -1;
    public static volatile boolean playing;
    public static volatile boolean preparing;
    public static volatile String title = "";
    public static volatile String artist = "";
    public static volatile String error = "";
    /** 当前曲目的 LRC；由 PlayerService 后台取，宿主灵动岛和模块页只读。 */
    public static volatile NetEase.Lyric lyric;
    /** 当前曲目的封面；模块页与悬浮窗都读它，取流线程里补。 */
    public static volatile Bitmap art;
    /** 模块自己的音量（0–1），只作用在 Player 的 MediaPlayer 上，不碰系统媒体音量。 */
    public static volatile float volume = -1f;
    /** 乱序模式下的已播索引，上一首按原路退回，避免随机到刚听过的那首。 */
    public static final java.util.List<Integer> shuffleHistory =
            new java.util.ArrayList<Integer>();

    /** 封面小缓存：来回切上一首/下一首不至于每次都重新下。 */
    static final HashMap<Long, Bitmap> artCache = new HashMap<Long, Bitmap>();

    private Player() {
    }

    public static float volume(Context c) {
        if (volume < 0) {
            try {
                volume = c.getSharedPreferences(FloatingService.PREFS, Context.MODE_PRIVATE)
                        .getFloat(P_VOL, 1f);
            } catch (Throwable t) {
                volume = 1f;
            }
        }
        return volume;
    }

    public static void setVolume(Context c, float v) {
        volume = Math.max(0f, Math.min(1f, v));
        try {
            c.getSharedPreferences(FloatingService.PREFS, Context.MODE_PRIVATE)
                    .edit().putFloat(P_VOL, volume).apply();
        } catch (Throwable ignored) {
        }
        if (active()) send(c, A_VOLUME);
    }

    public static boolean active() {
        return index >= 0 && index < queue.size();
    }

    public static void play(Context c, List<NetEase.Song> q, int i) {
        if (q == null || q.isEmpty()) return;
        queue.clear();
        queue.addAll(q);
        index = Math.max(0, Math.min(i, queue.size() - 1));
        shuffleHistory.clear();
        shuffleHistory.add(index);
        error = "";
        send(c, A_PLAY);
    }

    /** 0=乱序，1=顺序，2=循环；默认保持旧版的列表循环。 */
    public static int order(Context c) {
        try {
            int v = c.getSharedPreferences(FloatingService.PREFS, Context.MODE_PRIVATE)
                    .getInt(P_ORDER, ORDER_REPEAT);
            return v < 0 || v > 2 ? ORDER_REPEAT : v;
        } catch (Throwable t) {
            return ORDER_REPEAT;
        }
    }

    public static String orderLabel(Context c) {
        return ORDER_NAME[order(c)];
    }

    public static void setOrder(Context c, int o) {
        if (o < 0 || o > 2) o = ORDER_REPEAT;
        try {
            c.getSharedPreferences(FloatingService.PREFS, Context.MODE_PRIVATE)
                    .edit().putInt(P_ORDER, o).apply();
        } catch (Throwable ignored) {
        }
        if (o == ORDER_SHUFFLE) {
            shuffleHistory.clear();
            if (active()) shuffleHistory.add(index);
        }
    }

    /** 顺序点一下：乱序 → 顺序 → 循环 → 乱序。 */
    public static int cycleOrder(Context c) {
        int o = (order(c) + 1) % 3;
        setOrder(c, o);
        return o;
    }

    public static void toggle(Context c) {
        if (!active()) return;
        send(c, A_TOGGLE);
    }

    public static void next(Context c) {
        if (!active()) return;
        send(c, A_NEXT);
    }

    public static void prev(Context c) {
        if (!active()) return;
        send(c, A_PREV);
    }

    public static void stop(Context c) {
        send(c, A_STOP);
    }

    private static void send(Context c, String action) {
        try {
            Intent i = new Intent(c, PlayerService.class);
            i.setAction(action);
            if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i);
            else c.startService(i);
        } catch (Throwable t) {
            error = "播放服务起不来";
            poke(c);
        }
    }

    static void poke(Context c) {
        try {
            c.sendBroadcast(new Intent(ACTION_STATE));
        } catch (Throwable ignored) {
        }
    }
}
