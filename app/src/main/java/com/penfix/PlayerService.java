package com.penfix;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;

/**
 * 真正出声的地方：MediaPlayer + 前台服务。
 *
 * 取流是网络操作，放在子线程；拿不到直链（VIP / 版权）就自动跳下一首，
 * 跳满一圈还没有能播的直接停，并在状态里留一句话，不装死。
 */
public class PlayerService extends Service {

    private static final String CH = "penfix_player";
    private static final int NID = 1001;

    private MediaPlayer mp;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final java.util.Random random = new java.util.Random();
    private int fails;
    private PowerManager.WakeLock wake;
    private AudioManager am;
    private static volatile PlayerService live;

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    public static boolean isAlive() {
        return live != null;
    }

    /** 灵动岛取歌词进度；服务没起或播放器还没准备好时返回 0。 */
    public static int positionMs() {
        PlayerService s = live;
        if (s == null || s.mp == null) return 0;
        try {
            return Math.max(0, s.mp.getCurrentPosition());
        } catch (Throwable t) {
            return 0;
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        live = this;
        am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        mp = new MediaPlayer();
        mp.setAudioAttributes(new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build());
        applyVolume();
        mp.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
            @Override
            public void onPrepared(MediaPlayer m) {
                try {
                    m.start();
                } catch (Throwable ignored) {
                }
                Player.playing = true;
                Player.preparing = false;
                Player.poke(PlayerService.this);
                notifyNow();
            }
        });
        mp.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
            @Override
            public void onCompletion(MediaPlayer m) {
                step(1);
            }
        });
        mp.setOnErrorListener(new MediaPlayer.OnErrorListener() {
            @Override
            public boolean onError(MediaPlayer m, int what, int extra) {
                fails++;
                Player.preparing = false;
                if (fails <= Player.queue.size()) {
                    skipSoon();
                } else {
                    fail("码流解不开，可能是防盗链过期");
                }
                return true;
            }
        });
        createChannel();
        startForeground(NID, build("PenFix 播放器", "准备中", false));
        try {
            PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
            wake = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "penfix:player");
            wake.setReferenceCounted(false);
        } catch (Throwable ignored) {
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String a = intent == null ? null : intent.getAction();
        if (a == null) {
            if (!Player.active()) stopSelf();
            return START_NOT_STICKY;
        }
        if (Player.A_PLAY.equals(a)) {
            fails = 0;
            startCurrent();
        } else if (Player.A_TOGGLE.equals(a)) {
            toggle();
        } else if (Player.A_NEXT.equals(a)) {
            fails = 0;
            step(1);
        } else if (Player.A_PREV.equals(a)) {
            fails = 0;
            step(-1);
        } else if (Player.A_STOP.equals(a)) {
            stopSelf();
        } else if (Player.A_VOLUME.equals(a)) {
            applyVolume();
        }
        return START_NOT_STICKY;
    }

    /** 模块的音量滑杆走这里：只改本 MediaPlayer 的增益，不动系统音量。 */
    private void applyVolume() {
        try {
            float v = Player.volume(this);
            mp.setVolume(v, v);
        } catch (Throwable ignored) {
        }
    }

    private void toggle() {
        try {
            if (mp.isPlaying()) {
                mp.pause();
                Player.playing = false;
            } else {
                mp.start();
                Player.playing = true;
            }
            Player.poke(this);
            notifyNow();
        } catch (Throwable ignored) {
        }
    }

    /** 取不到流时别零延迟连打接口，隔 400ms 再跳，避免一秒钟把歌单刷成 403。 */
    private void skipSoon() {
        ui.postDelayed(new Runnable() {
            @Override
            public void run() {
                step(1);
            }
        }, 400);
    }

    private void step(int delta) {
        int n = Player.queue.size();
        if (n == 0) {
            fail("队列是空的");
            return;
        }
        int order = Player.order(this);
        if (order == Player.ORDER_SHUFFLE) {
            if (delta > 0) {
                if (n <= 1) {
                    startCurrent();
                    return;
                }
                int old = Player.index;
                int next;
                do {
                    next = random.nextInt(n);
                } while (next == old);
                Player.shuffleHistory.add(old);
                while (Player.shuffleHistory.size() > 100) {
                    Player.shuffleHistory.remove(0);
                }
                Player.index = next;
            } else {
                if (!Player.shuffleHistory.isEmpty()) {
                    Player.index = Player.shuffleHistory.remove(
                            Player.shuffleHistory.size() - 1);
                } else {
                    int next;
                    do {
                        next = random.nextInt(n);
                    } while (next == Player.index && n > 1);
                    Player.index = next;
                }
            }
        } else if (order == Player.ORDER_SEQUENTIAL) {
            int next = Player.index + delta;
            if (next >= n) {
                stopAtEnd();
                return;
            }
            if (next < 0) next = 0;
            Player.index = next;
        } else {
            Player.index = ((Player.index + delta) % n + n) % n;
        }
        startCurrent();
    }

    /** 顺序播放走到歌单末尾：保留最后一首的显示，停止播放服务。 */
    private void stopAtEnd() {
        Player.playing = false;
        Player.preparing = false;
        Player.poke(this);
        notifyNow();
        stopSelf();
    }

    private void startCurrent() {
        if (!Player.active()) {
            stopSelf();
            return;
        }
        final NetEase.Song s = Player.queue.get(Player.index);
        Player.title = s.name;
        Player.artist = s.artist;
        // 歌词和封面一样，不能让上一首的残值挂到新歌上。
        Player.lyric = null;
        // 封面：缓存命中先用，未命中先清空（别把上一首的图挂在新歌上）
        Bitmap cached = Player.artCache.get(s.id);
        Player.art = cached;
        if (cached == null) loadArt(s);
        loadLyric(s);
        Player.preparing = true;
        Player.playing = false;
        Player.error = "";
        Player.poke(this);
        notifyNow();
        try {
            if (wake != null && !wake.isHeld()) wake.acquire(30 * 60 * 1000L);
        } catch (Throwable ignored) {
        }
        new Thread(new Runnable() {
            @Override
            public void run() {
                final String url = NetEase.songUrl(PlayerService.this, s.id);
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        if (url == null) {
                            fails++;
                            Player.preparing = false;
                            if (fails <= Player.queue.size()) {
                                skipSoon();
                            } else {
                                fail("整张歌单都没有可用码流，可能需要登录或 VIP");
                            }
                            return;
                        }
                        playUrl(url);
                    }
                });
            }
        }, "penfix-song-url").start();
    }

    /** 歌词不影响起播：单独线程取，失败就显示“纯音乐”，不碰 Player.error。 */
    private void loadLyric(final NetEase.Song s) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                final NetEase.Lyric lyric = NetEase.lyric(PlayerService.this, s.id);
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        if (live != PlayerService.this) return;
                        if (!Player.active()) return;
                        NetEase.Song now = Player.queue.get(Player.index);
                        if (now.id != s.id) return;
                        Player.lyric = lyric;
                        Player.poke(PlayerService.this);
                    }
                });
            }
        }, "penfix-lyric").start();
    }

    /** 封面单独一条线程，取流该多久还是多久，不被图片拖慢。 */
    private void loadArt(final NetEase.Song s) {
        final boolean hasCover = s.cover != null && s.cover.length() > 0;
        new Thread(new Runnable() {
            @Override
            public void run() {
                // 曲库持久化只存了 id/name/artist，老数据没有 cover —— 用 song/detail 补
                String url = hasCover ? s.cover : NetEase.coverOf(PlayerService.this, s.id);
                if (url == null || url.length() == 0) return;
                final Bitmap b = NetEase.bitmap(url, 240);
                if (b == null) return;
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        if (!Player.active()) return;
                        NetEase.Song now = Player.queue.get(Player.index);
                        if (now.id != s.id) return;
                        if (Player.artCache.size() > 24) Player.artCache.clear();
                        Player.artCache.put(s.id, b);
                        Player.art = b;
                        Player.poke(PlayerService.this);
                    }
                });
            }
        }, "penfix-art").start();
    }

    private void playUrl(String url) {
        try {
            mp.reset();
            mp.setDataSource(url);
            mp.prepareAsync();
        } catch (Throwable t) {
            fails++;
            Player.preparing = false;
            if (fails <= Player.queue.size()) skipSoon();
            else fail("播放失败：" + t.getClass().getSimpleName());
        }
    }

    private void fail(String why) {
        Player.error = why;
        Player.playing = false;
        Player.preparing = false;
        Player.poke(this);
        notifyNow();
        ui.postDelayed(new Runnable() {
            @Override
            public void run() {
                stopSelf();
            }
        }, 1200);
    }

    // ---------------- 通知 ----------------

    private void createChannel() {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        NotificationChannel ch = new NotificationChannel(CH, "播放器", NotificationManager.IMPORTANCE_LOW);
        ch.setShowBadge(false);
        ch.setSound(null, null);
        nm.createNotificationChannel(ch);
    }

    private Notification build(String title, String text, boolean playing) {
        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CH)
                : new Notification.Builder(this);
        b.setSmallIcon(R.drawable.ic_play)
                .setContentTitle(title)
                .setContentText(text)
                .setOngoing(playing || Player.preparing)
                .setOnlyAlertOnce(true);
        return b.build();
    }

    private void notifyNow() {
        String t = Player.title == null || Player.title.length() == 0 ? "PenFix 播放器" : Player.title;
        String s;
        if (Player.error.length() > 0) s = Player.error;
        else if (Player.preparing) s = "取流中…";
        else s = Player.playing ? ("正在播放 · " + Player.artist) : ("已暂停 · " + Player.artist);
        try {
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.notify(NID, build(t, s, Player.playing));
        } catch (Throwable ignored) {
        }
    }

    @Override
    public void onDestroy() {
        if (live == this) live = null;
        try {
            mp.stop();
        } catch (Throwable ignored) {
        }
        try {
            mp.release();
        } catch (Throwable ignored) {
        }
        if (am != null) {
            try {
                am.abandonAudioFocus(null);
            } catch (Throwable ignored) {
            }
        }
        if (wake != null && wake.isHeld()) {
            try {
                wake.release();
            } catch (Throwable ignored) {
            }
        }
        Player.playing = false;
        Player.preparing = false;
        Player.lyric = null;
        Player.poke(this);
        super.onDestroy();
    }
}
