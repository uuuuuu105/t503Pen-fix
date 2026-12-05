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

    public static final List<NetEase.Song> queue = new ArrayList<NetEase.Song>();
    public static volatile int index = -1;
    public static volatile boolean playing;
    public static volatile boolean preparing;
    public static volatile String title = "";
    public static volatile String artist = "";
    public static volatile String error = "";
    /** 当前曲目的封面；模块页与悬浮窗都读它，取流线程里补。 */
    public static volatile Bitmap art;
    /** 模块自己的音量（0–1），只作用在 Player 的 MediaPlayer 上，不碰系统媒体音量。 */
    public static volatile float volume = -1f;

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
        error = "";
        send(c, A_PLAY);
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
