package com.penfix;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.net.Uri;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.ViewConfiguration;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 设计画布：所有节点按 dp 坐标绘制，视图只负责等比缩放居中。
 * 触摸命中/拖动/右下角缩放都在设计坐标系里算，导出时用同一套 draw 逻辑。
 */
public class DesignCanvas extends View {

    public interface Listener {
        void onEditStart();

        void onChange();

        void onSelect(DesignNode n);
    }

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF card = new RectF();
    private final Map<String, Bitmap> images = new HashMap<>();

    private final List<DesignNode> nodes = new ArrayList<>();
    private DesignNode selected;
    private Listener listener;

    private int dw = 320, dh = 200;
    private boolean grid = true;
    private boolean interactive = true;
    private float k = 1f, ox, oy;
    /** 视图缩放（1=适配画布），pan 是相对居中位置的额外像素平移。 */
    private float zoom = 1f, panX, panY;
    private float fitK = 1f, fitOx, fitOy;
    private final float density;
    private final ScaleGestureDetector scaler;

    private static final int MODE_NONE = 0;
    private static final int MODE_MOVE = 1;
    private static final int MODE_RESIZE = 2;
    private static final int MODE_PAN = 3;

    private int mode;
    private float downX, downY, startW, startH, nodeX, nodeY;
    private float resizeX, resizeY;
    private float downScreenX, downScreenY, startPanX, startPanY;
    private float lastFocusX, lastFocusY;
    private boolean lastFocusValid;
    private boolean moved, undoPushed, transforming, scaleApplied;
    /** 本次双指手势的起始跨度/缩放/锚点：按总跨度算，避免逐帧累乘漂移。 */
    private float gestureStartSpan = 1f;
    private float gestureStartZoom = 1f;
    private float gestureStartDesignX, gestureStartDesignY;
    private final int touchSlop;

    public DesignCanvas(Context c) {
        super(c);
        density = c.getResources().getDisplayMetrics().density;
        touchSlop = ViewConfiguration.get(c).getScaledTouchSlop();
        stroke.setStyle(Paint.Style.STROKE);
        scaler = new ScaleGestureDetector(c, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScaleBegin(ScaleGestureDetector d) {
                transforming = true;
                mode = MODE_NONE;
                moved = false;
                if (fitK <= 0) return false;
                gestureStartSpan = Math.max(1f, d.getCurrentSpan());
                gestureStartZoom = zoom;
                float fx = d.getFocusX();
                float fy = d.getFocusY();
                float k0 = fitK * zoom;
                gestureStartDesignX = (fx - (fitOx + panX)) / k0;
                gestureStartDesignY = (fy - (fitOy + panY)) / k0;
                return true;
            }

            @Override
            public boolean onScale(ScaleGestureDetector d) {
                if (fitK <= 0 || gestureStartSpan <= 0f) return true;
                float span = d.getCurrentSpan();
                if (span <= 0f) return true;
                scaleApplied = true;
                // 用“总跨度 / 手势起始跨度”算缩放，而不是每帧乘 getScaleFactor()：
                // 后者会把手势中的微小抖动一帧帧累乘，放大到 8x 时看起来像抽搐。
                float ratio = span / gestureStartSpan;
                float z = clamp(gestureStartZoom * ratio, 1f, 8f);
                float fx = d.getFocusX();
                float fy = d.getFocusY();
                zoom = z;
                panX = fx - fitOx - gestureStartDesignX * fitK * z;
                panY = fy - fitOy - gestureStartDesignY * fitK * z;
                invalidate();
                return true;
            }

            @Override
            public void onScaleEnd(ScaleGestureDetector d) {
                transforming = false;
                lastFocusValid = false;
            }
        });
        scaler.setQuickScaleEnabled(false);
    }

    /** 复位到适配画布，双击/按钮用。 */
    public void resetView() {
        zoom = 1f;
        panX = 0f;
        panY = 0f;
        invalidate();
    }

    public float zoom() {
        return zoom;
    }

    public void setListener(Listener l) {
        listener = l;
    }

    public void setDesign(int w, int h) {
        dw = Math.max(120, w);
        dh = Math.max(80, h);
        for (DesignNode n : nodes) {
            n.w = Math.min(n.w, dw);
            n.h = Math.min(n.h, dh);
            n.x = Math.max(0, Math.min(n.x, dw - n.w));
            n.y = Math.max(0, Math.min(n.y, dh - n.h));
        }
        selected = null;
        zoom = 1f;
        panX = 0f;
        panY = 0f;
        invalidate();
    }

    public int designW() {
        return dw;
    }

    public int designH() {
        return dh;
    }

    public void setNodes(List<DesignNode> list) {
        nodes.clear();
        if (list != null) nodes.addAll(list);
        selected = null;
        zoom = 1f;
        panX = 0f;
        panY = 0f;
        invalidate();
    }

    public List<DesignNode> nodes() {
        return nodes;
    }

    public DesignNode selected() {
        return selected;
    }

    public void select(DesignNode n) {
        selected = n;
        invalidate();
        if (listener != null) listener.onSelect(n);
    }

    public void setGrid(boolean on) {
        grid = on;
        invalidate();
    }

    public boolean grid() {
        return grid;
    }

    /** 模拟/预览时可关掉编辑手势，让父容器接管拖动。 */
    public void setInteractive(boolean on) {
        interactive = on;
    }

    public void bringForward(DesignNode n) {
        int i = nodes.indexOf(n);
        if (i >= 0 && i < nodes.size() - 1) {
            nodes.remove(i);
            nodes.add(i + 1, n);
            invalidate();
            changed();
        }
    }

    public void sendBackward(DesignNode n) {
        int i = nodes.indexOf(n);
        int min = (!nodes.isEmpty() && fullBleed(nodes.get(0))) ? 1 : 0;
        if (i > min) {
            nodes.remove(i);
            nodes.add(i - 1, n);
            invalidate();
            changed();
        }
    }

    private boolean fullBleed(DesignNode n) {
        return n.w >= dw - 0.5f && n.h >= dh - 0.5f;
    }

    public void remove(DesignNode n) {
        if (nodes.remove(n)) {
            selected = null;
            invalidate();
            changed();
        }
    }

    public void add(DesignNode n) {
        nodes.add(n);
        selected = n;
        invalidate();
        changed();
        if (listener != null) listener.onSelect(n);
    }

    private void changed() {
        if (listener != null) listener.onChange();
    }

    // ---------------- 绘制 ----------------

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        float pad = 18 * density;
        float sx = (getWidth() - pad * 2) / (dw * density);
        float sy = (getHeight() - pad * 2) / (dh * density);
        float s = Math.min(sx, sy);
        if (s <= 0) return;
        s = Math.min(s, 2.6f);
        fitK = s * density;
        fitOx = (getWidth() - dw * fitK) / 2f;
        fitOy = (getHeight() - dh * fitK) / 2f;
        k = fitK * zoom;
        ox = fitOx + panX;
        oy = fitOy + panY;

        c.save();
        c.translate(ox, oy);
        c.scale(k, k);
        drawScene(c, true);
        c.restore();
    }

    /** 模拟运行用：只画卡片本体，圆角外保持透明，不铺编辑器底色。 */
    public Bitmap exportTransparent(float pxPerDp) {
        int w = Math.round(dw * pxPerDp);
        int h = Math.round(dh * pxPerDp);
        Bitmap bmp = Bitmap.createBitmap(Math.max(1, w), Math.max(1, h), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        c.scale(pxPerDp, pxPerDp);
        // 模拟运行不铺编辑器白底：设计里没有背景节点就保持透明。
        for (DesignNode n : nodes) drawNode(c, n);
        return bmp;
    }

    /** 画一张设计图；pxPerDp=2 时输出 2 倍图。 */
    public Bitmap export(float pxPerDp, float marginDp) {
        int w = Math.round((dw + marginDp * 2) * pxPerDp);
        int h = Math.round((dh + marginDp * 2) * pxPerDp);
        Bitmap bmp = Bitmap.createBitmap(Math.max(1, w), Math.max(1, h), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        int[] sw = Theme.swatch(Theme.id(getContext()), Theme.dark(getContext()));
        c.drawColor(sw[0]);
        c.translate(marginDp * pxPerDp, marginDp * pxPerDp);
        c.scale(pxPerDp, pxPerDp);
        drawScene(c, false);
        return bmp;
    }

    private void drawScene(Canvas c, boolean withSelection) {
        card.set(0, 0, dw, dh);
        Path cardPath = Squircle.path(card, 18);
        p.setStyle(Paint.Style.FILL);
        p.setColor(Theme.dark(getContext()) ? 0xFF0E1319 : 0xFFFFFFFF);
        c.drawPath(cardPath, p);

        c.save();
        Path clip = new Path();
        clip.addPath(cardPath);
        c.clipPath(clip);

        if (grid) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(0.4f);
            int accent = Theme.accent(getContext());
            p.setColor((accent & 0x00FFFFFF) | 0x1F000000);
            for (float x = 8; x < dw; x += 8) c.drawLine(x, 0, x, dh, p);
            for (float y = 8; y < dh; y += 8) c.drawLine(0, y, dw, y, p);
            p.setStyle(Paint.Style.FILL);
        }

        for (DesignNode n : nodes) drawNode(c, n);
        c.restore();

        stroke.setStrokeWidth(1);
        stroke.setColor(Theme.dark(getContext()) ? 0xFF2C3540 : 0xFFD8E0EA);
        c.drawPath(cardPath, stroke);

        if (withSelection && selected != null) drawSelection(c, selected);
    }

    private String displayText(DesignNode n) {
        if (DesignBindings.has(n.bind)) return DesignBindings.text(n.bind);
        return n.text == null ? "" : n.text;
    }

    private float displayProgress(DesignNode n) {
        if (DesignBindings.has(n.bind)) return DesignBindings.progress(n.bind);
        return n.progress;
    }

    private void drawNode(Canvas c, DesignNode n) {
        RectF r = new RectF(n.x, n.y, n.x + n.w, n.y + n.h);
        c.save();
        if (n.rotation != 0f) {
            c.rotate(n.rotation, r.centerX(), r.centerY());
        }
        switch (n.type) {
            case DesignNode.RECT: {
                p.setStyle(Paint.Style.FILL);
                p.setColor(n.fill);
                drawRound(c, r, n.radius, p);
                if (n.stroke > 0) {
                    stroke.setStrokeWidth(n.stroke);
                    stroke.setColor(n.color);
                    drawRound(c, r, n.radius, stroke);
                }
                String rectText = displayText(n);
                if (rectText.length() > 0) {
                    p.setColor(n.color);
                    p.setTextSize(n.textSize);
                    p.setTypeface(n.bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
                    p.setTextAlign(Paint.Align.CENTER);
                    c.drawText(rectText, r.centerX(), ty(r.centerY()), p);
                }
                break;
            }
            case DesignNode.TEXT: {
                if (Color.alpha(n.fill) != 0) {
                    p.setColor(n.fill);
                    drawRound(c, r, n.radius, p);
                }
                drawText(c, n, r);
                break;
            }
            case DesignNode.BUTTON: {
                p.setColor(n.fill);
                float br = Math.max(n.radius, r.height() / 2f);
                drawRound(c, r, br, p);
                if (n.stroke > 0) {
                    stroke.setStrokeWidth(n.stroke);
                    stroke.setColor(n.color);
                    drawRound(c, r, br, stroke);
                }
                Paint.Align a = align(n.align);
                p.setTextAlign(a);
                p.setTextSize(n.textSize);
                p.setTypeface(n.bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
                p.setColor(n.color);
                float tx = a == Paint.Align.LEFT ? r.left + 12 : a == Paint.Align.RIGHT ? r.right - 12 : r.centerX();
                c.drawText(displayText(n), tx, ty(r.centerY()), p);
                break;
            }
            case DesignNode.INPUT: {
                p.setColor(Color.alpha(n.fill) == 0 ? (Theme.dark(getContext()) ? 0x22141A22 : 0x0A101820) : n.fill);
                float ir = Math.max(8, n.radius);
                drawRound(c, r, ir, p);
                stroke.setStrokeWidth(Math.max(1, n.stroke));
                stroke.setColor(n.color);
                drawRound(c, r, ir, stroke);
                p.setTextAlign(Paint.Align.LEFT);
                p.setTextSize(n.textSize);
                p.setColor(n.color);
                c.drawText(displayText(n), r.left + 10, ty(r.centerY()), p);
                break;
            }
            case DesignNode.TOGGLE: {
                p.setColor(n.fill);
                drawRound(c, r, r.height() / 2f, p);
                float kr = r.height() / 2f - 3;
                float kx = n.on ? r.right - kr - 3 : r.left + kr + 3;
                p.setColor(n.color);
                c.drawCircle(kx, r.centerY(), kr, p);
                break;
            }
            case DesignNode.PROGRESS: {
                p.setColor(n.fill);
                drawRound(c, r, r.height() / 2f, p);
                RectF bar = new RectF(r.left, r.top, r.left + r.width() * clamp(displayProgress(n)), r.bottom);
                p.setColor(n.color);
                drawRound(c, bar, bar.height() / 2f, p);
                break;
            }
            case DesignNode.LINE: {
                p.setColor(n.color);
                c.drawRect(r.left, r.centerY() - Math.max(0.5f, n.h / 2f), r.right,
                        r.centerY() + Math.max(0.5f, n.h / 2f), p);
                break;
            }
            case DesignNode.CHIP: {
                p.setColor(n.fill);
                drawRound(c, r, Math.max(n.radius, r.height() / 2f), p);
                p.setTextAlign(Paint.Align.CENTER);
                p.setTextSize(n.textSize);
                p.setTypeface(n.bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
                p.setColor(n.color);
                c.drawText(displayText(n), r.centerX(), ty(r.centerY()), p);
                break;
            }
            case DesignNode.ICON: {
                p.setTextAlign(Paint.Align.CENTER);
                p.setTextSize(n.textSize);
                p.setTypeface(n.bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
                p.setColor(n.color);
                c.drawText(displayText(n), r.centerX(), ty(r.centerY()), p);
                break;
            }
            case DesignNode.IMAGE: {
                Bitmap b = bitmap(n.imageUri);
                c.save();
                Path cp = new Path();
                addRound(cp, r, n.radius);
                c.clipPath(cp);
                if (b != null) {
                    drawCenterCrop(c, b, r);
                } else {
                    p.setColor(Color.alpha(n.fill) == 0 ? 0x22101620 : n.fill);
                    c.drawRect(r, p);
                    p.setTextAlign(Paint.Align.CENTER);
                    p.setTextSize(n.textSize > 0 ? n.textSize : 10);
                    p.setColor(n.color == 0 ? 0xFF8C96A4 : n.color);
                    c.drawText(n.text == null || n.text.length() == 0 ? "图片" : n.text,
                            r.centerX(), ty(r.centerY()), p);
                }
                c.restore();
                break;
            }
            default:
                break;
        }
        c.restore();
    }

    /** 圆角/胶囊统一走超椭圆；只有正圆由 Squircle 内部退化为椭圆。 */
    private void drawRound(Canvas c, RectF r, float radius, Paint paint) {
        if (radius <= 0.01f) {
            c.drawRect(r, paint);
        } else {
            c.drawPath(Squircle.path(r, radius), paint);
        }
    }

    private void addRound(Path path, RectF r, float radius) {
        if (radius <= 0.01f) {
            path.addRect(r, Path.Direction.CW);
        } else {
            path.addPath(Squircle.path(r, radius));
        }
    }

    private float ty(float cy) {
        Paint.FontMetrics fm = p.getFontMetrics();
        return cy - (fm.ascent + fm.descent) / 2f;
    }

    private void drawText(Canvas c, DesignNode n, RectF r) {
        p.setTextSize(n.textSize);
        p.setTypeface(n.bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        p.setColor(n.color);
        Paint.Align a = align(n.align);
        p.setTextAlign(a);
        float tx = a == Paint.Align.LEFT ? r.left : a == Paint.Align.RIGHT ? r.right : r.centerX();
        String[] lines = displayText(n).split("\n");
        float lh = n.textSize * 1.35f;
        float y = r.centerY() - (lines.length - 1) * lh / 2f;
        for (String line : lines) {
            c.drawText(line, tx, ty(y), p);
            y += lh;
        }
    }

    private static Paint.Align align(int a) {
        return a == 1 ? Paint.Align.CENTER : a == 2 ? Paint.Align.RIGHT : Paint.Align.LEFT;
    }

    private void drawCenterCrop(Canvas c, Bitmap b, RectF r) {
        float s = Math.max(r.width() / b.getWidth(), r.height() / b.getHeight());
        float w = b.getWidth() * s, h = b.getHeight() * s;
        RectF dst = new RectF(r.centerX() - w / 2, r.centerY() - h / 2, r.centerX() + w / 2, r.centerY() + h / 2);
        c.drawBitmap(b, null, dst, p);
    }

    private void drawSelection(Canvas c, DesignNode n) {
        int accent = Theme.accent(getContext());
        c.save();
        if (n.rotation != 0f) {
            c.rotate(n.rotation, n.x + n.w / 2f, n.y + n.h / 2f);
        }
        // 选择框/手柄按 1/zoom 画，屏幕上的粗细和半径不随画布放大而膨胀。
        float inv = 1f / Math.max(zoom, 1f);
        stroke.setStrokeWidth(1.1f * inv);
        stroke.setColor(accent);
        stroke.setPathEffect(new DashPathEffect(new float[]{4 * inv, 3 * inv}, 0));
        RectF r = new RectF(n.x - inv, n.y - inv,
                n.x + n.w + inv, n.y + n.h + inv);
        drawRound(c, r, n.radius + inv, stroke);
        stroke.setPathEffect(null);

        p.setStyle(Paint.Style.FILL);
        float hs = 4.6f * inv;
        p.setColor(accent);
        c.drawCircle(n.x, n.y, hs, p);
        c.drawCircle(n.x + n.w, n.y, hs, p);
        c.drawCircle(n.x, n.y + n.h, hs, p);
        c.drawCircle(n.x + n.w, n.y + n.h, 6.4f * inv, p);
        p.setColor(0xFFFFFFFF);
        c.drawCircle(n.x, n.y, 1.8f * inv, p);
        c.drawCircle(n.x + n.w, n.y, 1.8f * inv, p);
        c.drawCircle(n.x, n.y + n.h, 1.8f * inv, p);
        c.drawCircle(n.x + n.w, n.y + n.h, 2.4f * inv, p);
        c.restore();
    }

    // ---------------- 触摸 ----------------

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!interactive) return false;
        int action = e.getActionMasked();
        // 必须在 ScaleGestureDetector 之前提交：onScaleBegin 会把 mode/moved 清掉，
        // 晚一步就不知道刚才单指拖过节点，最后一段位移会丢保存。
        if (action == MotionEvent.ACTION_POINTER_DOWN && e.getPointerCount() > 1
                && moved && (mode == MODE_MOVE || mode == MODE_RESIZE)) {
            changed();
            mode = MODE_NONE;
            moved = false;
        }
        scaleApplied = false;
        scaler.onTouchEvent(e);

        // 双指/多指：缩放 + 平移。ScaleGestureDetector 只在指距变化时回调，
        // 两指同步平移时它不会触发 onScale，所以这里单独用质心位移补平移。
        if (transforming || e.getPointerCount() > 1) {
            if (action == MotionEvent.ACTION_POINTER_DOWN
                    || action == MotionEvent.ACTION_POINTER_UP) {
                // 单指拖到一半又落下第二根手指的情况已在上方 scaler 之前提交。
                mode = MODE_NONE;
                moved = false;
                if (action == MotionEvent.ACTION_POINTER_DOWN) {
                    lastFocusX = focusX(e);
                    lastFocusY = focusY(e);
                    lastFocusValid = true;
                } else {
                    lastFocusValid = false;
                }
            } else if (action == MotionEvent.ACTION_MOVE && e.getPointerCount() >= 2) {
                float fx = focusX(e);
                float fy = focusY(e);
                if (!scaleApplied && lastFocusValid) {
                    panX += fx - lastFocusX;
                    panY += fy - lastFocusY;
                    invalidate();
                }
                lastFocusX = fx;
                lastFocusY = fy;
                lastFocusValid = true;
            }
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                transforming = false;
                mode = MODE_NONE;
                lastFocusValid = false;
            }
            return true;
        }

        float dx = (e.getX() - ox) / k;
        float dy = (e.getY() - oy) / k;
        switch (action) {
            case MotionEvent.ACTION_DOWN:
                mode = MODE_NONE;
                moved = false;
                undoPushed = false;
                if (selected != null) {
                    float[] lp = localPoint(selected, dx, dy);
                    if (near(lp[0], lp[1], selected.x + selected.w,
                            selected.y + selected.h, dpToDesign(12f))) {
                        mode = MODE_RESIZE;
                        downX = dx;
                        downY = dy;
                        startW = selected.w;
                        startH = selected.h;
                        resizeX = selected.x;
                        resizeY = selected.y;
                        return true;
                    }
                }
                DesignNode hit = hitTest(dx, dy);
                if (hit != null) {
                    select(hit);
                    mode = MODE_MOVE;
                    downX = dx;
                    downY = dy;
                    nodeX = hit.x;
                    nodeY = hit.y;
                    return true;
                }
                select(null);
                // 空白处单指拖 = 平移画布；不设边界，放大后可向任意方向拖。
                mode = MODE_PAN;
                downScreenX = e.getX();
                downScreenY = e.getY();
                startPanX = panX;
                startPanY = panY;
                return true;

            case MotionEvent.ACTION_POINTER_DOWN:
            case MotionEvent.ACTION_POINTER_UP:
                // 正常路径下多指事件在上面已处理；这里只兜底清状态。
                mode = MODE_NONE;
                moved = false;
                lastFocusValid = false;
                return true;

            case MotionEvent.ACTION_MOVE:
                if (mode == MODE_PAN) {
                    float sx = e.getX() - downScreenX;
                    float sy = e.getY() - downScreenY;
                    if (!moved && Math.abs(sx) + Math.abs(sy) < touchSlop) return true;
                    moved = true;
                    panX = startPanX + sx;
                    panY = startPanY + sy;
                    invalidate();
                    return true;
                }
                if (mode == MODE_NONE || selected == null) return true;
                float ax = dx - downX, ay = dy - downY;
                if (!moved && Math.abs(ax) + Math.abs(ay) < dpToDesign(4f)) return true;
                if (!moved) {
                    moved = true;
                    if (!undoPushed) {
                        undoPushed = true;
                        if (listener != null) listener.onEditStart();
                    }
                }
                if (mode == MODE_MOVE) {
                    selected.x = clamp(nodeX + ax, 0, dw - selected.w);
                    selected.y = clamp(nodeY + ay, 0, dh - selected.h);
                } else if (selected.rotation == 0f) {
                    selected.w = clamp(startW + ax, 8, dw - selected.x);
                    selected.h = clamp(startH + ay, 6, dh - selected.y);
                } else {
                    // 旋转后按节点本地轴缩放：把屏幕位移投到旋转坐标系，
                    // 并保持本地左上角在世界坐标里不动。
                    double rad = Math.toRadians(selected.rotation);
                    float cos = (float) Math.cos(rad);
                    float sin = (float) Math.sin(rad);
                    float lx = ax * cos + ay * sin;
                    float ly = -ax * sin + ay * cos;
                    float nw = clamp(startW + lx, 8, dw);
                    float nh = clamp(startH + ly, 6, dh);

                    float scx = resizeX + startW / 2f;
                    float scy = resizeY + startH / 2f;
                    float anchorX = scx + (-startW / 2f) * cos - (-startH / 2f) * sin;
                    float anchorY = scy + (-startW / 2f) * sin + (-startH / 2f) * cos;
                    float ncx = anchorX + (nw / 2f) * cos - (nh / 2f) * sin;
                    float ncy = anchorY + (nw / 2f) * sin + (nh / 2f) * cos;
                    selected.w = nw;
                    selected.h = nh;
                    selected.x = ncx - nw / 2f;
                    selected.y = ncy - nh / 2f;
                }
                invalidate();
                return true;

            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (mode != MODE_PAN && moved) changed();
                mode = MODE_NONE;
                moved = false;
                lastFocusValid = false;
                return true;
        }
        return super.onTouchEvent(e);
    }

    private static float focusX(MotionEvent e) {
        float sum = 0f;
        for (int i = 0; i < e.getPointerCount(); i++) sum += e.getX(i);
        return e.getPointerCount() == 0 ? e.getX() : sum / e.getPointerCount();
    }

    private static float focusY(MotionEvent e) {
        float sum = 0f;
        for (int i = 0; i < e.getPointerCount(); i++) sum += e.getY(i);
        return e.getPointerCount() == 0 ? e.getY() : sum / e.getPointerCount();
    }

    /** 屏幕坐标转节点本地坐标（绕中心反向旋转）。 */
    private static float[] localPoint(DesignNode n, float x, float y) {
        if (n.rotation == 0f) return new float[]{x, y};
        double rad = Math.toRadians(n.rotation);
        float cos = (float) Math.cos(rad);
        float sin = (float) Math.sin(rad);
        float cx = n.x + n.w / 2f;
        float cy = n.y + n.h / 2f;
        float dx = x - cx;
        float dy = y - cy;
        return new float[]{cx + dx * cos + dy * sin, cy - dx * sin + dy * cos};
    }

    private DesignNode hitTest(float x, float y) {
        for (int i = nodes.size() - 1; i >= 0; i--) {
            DesignNode n = nodes.get(i);
            if (fullBleed(n)) continue; // 整块背景不参与点选，避免一拖就动整张画布
            float[] lp = localPoint(n, x, y);
            if (lp[0] >= n.x && lp[0] <= n.x + n.w
                    && lp[1] >= n.y && lp[1] <= n.y + n.h) return n;
        }
        return null;
    }

    private static boolean near(float x, float y, float px, float py, float r) {
        float dx = x - px, dy = y - py;
        return dx * dx + dy * dy <= r * r;
    }

    /** 屏幕上的 dp 换算成设计坐标；缩放后触摸容差仍保持屏幕绝对值。 */
    private float dpToDesign(float dp) {
        float scale = fitK * zoom;
        return scale <= 0.0001f ? dp : dp * density / scale;
    }

    private static float clamp(float v) {
        return Math.max(0f, Math.min(1f, v));
    }

    private static float clamp(float v, float lo, float hi) {
        if (hi < lo) return lo;
        return Math.max(lo, Math.min(hi, v));
    }

    private Bitmap bitmap(String uri) {
        if (uri == null || uri.length() == 0) return null;
        if (images.containsKey(uri)) return images.get(uri);
        Bitmap b = null;
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            InputStream in = getContext().getContentResolver().openInputStream(Uri.parse(uri));
            BitmapFactory.decodeStream(in, null, o);
            if (in != null) in.close();
            int sample = 1;
            while (o.outWidth / sample > 512 || o.outHeight / sample > 512) sample *= 2;
            BitmapFactory.Options o2 = new BitmapFactory.Options();
            o2.inSampleSize = sample;
            in = getContext().getContentResolver().openInputStream(Uri.parse(uri));
            b = BitmapFactory.decodeStream(in, null, o2);
            if (in != null) in.close();
        } catch (Exception ignored) {
        }
        images.put(uri, b);
        return b;
    }
}
