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
    private float k = 1f, ox, oy;
    /** 视图缩放（1=适配画布），pan 是相对居中位置的额外像素平移。 */
    private float zoom = 1f, panX, panY;
    private float fitK = 1f, fitOx, fitOy;
    private final float density;
    private final ScaleGestureDetector scaler;

    private int mode; // 0 无 1 移动 2 缩放
    private float downX, downY, startX, startY, startW, startH, nodeX, nodeY;
    private float resizeX, resizeY;
    private boolean moved, undoPushed, transforming;

    public DesignCanvas(Context c) {
        super(c);
        density = c.getResources().getDisplayMetrics().density;
        stroke.setStyle(Paint.Style.STROKE);
        scaler = new ScaleGestureDetector(c, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScaleBegin(ScaleGestureDetector d) {
                transforming = true;
                mode = 0;
                moved = false;
                return fitK > 0;
            }

            @Override
            public boolean onScale(ScaleGestureDetector d) {
                if (fitK <= 0) return true;
                float oldK = fitK * zoom;
                float fx = d.getFocusX();
                float fy = d.getFocusY();
                // 焦点下的设计坐标在缩放前后保持不动，同时把双指平移带进来
                float dx = (fx - (fitOx + panX)) / oldK;
                float dy = (fy - (fitOy + panY)) / oldK;
                zoom = clamp(zoom * d.getScaleFactor(), 1f, 8f);
                panX = fx - fitOx - dx * fitK * zoom;
                panY = fy - fitOy - dy * fitK * zoom;
                clampPan();
                invalidate();
                return true;
            }

            @Override
            public void onScaleEnd(ScaleGestureDetector d) {
                transforming = false;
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
        clampPan();
        k = fitK * zoom;
        ox = fitOx + panX;
        oy = fitOy + panY;

        c.save();
        c.translate(ox, oy);
        c.scale(k, k);
        drawScene(c, true);
        c.restore();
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
        p.setStyle(Paint.Style.FILL);
        p.setColor(Theme.dark(getContext()) ? 0xFF0E1319 : 0xFFFFFFFF);
        c.drawRoundRect(card, 18, 18, p);

        c.save();
        Path clip = new Path();
        clip.addRoundRect(card, 18, 18, Path.Direction.CW);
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
        c.drawRoundRect(card, 18, 18, stroke);

        if (withSelection && selected != null) drawSelection(c, selected);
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
                c.drawRoundRect(r, n.radius, n.radius, p);
                if (n.stroke > 0) {
                    stroke.setStrokeWidth(n.stroke);
                    stroke.setColor(n.color);
                    c.drawRoundRect(r, n.radius, n.radius, stroke);
                }
                if (n.text != null && n.text.length() > 0) {
                    p.setColor(n.color);
                    p.setTextSize(n.textSize);
                    p.setTypeface(n.bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
                    p.setTextAlign(Paint.Align.CENTER);
                    c.drawText(n.text, r.centerX(), ty(r.centerY()), p);
                }
                break;
            }
            case DesignNode.TEXT: {
                if (Color.alpha(n.fill) != 0) {
                    p.setColor(n.fill);
                    c.drawRoundRect(r, n.radius, n.radius, p);
                }
                drawText(c, n, r);
                break;
            }
            case DesignNode.BUTTON: {
                p.setColor(n.fill);
                c.drawRoundRect(r, Math.max(n.radius, n.h / 2f), Math.max(n.radius, n.h / 2f), p);
                if (n.stroke > 0) {
                    stroke.setStrokeWidth(n.stroke);
                    stroke.setColor(n.color);
                    c.drawRoundRect(r, Math.max(n.radius, n.h / 2f), Math.max(n.radius, n.h / 2f), stroke);
                }
                Paint.Align a = align(n.align);
                p.setTextAlign(a);
                p.setTextSize(n.textSize);
                p.setTypeface(n.bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
                p.setColor(n.color);
                float tx = a == Paint.Align.LEFT ? r.left + 12 : a == Paint.Align.RIGHT ? r.right - 12 : r.centerX();
                c.drawText(n.text == null ? "" : n.text, tx, ty(r.centerY()), p);
                break;
            }
            case DesignNode.INPUT: {
                p.setColor(Color.alpha(n.fill) == 0 ? (Theme.dark(getContext()) ? 0x22141A22 : 0x0A101820) : n.fill);
                c.drawRoundRect(r, Math.max(8, n.radius), Math.max(8, n.radius), p);
                stroke.setStrokeWidth(Math.max(1, n.stroke));
                stroke.setColor(n.color);
                c.drawRoundRect(r, Math.max(8, n.radius), Math.max(8, n.radius), stroke);
                p.setTextAlign(Paint.Align.LEFT);
                p.setTextSize(n.textSize);
                p.setColor(n.color);
                c.drawText(n.text == null ? "" : n.text, r.left + 10, ty(r.centerY()), p);
                break;
            }
            case DesignNode.TOGGLE: {
                p.setColor(n.fill);
                c.drawRoundRect(r, r.height() / 2f, r.height() / 2f, p);
                float kr = r.height() / 2f - 3;
                float kx = n.on ? r.right - kr - 3 : r.left + kr + 3;
                p.setColor(n.color);
                c.drawCircle(kx, r.centerY(), kr, p);
                break;
            }
            case DesignNode.PROGRESS: {
                p.setColor(n.fill);
                c.drawRoundRect(r, r.height() / 2f, r.height() / 2f, p);
                RectF bar = new RectF(r.left, r.top, r.left + r.width() * clamp(n.progress), r.bottom);
                p.setColor(n.color);
                c.drawRoundRect(bar, r.height() / 2f, r.height() / 2f, p);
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
                c.drawRoundRect(r, Math.max(n.radius, r.height() / 2f), Math.max(n.radius, r.height() / 2f), p);
                p.setTextAlign(Paint.Align.CENTER);
                p.setTextSize(n.textSize);
                p.setTypeface(n.bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
                p.setColor(n.color);
                c.drawText(n.text == null ? "" : n.text, r.centerX(), ty(r.centerY()), p);
                break;
            }
            case DesignNode.ICON: {
                p.setTextAlign(Paint.Align.CENTER);
                p.setTextSize(n.textSize);
                p.setTypeface(n.bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
                p.setColor(n.color);
                c.drawText(n.text == null ? "" : n.text, r.centerX(), ty(r.centerY()), p);
                break;
            }
            case DesignNode.IMAGE: {
                Bitmap b = bitmap(n.imageUri);
                c.save();
                Path cp = new Path();
                cp.addRoundRect(r, n.radius, n.radius, Path.Direction.CW);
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
        String[] lines = (n.text == null ? "" : n.text).split("\n");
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
        stroke.setStrokeWidth(1.1f);
        stroke.setColor(accent);
        stroke.setPathEffect(new DashPathEffect(new float[]{4, 3}, 0));
        RectF r = new RectF(n.x - 1, n.y - 1, n.x + n.w + 1, n.y + n.h + 1);
        c.drawRoundRect(r, n.radius + 1, n.radius + 1, stroke);
        stroke.setPathEffect(null);

        p.setStyle(Paint.Style.FILL);
        float hs = 4.6f;
        p.setColor(accent);
        c.drawCircle(n.x, n.y, hs, p);
        c.drawCircle(n.x + n.w, n.y, hs, p);
        c.drawCircle(n.x, n.y + n.h, hs, p);
        c.drawCircle(n.x + n.w, n.y + n.h, 6.4f, p);
        p.setColor(0xFFFFFFFF);
        c.drawCircle(n.x, n.y, 1.8f, p);
        c.drawCircle(n.x + n.w, n.y, 1.8f, p);
        c.drawCircle(n.x, n.y + n.h, 1.8f, p);
        c.drawCircle(n.x + n.w, n.y + n.h, 2.4f, p);
        c.restore();
    }

    // ---------------- 触摸 ----------------

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        scaler.onTouchEvent(e);

        // 双指期间不进入单指选中/拖动；等所有手指抬起后重新按下再操作。
        int action = e.getActionMasked();
        if (transforming || e.getPointerCount() > 1) {
            if (action == MotionEvent.ACTION_POINTER_DOWN
                    || action == MotionEvent.ACTION_POINTER_UP) {
                // 单指拖到一半又落下第二根手指：先提交这段位移，再清掉单指状态，
                // 否则抬起一指后残留的 mode 会让节点跳一下或丢保存。
                if (moved && (mode == 1 || mode == 2)) changed();
                mode = 0;
                moved = false;
            }
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                transforming = false;
                mode = 0;
            }
            return true;
        }

        float dx = (e.getX() - ox) / k;
        float dy = (e.getY() - oy) / k;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mode = 0;
                moved = false;
                undoPushed = false;
                if (selected != null) {
                    float[] lp = localPoint(selected, dx, dy);
                    if (near(lp[0], lp[1], selected.x + selected.w,
                            selected.y + selected.h, 16)) {
                        mode = 2;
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
                    mode = 1;
                    downX = dx;
                    downY = dy;
                    nodeX = hit.x;
                    nodeY = hit.y;
                    return true;
                }
                select(null);
                mode = 0;
                return true;

            case MotionEvent.ACTION_POINTER_DOWN:
            case MotionEvent.ACTION_POINTER_UP:
                // 第二根手指落下/抬起时，丢掉单指拖动状态，避免抬指后跳一下。
                mode = 0;
                moved = false;
                return true;

            case MotionEvent.ACTION_MOVE:
                if (mode == 0 || selected == null) return true;
                float ax = dx - downX, ay = dy - downY;
                if (!moved && Math.abs(ax) + Math.abs(ay) < 2) return true;
                if (!moved) {
                    moved = true;
                    if (!undoPushed) {
                        undoPushed = true;
                        if (listener != null) listener.onEditStart();
                    }
                }
                if (mode == 1) {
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
                if (moved) changed();
                mode = 0;
                return true;
        }
        return super.onTouchEvent(e);
    }

    private void clampPan() {
        if (getWidth() <= 0 || getHeight() <= 0 || fitK <= 0) return;
        if (zoom <= 1.001f) {
            panX = 0f;
            panY = 0f;
            return;
        }
        float maxX = Math.max(0f, (dw * fitK * zoom - getWidth()) / 2f + 18 * density);
        float maxY = Math.max(0f, (dh * fitK * zoom - getHeight()) / 2f + 18 * density);
        panX = Math.max(-maxX, Math.min(maxX, panX));
        panY = Math.max(-maxY, Math.min(maxY, panY));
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
        return Math.abs(x - px) <= r && Math.abs(y - py) <= r;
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
