package com.penfix;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** UI 编辑器里的“模拟运行”：真实尺寸预览、拖动、贴顶收胶囊、点胶囊恢复原大小和原位置。 */
public class DesignSimulationActivity extends Activity {

    public static final String EXTRA_DESIGN = "design_json";
    private static final long EDGE_IDLE_MS = 1800;
    private static final int COMPACT_H_DP = 46;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Runnable dockTask = new Runnable() {
        @Override
        public void run() {
            if (!docked && nearTop()) dock();
        }
    };

    private FrameLayout stage;
    private ImageView preview;
    private FrameLayout pill;
    private RgbBorderView pillRgb;
    private int dw, dh, compactW, compactH;
    private float downRawX, downRawY, startX, startY, restoreX, restoreY;
    private boolean moved, docked;
    private int slop;
    private ValueAnimator dockMove, dockSize;
    private boolean cancelingDock;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        String json = getIntent() == null ? null : getIntent().getStringExtra(EXTRA_DESIGN);
        if (!parse(json)) {
            finish();
            return;
        }
        slop = ViewConfiguration.get(this).getScaledTouchSlop();
        buildUi();
    }

    private boolean parse(String json) {
        if (json == null || json.length() == 0) return false;
        try {
            JSONObject o = new JSONObject(json);
            dw = Math.max(120, o.optInt("w", 240));
            dh = Math.max(80, o.optInt("h", 188));
            compactW = Math.max(dp(180), Math.min(dp(320), dp(dw)));
            compactH = dp(COMPACT_H_DP);
            JSONArray a = o.optJSONArray("nodes");
            final List<DesignNode> nodes = new ArrayList<>();
            for (int i = 0; a != null && i < a.length(); i++) {
                nodes.add(DesignNode.fromJson(a.getJSONObject(i)));
            }
            if (nodes.isEmpty()) return false;
            DesignCanvas render = new DesignCanvas(this);
            render.setDesign(dw, dh);
            render.setNodes(nodes);
            Bitmap bmp = render.exportTransparent(2f);
            stage = new FrameLayout(this);
            stage.setBackgroundColor(0xFF0B0F14);

            preview = new ImageView(this);
            preview.setScaleType(ImageView.ScaleType.FIT_XY);
            preview.setClickable(true);
            preview.setFocusable(true);
            preview.setImageBitmap(bmp);
            FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(dp(dw), dp(dh));
            stage.addView(preview, plp);
            bindDrag();
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF0B0F14);

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(dp(8), dp(6), dp(12), dp(4));
        root.addView(top, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView back = new TextView(this);
        back.setText("‹");
        back.setTextSize(28);
        back.setTextColor(0xFFF2F5F8);
        back.setGravity(Gravity.CENTER);
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        top.addView(back, new LinearLayout.LayoutParams(dp(40), dp(40)));

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        top.addView(titles, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        TextView title = new TextView(this);
        title.setText("模拟运行");
        title.setTextSize(17);
        title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        title.setTextColor(0xFFF2F5F8);
        titles.addView(title);

        TextView hint = new TextView(this);
        hint.setText("拖动窗口到顶部，停 1.8 秒收成胶囊；点胶囊恢复原大小和原位置");
        hint.setTextSize(9.5f);
        hint.setTextColor(0xFF8A96A3);
        titles.addView(hint);

        TextView reset = new TextView(this);
        reset.setText("复位");
        reset.setTextSize(11);
        reset.setTextColor(Theme.contrast(Theme.accent(this)));
        reset.setGravity(Gravity.CENTER);
        reset.setBackground(new SquircleDrawable(Theme.accent(this), 0, 0, dp(11)));
        reset.setPadding(dp(12), 0, dp(12), 0);
        reset.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                resetPreview();
            }
        });
        top.addView(reset, new LinearLayout.LayoutParams(dp(54), dp(32)));

        root.addView(stage, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);

        buildPill();
        stage.post(new Runnable() {
            @Override
            public void run() {
                restoreX = (stage.getWidth() - dp(dw)) / 2f;
                restoreY = dp(110);
                preview.setX(restoreX);
                preview.setY(restoreY);
            }
        });
    }

    private void bindDrag() {
        preview.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        ui.removeCallbacks(dockTask);
                        preview.animate().cancel();
                        downRawX = e.getRawX();
                        downRawY = e.getRawY();
                        startX = preview.getX();
                        startY = preview.getY();
                        moved = false;
                        return true;
                    case MotionEvent.ACTION_MOVE: {
                        float dx = e.getRawX() - downRawX;
                        float dy = e.getRawY() - downRawY;
                        if (!moved && (Math.abs(dx) > slop || Math.abs(dy) > slop)) moved = true;
                        if (moved) {
                            float maxX = Math.max(0, stage.getWidth() - preview.getWidth());
                            float maxY = Math.max(0, stage.getHeight() - preview.getHeight());
                            preview.setX(clamp(startX + dx, 0, maxX));
                            preview.setY(clamp(startY + dy, 0, maxY));
                            // 不依赖“松手”：停在顶边且 1.8 秒没有新的位移就吸。
                            ui.removeCallbacks(dockTask);
                            if (nearTop()) ui.postDelayed(dockTask, EDGE_IDLE_MS);
                        }
                        return true;
                    }
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        if (moved && nearTop()) {
                            ui.removeCallbacks(dockTask);
                            ui.postDelayed(dockTask, EDGE_IDLE_MS);
                        }
                        return true;
                }
                return false;
            }
        });
    }

    private boolean nearTop() {
        return preview != null && preview.getY() <= dp(24);
    }

    private void dock() {
        if (docked || preview == null || stage == null) return;
        docked = true;
        restoreX = preview.getX();
        restoreY = preview.getY();
        float targetX = Math.max(0, (stage.getWidth() - compactW) / 2f);
        float targetY = dp(2);
        preview.setPivotX(0f);
        preview.setPivotY(0f);
        final float sx = preview.getX();
        final float sy = preview.getY();
        final float sScaleX = preview.getScaleX();
        final float sScaleY = preview.getScaleY();
        final float eScaleX = compactW / (float) Math.max(1, preview.getWidth());
        final float eScaleY = compactH / (float) Math.max(1, preview.getHeight());

        dockMove = ValueAnimator.ofFloat(0f, 1f);
        dockMove.setDuration(160);
        dockMove.setInterpolator(Anim.EASE);
        dockMove.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator a) {
                float t = (Float) a.getAnimatedValue();
                preview.setX(sx + (targetX - sx) * t);
                preview.setY(sy + (targetY - sy) * t);
            }
        });
        dockMove.start();

        dockSize = ValueAnimator.ofFloat(0f, 1f);
        dockSize.setDuration(240);
        dockSize.setInterpolator(Anim.EASE);
        dockSize.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator a) {
                float t = (Float) a.getAnimatedValue();
                preview.setScaleX(sScaleX + (eScaleX - sScaleX) * t);
                preview.setScaleY(sScaleY + (eScaleY - sScaleY) * t);
                preview.setAlpha(1f - t);
            }
        });
        dockSize.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator a) {
                if (cancelingDock) return;
                preview.setVisibility(View.GONE);
                showPill(targetX);
            }
        });
        dockSize.start();
    }

    private void showPill(float targetX) {
        if (pill == null) return;
        pill.setVisibility(View.VISIBLE);
        pill.setX(targetX);
        pill.setY(dp(2));
        pill.setAlpha(0f);
        pill.setScaleX(0.9f);
        pill.setScaleY(0.9f);
        pill.animate().alpha(1f).scaleX(1f).scaleY(1f)
                .setDuration(240).setInterpolator(Anim.EASE).start();
        if (pillRgb != null) {
            pillRgb.animate().alpha(1f).setDuration(240).setInterpolator(Anim.EASE).start();
        }
    }

    private void restorePreview() {
        if (!docked || preview == null) return;
        docked = false;
        ui.removeCallbacks(dockTask);
        cancelDockAnim();
        if (pill != null) pill.setVisibility(View.GONE);
        preview.setVisibility(View.VISIBLE);
        // 从屏幕中线展开，不再回到吸附前的 x/y。
        preview.setX((stage.getWidth() - dp(dw)) / 2f);
        preview.setY(dp(2));
        preview.setScaleX(compactW / (float) Math.max(1, dp(dw)));
        preview.setScaleY(compactH / (float) Math.max(1, dp(dh)));
        preview.setAlpha(0f);
        preview.animate().scaleX(1f).scaleY(1f).alpha(1f)
                .setDuration(260).setInterpolator(Anim.EASE).start();
    }

    private void resetPreview() {
        ui.removeCallbacks(dockTask);
        cancelDockAnim();
        docked = false;
        if (pill != null) pill.setVisibility(View.GONE);
        if (preview != null) {
            preview.animate().cancel();
            preview.setVisibility(View.VISIBLE);
            preview.setScaleX(1f);
            preview.setScaleY(1f);
            preview.setAlpha(1f);
            preview.setX((stage.getWidth() - dp(dw)) / 2f);
            preview.setY(dp(110));
            restoreX = preview.getX();
            restoreY = preview.getY();
        }
    }

    private void buildPill() {
        final int accent = Theme.accent(this);
        int edge = (0xCC000000) | (accent & 0x00FFFFFF);
        int fill = accent;
        pill = new FrameLayout(this);
        int radius = Math.max(dp(16), compactH / 2);
        pill.setBackground(new SquircleDrawable(0x00000000, edge, dp(1), radius));
        pill.setClickable(true);
        pill.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                restorePreview();
            }
        });

        SharedPreferences sp = getSharedPreferences(FloatingService.PREFS, MODE_PRIVATE);
        boolean rgbOn = sp.getBoolean(FloatingService.P_RGB_ON, true);
        int rgbW = Math.max(1, Math.min(2, sp.getInt(FloatingService.P_RGB_W, 3)));
        float rgbSpeed = Math.max(10, Math.min(200,
                sp.getInt(FloatingService.P_RGB_SPEED, 60))) / 60f;
        pillRgb = new RgbBorderView(this);
        pillRgb.configure(Math.round(compactH / 2f / getResources().getDisplayMetrics().density),
                rgbW, rgbSpeed, rgbOn);
        pillRgb.setAlpha(0f);
        pill.addView(pillRgb, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(6), 0, dp(5), 0);
        pill.addView(row, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        TextView badge = new TextView(this);
        badge.setText("音乐");
        badge.setTextSize(9);
        badge.setGravity(Gravity.CENTER);
        badge.setIncludeFontPadding(false);
        badge.setTextColor(Theme.contrast(fill));
        badge.setBackground(new SquircleDrawable(fill, edge, dp(1), dp(14)));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(dp(34), dp(28));
        blp.rightMargin = dp(7);
        row.addView(badge, blp);

        LinearLayout mid = new LinearLayout(this);
        mid.setOrientation(LinearLayout.VERTICAL);
        mid.setGravity(Gravity.CENTER_VERTICAL);
        mid.setPadding(0, 0, dp(6), 0);
        row.addView(mid, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));

        TextView title = new TextView(this);
        title.setText("当前歌曲");
        title.setTextSize(14);
        title.setTextColor(0xFFF472B6);
        title.setIncludeFontPadding(false);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.MARQUEE);
        title.setMarqueeRepeatLimit(-1);
        title.setSelected(true);
        mid.addView(title, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(20)));

        FrameLayout progressRow = new FrameLayout(this);
        mid.addView(progressRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(14)));

        ProgressBar progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(1000);
        progress.setProgress(420);
        progress.setProgressDrawable(getResources().getDrawable(R.drawable.dock_progress));
        progress.setProgressTintList(ColorStateList.valueOf(accent));
        FrameLayout.LayoutParams plp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(4), Gravity.CENTER_VERTICAL);
        plp.rightMargin = dp(64);
        progressRow.addView(progress, plp);

        TextView time = new TextView(this);
        time.setText("00:00 / 99:99");
        time.setTextSize(8);
        time.setTextColor(0xCCFFFFFF);
        time.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        time.setIncludeFontPadding(false);
        progressRow.addView(time, new FrameLayout.LayoutParams(dp(64),
                ViewGroup.LayoutParams.MATCH_PARENT, Gravity.END));

        TextView tilde = new TextView(this);
        tilde.setText("~");
        tilde.setTextSize(16);
        tilde.setGravity(Gravity.CENTER);
        tilde.setIncludeFontPadding(false);
        tilde.setTextColor(Theme.contrast(fill));
        tilde.setBackground(new SquircleDrawable(fill, edge, dp(1), dp(16)));
        tilde.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                restorePreview();
            }
        });
        row.addView(tilde, new LinearLayout.LayoutParams(dp(44), dp(32)));

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(compactW, compactH);
        lp.topMargin = 0;
        lp.gravity = Gravity.TOP | Gravity.START;
        stage.addView(pill, lp);
        pill.setVisibility(View.GONE);
    }

    private void cancelDockAnim() {
        cancelingDock = true;
        if (dockMove != null) dockMove.cancel();
        if (dockSize != null) dockSize.cancel();
        dockMove = null;
        dockSize = null;
        cancelingDock = false;
    }

    @Override
    protected void onDestroy() {
        ui.removeCallbacksAndMessages(null);
        cancelDockAnim();
        super.onDestroy();
    }

    private float clamp(float v, float lo, float hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
