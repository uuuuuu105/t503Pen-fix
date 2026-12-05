package com.penfix.modules.netlogin;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.penfix.NetEase;
import com.penfix.Theme;
import com.penfix.module.Module;

/**
 * 网易云登录模块 v1。
 *
 * 把 netease_cookie.py 的扫码/手机号/短信登录、Cookie 校验与三种格式导出，
 * 以及 demo_play.py 的取流+歌词预览，收进 PenFix 模块页的一页里。
 * 登录成功后直接写宿主的 NetEase.setCookie（AES/GCM），音乐模块立即能用。
 *
 * 不读网易云客户端数据、不 hook、不上传；只和 music.163.com 通信。
 */
public class NeteaseLoginModule implements Module {

    private Activity act;
    private Context app;
    private LinearLayout root;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private NeteaseApi api;

    private volatile boolean closed;
    private volatile int qrSeq;
    private volatile boolean qrRunning;

    private TextView chip, accName, accSub, qrState, cookieState, demoOut;
    private ImageView avatar;
    private TextView avatarFallback;
    private LinearLayout qrBox, phoneBox;
    private ImageView qrImg;
    private EditText etPhone, etPwd, etCode, etSong;
    private Button btnQr, btnPhone, btnCheck, btnSend, btnPhoneLogin, btnDemo;
    private String lastDemoUrl = "";

    private NeteaseApi.Account account;

    // ---------------- 主题 ----------------

    private int cText() {
        return act != null && !Theme.dark(act) ? 0xFF131A22 : 0xFFEDF2F7;
    }

    private int cSub() {
        return act != null && !Theme.dark(act) ? 0xFF6C7887 : 0xFF8C96A4;
    }

    private int dp(float v) {
        return Math.round(v * act.getResources().getDisplayMetrics().density);
    }

    private void action(Button b) {
        b.setAllCaps(false);
        b.setTextSize(12);
        b.setTextColor(cText());
        b.setBackground(Theme.ghost(act, 12));
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(dp(36));
        b.setMinimumHeight(dp(36));
        b.setPadding(dp(12), 0, dp(12), 0);
        b.setStateListAnimator(null);
    }

    private void primary(Button b) {
        int accent = Theme.accent(act);
        b.setAllCaps(false);
        b.setTextSize(12);
        b.setTextColor(Theme.contrast(accent));
        GradientDrawable g = new GradientDrawable();
        g.setColor(accent);
        g.setCornerRadius(dp(12));
        b.setBackground(g);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(dp(38));
        b.setMinimumHeight(dp(38));
        b.setPadding(dp(12), 0, dp(12), 0);
        b.setStateListAnimator(null);
    }

    private LinearLayout card(int topMargin) {
        LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(Theme.ghost(act, 12));
        int p = dp(10);
        box.setPadding(p, p, p, p);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(topMargin);
        box.setLayoutParams(lp);
        return box;
    }

    private TextView label(String text, int size, boolean bold) {
        TextView t = new TextView(act);
        t.setText(text);
        t.setTextSize(size);
        t.setTextColor(cText());
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private TextView hint(String text) {
        TextView t = new TextView(act);
        t.setText(text);
        t.setTextSize(10);
        t.setTextColor(cSub());
        t.setLineSpacing(dp(2), 1f);
        return t;
    }

    private EditText input(String hintText, int type) {
        EditText e = new EditText(act);
        e.setHint(hintText);
        e.setHintTextColor(cSub());
        e.setTextColor(cText());
        e.setTextSize(12);
        e.setSingleLine(true);
        e.setInputType(type);
        e.setBackground(Theme.ghost(act, 8));
        e.setPadding(dp(10), dp(6), dp(10), dp(6));
        e.setMinHeight(dp(38));
        return e;
    }

    private LinearLayout row() {
        LinearLayout r = new LinearLayout(act);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        return r;
    }

    private LinearLayout.LayoutParams weight() {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    }

    private void gap(View v, int leftDp) {
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) v.getLayoutParams();
        if (lp == null) lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = dp(leftDp);
        v.setLayoutParams(lp);
    }

    private void toast(String s) {
        if (act != null && !closed) Toast.makeText(act, s, Toast.LENGTH_SHORT).show();
    }

    private void post(Runnable r) {
        ui.post(new Runnable() {
            @Override
            public void run() {
                if (!closed) r.run();
            }
        });
    }

    // ---------------- 生命周期 ----------------

    @Override
    public void mount(Activity host, ViewGroup container) {
        act = host;
        app = host.getApplicationContext();
        closed = false;
        api = new NeteaseApi();
        try {
            String saved = NetEase.cookie(host);
            if (saved != null && saved.length() > 0) api.loadCookie(saved);
        } catch (Throwable ignored) {
        }

        root = new LinearLayout(host);
        root.setOrientation(LinearLayout.VERTICAL);
        container.addView(root, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        buildHeader();
        buildAccount();
        buildLoginButtons();
        buildQrBox();
        buildPhoneBox();
        buildCookieCard();
        buildDemoCard();
        buildHelp();

        refreshAccountState();
        if (api.hasCookie()) check(false);
    }

    @Override
    public void unmount() {
        closed = true;
        qrSeq++;
        qrRunning = false;
        ui.removeCallbacksAndMessages(null);
        act = null;
        root = null;
    }

    // ---------------- 头部 / 账号 ----------------

    private void buildHeader() {
        LinearLayout head = row();
        root.addView(head, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView title = label("网易云登录", 14, true);
        head.addView(title, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        chip = new TextView(act);
        chip.setTextSize(10);
        chip.setPadding(dp(8), dp(3), dp(8), dp(3));
        head.addView(chip);

        TextView sub = hint("扫码走官方流程 · Cookie 只存本机 · 登录后音乐模块直接可用");
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = dp(3);
        root.addView(sub, slp);
    }

    private void buildAccount() {
        LinearLayout box = card(10);

        LinearLayout r = row();
        box.addView(r, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        FrameLayout wrap = new FrameLayout(act);
        r.addView(wrap, new LinearLayout.LayoutParams(dp(40), dp(40)));

        avatar = new ImageView(act);
        avatar.setScaleType(ImageView.ScaleType.CENTER_CROP);
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(Theme.dark(act) ? 0xFF232B35 : 0xFFE3E9F1);
        avatar.setBackground(circle);
        wrap.addView(avatar, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        avatarFallback = new TextView(act);
        avatarFallback.setText("♪");
        avatarFallback.setTextSize(17);
        avatarFallback.setTextColor(cSub());
        avatarFallback.setGravity(Gravity.CENTER);
        wrap.addView(avatarFallback, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout col = new LinearLayout(act);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams clp = weight();
        clp.leftMargin = dp(10);
        r.addView(col, clp);

        accName = label("未登录", 13, true);
        accName.setSingleLine(true);
        accName.setEllipsize(TextUtils.TruncateAt.END);
        col.addView(accName, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        accSub = hint("扫码或手机号登录后，这里显示昵称 / UID / 会员");
        accSub.setSingleLine(true);
        accSub.setEllipsize(TextUtils.TruncateAt.END);
        col.addView(accSub, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        root.addView(box);
    }

    private void buildLoginButtons() {
        LinearLayout r = row();
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(8);
        root.addView(r, lp);

        btnQr = new Button(act);
        btnQr.setText("扫码登录");
        primary(btnQr);
        r.addView(btnQr, weight());

        btnPhone = new Button(act);
        btnPhone.setText("手机号登录");
        action(btnPhone);
        LinearLayout.LayoutParams p2 = weight();
        p2.leftMargin = dp(6);
        r.addView(btnPhone, p2);

        btnCheck = new Button(act);
        btnCheck.setText("校验");
        action(btnCheck);
        LinearLayout.LayoutParams p3 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p3.leftMargin = dp(6);
        r.addView(btnCheck, p3);

        btnQr.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (qrRunning) cancelQr("已取消扫码");
                else startQr();
            }
        });
        btnPhone.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (phoneBox.getVisibility() == View.VISIBLE) {
                    phoneBox.setVisibility(View.GONE);
                    btnPhone.setText("手机号登录");
                } else {
                    cancelQr("");
                    phoneBox.setVisibility(View.VISIBLE);
                    btnPhone.setText("收起手机号");
                }
            }
        });
        btnCheck.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                check(true);
            }
        });
    }

    // ---------------- 扫码 ----------------

    private void buildQrBox() {
        qrBox = new LinearLayout(act);
        qrBox.setOrientation(LinearLayout.VERTICAL);
        qrBox.setGravity(Gravity.CENTER_HORIZONTAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFFFFFFFF);
        bg.setCornerRadius(dp(12));
        qrBox.setBackground(bg);
        int p = dp(10);
        qrBox.setPadding(p, p, p, p);
        qrBox.setVisibility(View.GONE);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(8);
        root.addView(qrBox, lp);

        qrImg = new ImageView(act);
        qrImg.setScaleType(ImageView.ScaleType.FIT_CENTER);
        qrBox.addView(qrImg, new LinearLayout.LayoutParams(dp(210), dp(210)));

        qrState = new TextView(act);
        qrState.setTextSize(11);
        qrState.setTextColor(0xFF404A56);
        qrState.setGravity(Gravity.CENTER);
        qrState.setPadding(0, dp(6), 0, 0);
        qrBox.addView(qrState, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        Button cancel = new Button(act);
        cancel.setText("取消");
        cancel.setAllCaps(false);
        cancel.setTextSize(11);
        cancel.setTextColor(0xFF404A56);
        GradientDrawable cg = new GradientDrawable();
        cg.setColor(0xFFEFF2F6);
        cg.setCornerRadius(dp(10));
        cancel.setBackground(cg);
        cancel.setMinHeight(dp(32));
        cancel.setStateListAnimator(null);
        cancel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                cancelQr("已取消扫码");
            }
        });
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(32));
        clp.topMargin = dp(6);
        qrBox.addView(cancel, clp);
    }

    private void startQr() {
        cancelQr("");
        qrRunning = true;
        final int seq = ++qrSeq;
        qrBox.setVisibility(View.VISIBLE);
        qrImg.setImageDrawable(null);
        qrState.setText("正在获取二维码…");
        btnQr.setText("取消扫码");
        setBusy(true);

        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    final NeteaseApi.Qr qr = api.qrCreate();
                    final Bitmap bmp = QrRender.bitmap(qr.url, 8, 3);
                    post(new Runnable() {
                        @Override
                        public void run() {
                            if (seq != qrSeq) return;
                            qrImg.setImageBitmap(bmp);
                            qrState.setText("等待扫码… 剩余 3:00");
                            setBusy(false);
                        }
                    });

                    long start = System.currentTimeMillis();
                    long last = start;
                    while (!closed && seq == qrSeq && System.currentTimeMillis() - start < 180000) {
                        int code = api.qrPoll(qr.key);
                        if (code == NeteaseApi.QR_OK) {
                            finishLogin("扫码登录成功", seq);
                            return;
                        }
                        if (code == NeteaseApi.QR_EXPIRED) {
                            failQr("二维码已过期，请重新生成", seq);
                            return;
                        }
                        if (code == NeteaseApi.QR_SCANNED) {
                            postState("已扫码，请在手机上点「确认登录」", seq);
                        } else if (System.currentTimeMillis() - last >= 1000) {
                            last = System.currentTimeMillis();
                            long left = Math.max(0, 180 - (System.currentTimeMillis() - start) / 1000);
                            postState("等待扫码… 剩余 " + (left / 60) + ":"
                                    + (left % 60 < 10 ? "0" : "") + (left % 60), seq);
                        }
                        Thread.sleep(2000);
                    }
                    if (seq == qrSeq && !closed) failQr("等待扫码超时", seq);
                } catch (final Throwable t) {
                    failQr(msg(t), seq);
                }
            }
        }, "penfix-netease-qr").start();
    }

    private void postState(final String text, final int seq) {
        post(new Runnable() {
            @Override
            public void run() {
                if (seq == qrSeq) qrState.setText(text);
            }
        });
    }

    private void failQr(final String message, final int seq) {
        if (seq != qrSeq || closed) return;
        qrRunning = false;
        post(new Runnable() {
            @Override
            public void run() {
                qrState.setText(message);
                btnQr.setText("重新扫码");
                setBusy(false);
            }
        });
    }

    private void cancelQr(String message) {
        qrSeq++;
        qrRunning = false;
        if (qrBox != null) qrBox.setVisibility(View.GONE);
        if (btnQr != null) btnQr.setText("扫码登录");
        setBusy(false);
        if (message != null && message.length() > 0) toast(message);
    }

    // ---------------- 手机号 ----------------

    private void buildPhoneBox() {
        phoneBox = new LinearLayout(act);
        phoneBox.setOrientation(LinearLayout.VERTICAL);
        phoneBox.setBackground(Theme.ghost(act, 12));
        int p = dp(10);
        phoneBox.setPadding(p, p, p, p);
        phoneBox.setVisibility(View.GONE);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(8);
        root.addView(phoneBox, lp);

        etPhone = input("手机号（+86）", InputType.TYPE_CLASS_PHONE);
        phoneBox.addView(etPhone, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        etPwd = input("密码（与验证码二选一）", InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        plp.topMargin = dp(6);
        phoneBox.addView(etPwd, plp);

        LinearLayout codeRow = row();
        LinearLayout.LayoutParams crlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        crlp.topMargin = dp(6);
        phoneBox.addView(codeRow, crlp);

        etCode = input("短信验证码", InputType.TYPE_CLASS_NUMBER);
        codeRow.addView(etCode, weight());

        btnSend = new Button(act);
        btnSend.setText("发送验证码");
        action(btnSend);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(38));
        slp.leftMargin = dp(6);
        codeRow.addView(btnSend, slp);

        btnPhoneLogin = new Button(act);
        btnPhoneLogin.setText("登录");
        primary(btnPhoneLogin);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(38));
        blp.topMargin = dp(8);
        phoneBox.addView(btnPhoneLogin, blp);

        TextView warn = hint("密码 / 短信登录容易触发网易风控，优先用扫码。");
        LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        wlp.topMargin = dp(6);
        phoneBox.addView(warn, wlp);

        btnSend.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                sendSms();
            }
        });
        btnPhoneLogin.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                phoneLogin();
            }
        });
    }

    private void sendSms() {
        final String phone = etPhone.getText().toString().trim();
        if (!phone.matches("\\d{6,15}")) {
            toast("先填正确的手机号");
            return;
        }
        btnSend.setEnabled(false);
        btnSend.setText("发送中…");
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    api.smsSend(phone);
                    post(new Runnable() {
                        @Override
                        public void run() {
                            toast("验证码已发送");
                            countdownSend();
                        }
                    });
                } catch (final Throwable t) {
                    post(new Runnable() {
                        @Override
                        public void run() {
                            toast("发送失败：" + msg(t));
                            btnSend.setEnabled(true);
                            btnSend.setText("发送验证码");
                        }
                    });
                }
            }
        }, "penfix-netease-sms").start();
    }

    private void countdownSend() {
        for (int i = 60; i >= 0; i--) {
            final int left = i;
            ui.postDelayed(new Runnable() {
                @Override
                public void run() {
                    if (closed || btnSend == null) return;
                    if (left == 0) {
                        btnSend.setEnabled(true);
                        btnSend.setText("重新发送");
                    } else {
                        btnSend.setEnabled(false);
                        btnSend.setText(left + "s");
                    }
                }
            }, (60 - i) * 1000L);
        }
    }

    private void phoneLogin() {
        final String phone = etPhone.getText().toString().trim();
        final String pwd = etPwd.getText().toString();
        final String code = etCode.getText().toString().trim();
        if (!phone.matches("\\d{6,15}")) {
            toast("先填正确的手机号");
            return;
        }
        if (pwd.length() == 0 && code.length() == 0) {
            toast("密码和验证码至少填一项");
            return;
        }
        setBusy(true);
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    NeteaseApi.LoginResult r = api.phoneLogin(phone,
                            pwd.length() == 0 ? null : pwd,
                            code.length() == 0 ? null : code);
                    if (!r.ok) {
                        final String m = r.message;
                        post(new Runnable() {
                            @Override
                            public void run() {
                                toast(m);
                                setBusy(false);
                            }
                        });
                        return;
                    }
                    finishLogin("手机号登录成功", -1);
                } catch (final Throwable t) {
                    post(new Runnable() {
                        @Override
                        public void run() {
                            toast("登录失败：" + msg(t));
                            setBusy(false);
                        }
                    });
                }
            }
        }, "penfix-netease-phone").start();
    }

    // ---------------- 登录完成 / 校验 ----------------

    /** seq >= 0 时只处理当前扫码会话；手机号登录传 -1。 */
    private void finishLogin(final String message, final int seq) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    final NeteaseApi.Account a = api.account();
                    if (a == null) {
                        post(new Runnable() {
                            @Override
                            public void run() {
                                if (seq >= 0 && seq != qrSeq) return;
                                qrRunning = false;
                                if (seq < 0) {
                                    toast("登录返回成功，但没拿到有效 Cookie，可能触发风控");
                                } else {
                                    qrState.setText("登录返回成功，但没拿到有效 Cookie，可能触发风控");
                                    btnQr.setText("重新扫码");
                                }
                                setBusy(false);
                            }
                        });
                        return;
                    }
                    NetEase.setCookie(app, api.cookie());
                    post(new Runnable() {
                        @Override
                        public void run() {
                            if (seq >= 0 && seq != qrSeq) return;
                            account = a;
                            applyAccount(a);
                            qrRunning = false;
                            qrBox.setVisibility(View.GONE);
                            btnQr.setText("扫码登录");
                            btnPhone.setText("手机号登录");
                            phoneBox.setVisibility(View.GONE);
                            etPwd.setText("");
                            etCode.setText("");
                            setBusy(false);
                            toast(message + "：" + a.nickname + "，Cookie 已写入音乐模块");
                        }
                    });
                } catch (final Throwable t) {
                    post(new Runnable() {
                        @Override
                        public void run() {
                            if (seq >= 0 && seq != qrSeq) return;
                            qrRunning = false;
                            setBusy(false);
                            toast("登录后校验失败：" + msg(t));
                        }
                    });
                }
            }
        }, "penfix-netease-finish").start();
    }

    private void check(final boolean loud) {
        if (!api.hasCookie()) {
            try {
                String saved = NetEase.cookie(app);
                if (saved != null && saved.length() > 0) api.loadCookie(saved);
            } catch (Throwable ignored) {
            }
        }
        if (!api.hasCookie()) {
            if (loud) toast("还没有 Cookie，先扫码登录");
            return;
        }
        if (loud) toast("正在校验 Cookie…");
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    final NeteaseApi.Account a = api.account();
                    post(new Runnable() {
                        @Override
                        public void run() {
                            if (a == null) {
                                chip("已失效", false);
                                accName.setText("Cookie 无效或已过期");
                                accSub.setText("重新扫码，或清空后换一个账号");
                                if (loud) toast("Cookie 无效或已过期");
                                return;
                            }
                            account = a;
                            applyAccount(a);
                            if (loud) toast("Cookie 有效：" + a.nickname);
                        }
                    });
                } catch (final Throwable t) {
                    post(new Runnable() {
                        @Override
                        public void run() {
                            if (loud) toast("校验失败：" + msg(t));
                        }
                    });
                }
            }
        }, "penfix-netease-check").start();
    }

    private void applyAccount(final NeteaseApi.Account a) {
        accName.setText(a.nickname);
        String sub = "UID " + a.userId + " · " + a.vip;
        if (a.level > 0) sub += " · Lv." + a.level;
        accSub.setText(sub);
        chip("已登录", true);
        refreshCookieState();

        if (a.avatar != null && a.avatar.length() > 0) {
            new Thread(new Runnable() {
                @Override
                public void run() {
                    final Bitmap bmp = NetEase.bitmap(a.avatar, 96);
                    post(new Runnable() {
                        @Override
                        public void run() {
                            if (bmp != null && avatar != null) {
                                avatar.setImageBitmap(bmp);
                                avatarFallback.setVisibility(View.GONE);
                            }
                        }
                    });
                }
            }, "penfix-netease-avatar").start();
        }
    }

    private void refreshAccountState() {
        if (api.hasCookie()) {
            chip("待校验", false);
            accName.setText("已存 Cookie");
            accSub.setText("点「校验」确认是否还有效");
            refreshCookieState();
        } else {
            chip("未登录", false);
            accName.setText("未登录");
            accSub.setText("扫码或手机号登录后，这里显示昵称 / UID / 会员");
        }
    }

    private void chip(String text, boolean ok) {
        chip.setText(text);
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(20));
        if (ok) g.setColor(0x3322C55E);
        else g.setColor(Theme.dark(act) ? 0x22FFFFFF : 0x11000000);
        chip.setBackground(g);
        chip.setTextColor(ok ? 0xFF19A85B : cSub());
    }

    // ---------------- Cookie ----------------

    private void buildCookieCard() {
        LinearLayout box = card(12);
        root.addView(box);

        LinearLayout head = row();
        box.addView(head, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        head.addView(label("Cookie", 12, true), weight());

        cookieState = new TextView(act);
        cookieState.setTextSize(10);
        cookieState.setTextColor(cSub());
        head.addView(cookieState);

        TextView preview = new TextView(act);
        preview.setTextSize(10);
        preview.setTextColor(cSub());
        preview.setSingleLine(true);
        preview.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        preview.setText("MUSIC_U=…（保存在本机 Keystore，日志里不出现明文）");
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        plp.topMargin = dp(4);
        box.addView(preview, plp);

        LinearLayout r = row();
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.topMargin = dp(8);
        box.addView(r, rlp);

        Button copy = new Button(act);
        copy.setText("复制");
        action(copy);
        r.addView(copy, weight());

        Button save = new Button(act);
        save.setText("存入 PenFix");
        action(save);
        LinearLayout.LayoutParams s2 = weight();
        s2.leftMargin = dp(6);
        r.addView(save, s2);

        Button export = new Button(act);
        export.setText("导出");
        action(export);
        LinearLayout.LayoutParams s3 = weight();
        s3.leftMargin = dp(6);
        r.addView(export, s3);

        Button clear = new Button(act);
        clear.setText("清除");
        action(clear);
        LinearLayout.LayoutParams s4 = weight();
        s4.leftMargin = dp(6);
        r.addView(clear, s4);

        copy.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String ck = api.cookie();
                if (!api.hasCookie()) {
                    toast("还没有 Cookie");
                    return;
                }
                copyText(ck);
                toast("Cookie 已复制");
            }
        });
        save.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String ck = api.cookie();
                if (!api.hasCookie()) {
                    toast("还没有 Cookie");
                    return;
                }
                NetEase.setCookie(app, ck);
                refreshCookieState();
                toast("已存入 PenFix，音乐模块立即生效");
            }
        });
        export.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                exportFiles();
            }
        });
        clear.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                api.clear();
                NetEase.setCookie(app, "");
                account = null;
                avatar.setImageDrawable(null);
                avatarFallback.setVisibility(View.VISIBLE);
                refreshAccountState();
                refreshCookieState();
                toast("已清除本机 Cookie");
            }
        });

        refreshCookieState();
    }

    private void refreshCookieState() {
        if (cookieState == null) return;
        int n = api.hasCookie() ? api.cookie().length() : 0;
        cookieState.setText(n == 0 ? "未保存" : "已保存 · " + n + " 字符");
    }

    private void exportFiles() {
        if (!api.hasCookie()) {
            toast("还没有 Cookie");
            return;
        }
        toast("正在导出…");
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    java.io.File base = app.getExternalFilesDir(null);
                    if (base == null) base = app.getFilesDir();
                    final java.io.File out = api.export(base, account);
                    post(new Runnable() {
                        @Override
                        public void run() {
                            toast("已导出到 " + out.getAbsolutePath());
                            if (demoOut != null) {
                                demoOut.setText("已导出：\n" + out.getAbsolutePath()
                                        + "\ncookie.txt / cookie.json / cookie.env");
                            }
                        }
                    });
                } catch (final Throwable t) {
                    post(new Runnable() {
                        @Override
                        public void run() {
                            toast("导出失败：" + msg(t));
                        }
                    });
                }
            }
        }, "penfix-netease-export").start();
    }

    private void copyText(String s) {
        try {
            ClipboardManager cm = (ClipboardManager) act.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("netease_cookie", s));
        } catch (Throwable ignored) {
        }
    }

    // ---------------- 取流测试 ----------------

    private void buildDemoCard() {
        LinearLayout box = card(12);
        root.addView(box);

        LinearLayout head = row();
        box.addView(head, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        head.addView(label("取流测试", 12, true), weight());
        TextView tag = hint("demo_play");
        head.addView(tag);

        LinearLayout r = row();
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.topMargin = dp(6);
        box.addView(r, rlp);

        etSong = input("歌曲 ID，默认 347230《海阔天空》", InputType.TYPE_CLASS_NUMBER);
        r.addView(etSong, weight());

        btnDemo = new Button(act);
        btnDemo.setText("取流");
        action(btnDemo);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(38));
        blp.leftMargin = dp(6);
        r.addView(btnDemo, blp);

        demoOut = new TextView(act);
        demoOut.setTextSize(10);
        demoOut.setTextColor(cSub());
        demoOut.setTypeface(Typeface.MONOSPACE);
        demoOut.setTextIsSelectable(true);
        demoOut.setLineSpacing(dp(2), 1f);
        demoOut.setText("用当前 Cookie 调 song/detail + player/url + lyric，验证直链和歌词能不能取到。");
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.topMargin = dp(8);
        box.addView(demoOut, dlp);

        btnDemo.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                runDemo();
            }
        });
        demoOut.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (lastDemoUrl.length() > 0) {
                    copyText(lastDemoUrl);
                    toast("播放直链已复制（有时效，现取现用）");
                }
            }
        });
    }

    private void runDemo() {
        String s = etSong.getText().toString().trim();
        final long id = s.length() == 0 ? 347230L : parseLong(s);
        if (id <= 0) {
            toast("歌曲 ID 不对");
            return;
        }
        btnDemo.setEnabled(false);
        btnDemo.setText("取流中…");
        demoOut.setText("正在请求网易…");
        new Thread(new Runnable() {
            @Override
            public void run() {
                final NeteaseApi.Demo d = api.demo(id);
                post(new Runnable() {
                    @Override
                    public void run() {
                        btnDemo.setEnabled(true);
                        btnDemo.setText("取流");
                        renderDemo(d);
                    }
                });
            }
        }, "penfix-netease-demo").start();
    }

    private void renderDemo(NeteaseApi.Demo d) {
        StringBuilder sb = new StringBuilder();
        sb.append("曲目：").append(d.name);
        if (d.artist.length() > 0) sb.append(" - ").append(d.artist);
        sb.append('\n');
        if (d.url.length() > 0) {
            sb.append("码率：").append(d.br / 1000).append(" kbps  ")
                    .append("格式：").append(d.type).append('\n');
            lastDemoUrl = d.url;
            String shown = d.url.length() > 78 ? d.url.substring(0, 78) + "…" : d.url;
            sb.append("直链：").append(shown).append('\n');
            sb.append("（点这段可复制完整直链，有时效）\n");
        } else {
            lastDemoUrl = "";
            sb.append("直链：取不到\n");
            if (d.error.length() > 0) sb.append("原因：").append(d.error).append('\n');
            sb.append("确认 Cookie 有效；VIP / 版权曲目需要登录。\n");
        }
        if (!d.lyrics.isEmpty()) {
            sb.append("\n歌词预览：\n");
            for (String line : d.lyrics) sb.append(line).append('\n');
        } else {
            sb.append("\n歌词：没有取到（可能是纯音乐或接口没返回）");
        }
        demoOut.setText(sb.toString());
    }

    private static long parseLong(String s) {
        try {
            return Long.parseLong(s);
        } catch (Throwable t) {
            return 0;
        }
    }

    // ---------------- 说明 ----------------

    private void buildHelp() {
        TextView help = hint("说明：扫码 / 手机号都走网易官方登录，Cookie 只在本机使用；"
                + "登录成功会自动写入 PenFix 的加密存储，打开「音乐」模块就能播 VIP 曲目。"
                + "Cookie 等同账号密码，别发给别人，也别提交到公开仓库。");
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(10);
        lp.bottomMargin = dp(4);
        root.addView(help, lp);
    }

    // ---------------- 状态 ----------------

    private void setBusy(boolean busy) {
        if (btnQr == null) return;
        if (busy) {
            btnPhone.setEnabled(false);
            btnCheck.setEnabled(false);
        } else if (!qrRunning) {
            btnPhone.setEnabled(true);
            btnCheck.setEnabled(true);
        }
        // 扫码进行中要留着「取消扫码」可点，其它请求进行中锁住
        btnQr.setEnabled(!busy || qrRunning);
    }

    private static String msg(Throwable t) {
        String m = t.getMessage();
        return m == null || m.length() == 0 ? t.getClass().getSimpleName() : m;
    }
}
