package com.penfix;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.os.Build;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.KeyEvent;

/**
 * 音乐状态与传输控制。
 *
 * 控制走 {@link AudioManager#dispatchMediaKeyEvent}：不需要任何权限，谁在播就发给谁。
 * 封面/曲名走 MediaSession，这需要「通知使用权」，由 {@link MusicWatcher} 负责读取。
 */
public final class Music {

    public static final String ACTION_MUSIC = "com.penfix.action.MUSIC";

    /** 歌单/曲目来源，单选取值；空串 = 跟随正在播放的那个会话。 */
    public static final String P_SRC = "music_src";
    public static final String[] SRC_PKG = {
            "", "com.tencent.qqmusic", "com.kugou.android",
            "com.spotify.music", "com.netease.cloudmusic"};
    public static final String[] SRC_SHORT = {"自动", "QQ", "酷狗", "Spot", "网易"};
    public static final String[] SRC_FULL = {
            "自动（跟随正在播放）", "QQ音乐", "酷狗音乐", "Spotify", "网易云音乐"};

    public static volatile boolean playing;
    public static volatile boolean has;
    public static volatile String title = "";
    public static volatile String artist = "";
    public static volatile String pkg = "";
    public static volatile Bitmap art;
    /** 当前媒体时长/播放位置；未知时为 0。 */
    public static volatile long durationMs;
    public static volatile long positionMs;
    private static volatile long positionAt;

    private Music() {
    }

    /** 没授权时返回 false，UI 上点圆盘就跳去开权限。 */
    public static boolean granted(Context c) {
        try {
            if (Build.VERSION.SDK_INT >= 27) {
                android.app.NotificationManager nm =
                        (android.app.NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
                return nm != null && nm.isNotificationListenerAccessGranted(
                        new ComponentName(c, MusicWatcher.class));
            }
            // 7.1 及以下没有这个 API，退回读 Secure 表
            String s = Settings.Secure.getString(c.getContentResolver(),
                    "enabled_notification_listeners");
            return s != null && s.contains(c.getPackageName());
        } catch (Throwable t) {
            return false;
        }
    }

    public static void openGrant(Context c) {
        try {
            Intent i = new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            c.startActivity(i);
        } catch (Throwable t) {
            try {
                Intent i = new Intent(Settings.ACTION_SETTINGS);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                c.startActivity(i);
            } catch (Throwable ignored) {
            }
        }
    }

    public static void toggle(Context c) {
        send(c, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE);
    }

    public static void next(Context c) {
        send(c, KeyEvent.KEYCODE_MEDIA_NEXT);
    }

    public static void prev(Context c) {
        send(c, KeyEvent.KEYCODE_MEDIA_PREVIOUS);
    }

    private static void send(Context c, int code) {
        try {
            AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
            if (am == null) return;
            long t = SystemClock.uptimeMillis();
            am.dispatchMediaKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0));
            am.dispatchMediaKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_UP, code, 0));
        } catch (Throwable ignored) {
        }
    }

    public static int srcIndex(Context c) {
        try {
            int i = c.getSharedPreferences(FloatingService.PREFS, Context.MODE_PRIVATE)
                    .getInt(P_SRC, 0);
            return (i < 0 || i >= SRC_PKG.length) ? 0 : i;
        } catch (Throwable t) {
            return 0;
        }
    }

    /** 当前选中的来源包名；空串表示不限制。 */
    public static String srcPkg(Context c) {
        return SRC_PKG[srcIndex(c)];
    }

    public static String srcShort(Context c) {
        return SRC_SHORT[srcIndex(c)];
    }

    /** 单选取值：点一下换下一个，存进 prefs，并让 watcher 重新挑会话。 */
    public static int cycleSrc(Context c) {
        int i = (srcIndex(c) + 1) % SRC_PKG.length;
        c.getSharedPreferences(FloatingService.PREFS, Context.MODE_PRIVATE)
                .edit().putInt(P_SRC, i).apply();
        MusicWatcher.refreshIfConnected();
        poke(c);
        return i;
    }

    /** 让悬浮窗重画音乐行。 */
    public static void poke(Context c) {
        try {
            c.sendBroadcast(new Intent(ACTION_MUSIC));
        } catch (Throwable ignored) {
        }
    }

    /** 由 MusicWatcher 调，把 MediaSession 的东西搬进静态位。只在真的变了才重建 bitmap。 */
    static void apply(Context c, String pkgName, MediaMetadata md, PlaybackState st) {
        String nt = "";
        String na = "";
        Bitmap nb = null;
        if (md != null) {
            CharSequence t = md.getText(MediaMetadata.METADATA_KEY_TITLE);
            CharSequence a = md.getText(MediaMetadata.METADATA_KEY_ARTIST);
            if (t == null || t.length() == 0) t = md.getText(MediaMetadata.METADATA_KEY_DISPLAY_TITLE);
            if (a == null || a.length() == 0) a = md.getText(MediaMetadata.METADATA_KEY_ALBUM);
            nt = t == null ? "" : t.toString();
            na = a == null ? "" : a.toString();
            nb = md.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
            if (nb == null) nb = md.getBitmap(MediaMetadata.METADATA_KEY_ART);
            if (nb == null) nb = md.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON);
        }
        boolean nplaying = st != null && st.getState() == PlaybackState.STATE_PLAYING;
        if (nb != null && nb.getWidth() > 512) {
            try {
                float s = 512f / nb.getWidth();
                nb = Bitmap.createScaledBitmap(nb, 512, Math.max(1, Math.round(nb.getHeight() * s)), true);
            } catch (Throwable ignored) {
            }
        }
        playing = nplaying;
        has = true;
        title = nt;
        artist = na;
        pkg = pkgName == null ? "" : pkgName;
        art = nb;
        durationMs = md == null ? 0 : Math.max(0,
                md.getLong(MediaMetadata.METADATA_KEY_DURATION));
        positionMs = st == null ? 0 : Math.max(0, st.getPosition());
        positionAt = SystemClock.elapsedRealtime();
        poke(c);
    }

    static void clear(Context c) {
        boolean had = has;
        has = false;
        playing = false;
        title = "";
        artist = "";
        pkg = "";
        art = null;
        durationMs = 0;
        positionMs = 0;
        positionAt = 0;
        if (had) poke(c);
    }

    /** 播放进度位置；播放中按 elapsedRealtime 继续走，暂停时停在最后一帧。 */
    public static long currentPosition() {
        long p = positionMs;
        if (playing && positionAt > 0) p += SystemClock.elapsedRealtime() - positionAt;
        if (durationMs > 0 && p > durationMs) p = durationMs;
        return Math.max(0, p);
    }

    static String describe() {
        if (!has) return "";
        String s = title.length() == 0 ? "未知曲目" : title;
        if (artist.length() > 0) s = s + " · " + artist;
        return s;
    }

    @SuppressWarnings("unused")
    static Uri none() {
        return null;
    }
}
