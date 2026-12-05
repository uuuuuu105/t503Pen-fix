package com.penfix;

import android.content.ComponentName;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.os.Looper;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import java.util.List;

/**
 * 只为读「谁在放歌」而存在的通知监听服务。
 *
 * 安卓上要拿到封面/曲名，只有两条路：读通知里的 MediaSession token，或者
 * MediaSessionManager.getActiveSessions()——两条都需要「通知使用权」。
 * 用户没授权时这里不会连上，音乐行照样能上一首/暂停/下一首（媒体键不需要权限），
 * 只是没有封面。
 */
public class MusicWatcher extends NotificationListenerService {

    private static MusicWatcher inst;

    private MediaController ctrl;
    private final Handler main = new Handler(Looper.getMainLooper());
    private int seq = 0;

    private final MediaController.Callback cb = new MediaController.Callback() {
        @Override
        public void onMetadataChanged(MediaMetadata metadata) {
            pull();
        }

        @Override
        public void onPlaybackStateChanged(PlaybackState state) {
            pull();
        }

        @Override
        public void onSessionDestroyed() {
            Music.clear(MusicWatcher.this);
        }
    };

    @Override
    public void onListenerConnected() {
        inst = this;
        refresh();
    }

    @Override
    public void onListenerDisconnected() {
        inst = null;
        Music.clear(this);
    }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        // 一来通知就查一遍太浪费，300ms 内的合并成一次
        final int my = ++seq;
        main.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (my == seq) refresh();
            }
        }, 300);
    }

    @Override
    public void onNotificationRemoved(StatusBarNotification sbn) {
        onNotificationPosted(sbn);
    }

    public static void refreshIfConnected() {
        MusicWatcher w = inst;
        if (w != null) w.refresh();
    }

    private void refresh() {
        try {
            MediaSessionManager msm =
                    (MediaSessionManager) getSystemService(MEDIA_SESSION_SERVICE);
            if (msm == null) return;
            List<MediaController> list = msm.getActiveSessions(
                    new ComponentName(this, MusicWatcher.class));
            MediaController pick = null;
            String want = Music.srcPkg(this);   // 单选取值；空串=自动
            if (list != null) {
                if (want.length() == 0) {
                    for (MediaController m : list) {
                        PlaybackState st = m.getPlaybackState();
                        if (st != null && st.getState() == PlaybackState.STATE_PLAYING) {
                            pick = m;
                            break;
                        }
                    }
                    if (pick == null && !list.isEmpty()) pick = list.get(0);
                } else {
                    for (MediaController m : list) {
                        if (want.equals(m.getPackageName())) {
                            pick = m;
                            break;
                        }
                    }
                    // 选定的 App 没在播就清空，别拿别的 App 顶上，否则单选取值等于没生效
                }
            }
            bind(pick);
        } catch (Throwable t) {
            // 没有通知使用权（或系统限制），静默
        }
    }

    private void bind(MediaController m) {
        if (m == ctrl) {
            pull();
            return;
        }
        if (ctrl != null) {
            try {
                ctrl.unregisterCallback(cb);
            } catch (Throwable ignored) {
            }
        }
        ctrl = m;
        if (ctrl == null) {
            Music.clear(this);
            return;
        }
        try {
            ctrl.registerCallback(cb, main);
        } catch (Throwable ignored) {
        }
        pull();
    }

    private void pull() {
        MediaController c = ctrl;
        if (c == null) {
            Music.clear(this);
            return;
        }
        try {
            Music.apply(this, c.getPackageName(), c.getMetadata(), c.getPlaybackState());
        } catch (Throwable t) {
            Music.clear(this);
        }
    }
}
