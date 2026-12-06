package com.penfix;

import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import java.util.ArrayList;
import java.util.List;

/**
 * 平板「左右双页」。
 *
 * 功能页原本是一竖列卡片，在平板上横向拉得太宽。这里把这一列按高度均分到左页 / 右页，
 * 阅读顺序仍是「先左页、后右页」。左页放前 k 张，右页放剩下的，k 取两侧高度差最小的切点。
 *
 * 约束：
 *  - 只接管「ScrollView > 单个竖向 LinearLayout」这种结构，其余原样不动；
 *  - 卡片只是换父容器，id 不变，各 Section 的 findViewById / 内部 box 操作不受影响；
 *  - 面板宽度不足 600dp（平板竖屏）时退回单页；
 *  - 卡片高度会变（模块列表刷新、键映射增删行），所以列高变化时重新均分。
 */
final class BookPages {

    private static final int MIN_TWO_PAGE_DP = 600;

    private final ScrollView panel;
    private final List<View> items = new ArrayList<View>();
    private final LinearLayout row;
    private final LinearLayout left;
    private final LinearLayout right;
    private final float density;
    private final int gutter;
    /** 原来那一列的内边距，拆列后左页拿 start、右页拿 end，上下两边各自保留。 */
    private final int padStart, padEnd, padTop, padBottom;
    /** 原第一张卡片的 layout_marginTop，右页第一张对齐它。 */
    private int firstTop = 0;
    /** 每张卡片在原单列里的 layout_marginTop，退回单页时原样还原。 */
    private final int[] topMargins;

    private int split = -1;
    private boolean twoPages = true;
    private int lastWidth = -1;
    private boolean posted;

    private BookPages(ScrollView panel, LinearLayout src) {
        this.panel = panel;
        density = panel.getResources().getDisplayMetrics().density;
        gutter = dp(16);
        padStart = src.getPaddingStart();
        padEnd = src.getPaddingEnd();
        padTop = src.getPaddingTop();
        padBottom = src.getPaddingBottom();

        for (int i = 0; i < src.getChildCount(); i++) items.add(src.getChildAt(i));
        topMargins = new int[items.size()];
        for (int i = 0; i < items.size(); i++) {
            ViewGroup.LayoutParams lpi = items.get(i).getLayoutParams();
            if (lpi instanceof LinearLayout.LayoutParams) {
                topMargins[i] = ((LinearLayout.LayoutParams) lpi).topMargin;
            }
        }
        firstTop = items.isEmpty() ? 0 : topMargins[0];
        for (View v : items) src.removeView(v);
        panel.removeView(src);

        left = column();
        right = column();
        // 动态创建的双页容器没有 XML 背景；整页显式铺当前主题的窗口渐变，
        // 否则某些 ROM 的默认底色会透出黑色，日间模式也不跟着变。
        panel.setBackground(Theme.pageBackground(panel.getContext()));
        row = new LinearLayout(panel.getContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setBackgroundColor(0x00000000);
        left.setBackgroundColor(0x00000000);
        right.setBackgroundColor(0x00000000);
        row.addView(left, columnLp());
        row.addView(right, columnLp());
        panel.addView(row, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        View.OnLayoutChangeListener cols = new View.OnLayoutChangeListener() {
            @Override
            public void onLayoutChange(View v, int l, int t, int r, int b,
                                       int ol, int ot, int or, int ob) {
                if (b != ob || r != or) postRebalance();
            }
        };
        left.addOnLayoutChangeListener(cols);
        right.addOnLayoutChangeListener(cols);
        // Activity 声明了 configChanges，旋转/分屏不会重建，靠宽度变化重新分页。
        panel.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override
            public void onLayoutChange(View v, int l, int t, int r, int b,
                                       int ol, int ot, int or, int ob) {
                if (r - l != lastWidth) postRebalance();
            }
        });
        postRebalance();
    }

    /** 平板（sw600dp 及以上）把功能页拆成左右双页；结构不符或手机布局时什么都不做。 */
    static void apply(View panelView) {
        if (panelView == null) return;
        if (panelView.getContext().getResources().getConfiguration().smallestScreenWidthDp < 600) return;
        if (panelView.getTag() instanceof BookPages) return;
        if (!(panelView instanceof ScrollView)) return;
        ScrollView sv = (ScrollView) panelView;
        if (sv.getChildCount() != 1) return;
        View only = sv.getChildAt(0);
        if (!(only instanceof LinearLayout)) return;
        LinearLayout src = (LinearLayout) only;
        if (src.getOrientation() != LinearLayout.VERTICAL) return;
        panelView.setTag(new BookPages(sv, src));
    }

    void postRebalance() {
        if (posted || panel.getWidth() == 0) return;
        posted = true;
        panel.post(new Runnable() {
            @Override
            public void run() {
                rebalance();
            }
        });
    }

    private LinearLayout column() {
        LinearLayout c = new LinearLayout(panel.getContext());
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(padStart, padTop, padEnd, padBottom);
        return c;
    }

    private LinearLayout.LayoutParams columnLp() {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    }

    private void rebalance() {
        posted = false;
        final int w = panel.getWidth();
        if (w <= 0 || items.isEmpty()) return;
        lastWidth = w;
        final boolean wide = w >= dp(MIN_TWO_PAGE_DP);

        if (!wide) {
            setPaddings(padEnd, padStart);
            place(items.size(), false);
            return;
        }
        setPaddings(gutter / 2, gutter / 2);

        // 量高度：按较窄一列的内容宽度量，保证两种落位下都放得下。
        int colW = (w - gutter) / 2;
        int contentW = Math.max(1, Math.min(colW - padStart - gutter / 2, colW - padEnd - gutter / 2));
        int ws = View.MeasureSpec.makeMeasureSpec(contentW, View.MeasureSpec.EXACTLY);
        int hs = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED);
        int n = items.size();
        int[] h = new int[n];
        int total = 0;
        for (int i = 0; i < n; i++) {
            View v = items.get(i);
            h[i] = 0;
            if (v.getVisibility() == View.GONE) continue;
            try {
                v.measure(ws, hs);
                h[i] = Math.max(0, v.getMeasuredHeight());
            } catch (Throwable ignored) {
            }
            ViewGroup.LayoutParams lp = v.getLayoutParams();
            if (lp instanceof LinearLayout.LayoutParams) {
                h[i] += ((LinearLayout.LayoutParams) lp).topMargin + ((LinearLayout.LayoutParams) lp).bottomMargin;
            }
            total += h[i];
        }

        // 切点：左页累计高度最接近一半的位置。
        int best = n, bestDiff = Integer.MAX_VALUE, acc = 0;
        for (int k = 0; k <= n; k++) {
            int diff = Math.abs(2 * acc - total);
            if (diff < bestDiff) {
                bestDiff = diff;
                best = k;
            }
            if (k < n) acc += h[k];
        }
        place(best, true);
    }

    /** @param leftEnd 左页右内边距，@param rightStart 右页左内边距（合起来就是书脊间距）。 */
    private void setPaddings(int leftEnd, int rightStart) {
        left.setPadding(padStart, padTop, leftEnd, padBottom);
        right.setPadding(rightStart, padTop, padEnd, padBottom);
    }

    private void place(int k, boolean two) {
        if (k == split && two == twoPages) return;
        split = k;
        twoPages = two;
        left.removeAllViews();
        right.removeAllViews();
        int n = items.size();
        for (int i = 0; i < n; i++) {
            View v = items.get(i);
            LinearLayout col = i < k ? left : right;
            ViewGroup.LayoutParams raw = v.getLayoutParams();
            LinearLayout.LayoutParams lp = raw instanceof LinearLayout.LayoutParams
                    ? (LinearLayout.LayoutParams) raw : new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            // 右页第一张与左页第一张顶端对齐，不带上它在原单列里相对上一张的间距。
            if (two && i == k && i > 0) {
                // 右页第一张用副本，不覆盖原间距，退回单页时直接复用原对象。
                lp = new LinearLayout.LayoutParams(lp);
                lp.topMargin = firstTop;
            }
            col.addView(v, lp);
        }
        right.setVisibility(two ? View.VISIBLE : View.GONE);
        // 卡片是在 Theme.apply 之后由队列延迟挂进双页的；这里补刷一次主题，
        // 否则卡片背景和文字会停留在 XML 里的夜间色，日间模式下整片发暗。
        Theme.applyTo(row);
    }

    private int dp(float v) {
        return Math.round(v * density);
    }
}
