package com.penfix;

import android.app.Activity;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.dshgo.uikit.core.Fonts;
import com.dshgo.uikit.core.Tokens;
import com.dshgo.uikit.glass.GlassHost;
import com.dshgo.uikit.sheet.DBottomBar;
import com.dshgo.uikit.sheet.DDialog;
import com.dshgo.uikit.sheet.DSheet;
import com.dshgo.uikit.core.Ui;
import com.dshgo.uikit.widget.ConfirmCard;
import com.dshgo.uikit.widget.DButton;
import com.dshgo.uikit.widget.DInput;
import com.dshgo.uikit.widget.DSlider;
import com.dshgo.uikit.widget.DSwitch;
import com.dshgo.uikit.widget.HoldButton;
import com.dshgo.uikit.widget.QuickChip;
import com.dshgo.uikit.widget.SectionHeader;
import com.dshgo.uikit.widget.SegmentedControl;
import com.dshgo.uikit.widget.SettingRow;
import com.dshgo.uikit.widget.StatusPill;
import com.dshgo.uikit.widget.TileGrid;

/**
 * dshgo-kit 试玩页：把 uikit 的控件在 PenFix 里过一遍，只做展示，不改任何业务状态。
 * 主题用的是 uikit 自己的 com.dshgo.uikit.core.Theme（跟 PenFix 的 Theme 是两套）。
 */
public class UIKitTestActivity extends Activity {

    private LinearLayout col;
    private String step = "init";

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        try {
            build();
        } catch (Throwable t) {
            crashPage(t);
        }
    }

    private void crashPage(Throwable t) {
        java.io.StringWriter sw = new java.io.StringWriter();
        t.printStackTrace(new java.io.PrintWriter(sw));
        TextView v = new TextView(this);
        v.setText("在「" + step + "」这一步崩了：\n\n" + sw.toString());
        v.setTextSize(11f);
        v.setTextColor(0xFFFF6B6B);
        v.setBackgroundColor(0xFF10141C);
        v.setPadding(24, 48, 24, 24);
        v.setTextIsSelectable(true);
        ScrollView sv = new ScrollView(this);
        sv.addView(v);
        setContentView(sv);
    }

    private void build() {
        step = "Theme.init";
        com.dshgo.uikit.core.Theme.init(this);
        Tokens t = com.dshgo.uikit.core.Theme.t();

        FrameLayout root = new FrameLayout(this);
        View backdrop = new BlobBackdrop(this);
        root.addView(backdrop, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        final GlassHost host = GlassHost.attach(this, backdrop);

        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        sv.setVerticalScrollBarEnabled(false);
        col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 18);
        col.setPadding(pad, Ui.dp(this, 16), pad, Ui.dp(this, 112));
        sv.addView(col);

        DButton back = new DButton(this);
        back.setText("返回 PenFix");
        back.setStyle(DButton.GHOST);
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        col.addView(back, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView h = new TextView(this);
        h.setText("UI Kit 试玩");
        h.setTextColor(t.text);
        h.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(this, 23));
        h.setTypeface(null, android.graphics.Typeface.BOLD);
        col.addView(h, top(10));

        TextView s = new TextView(this);
        s.setText("DSHGO KIT V0.1.0 · WIDGET GALLERY");
        s.setTextColor(t.text3);
        s.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(this, 10));
        s.setLetterSpacing(0.16f);
        s.setTypeface(Fonts.mono(this));
        col.addView(s, top(4));

        // ---------------- 分段控件 ----------------
        step = "SegmentedControl";
        col.addView(new SectionHeader(this).withText("分段控件（拖动选择）"));
        final String[] sizes = {"小", "标准", "大", "特大"};
        final SegmentedControl seg = new SegmentedControl(this);
        seg.setItems(sizes);
        seg.setSelectedIndex(1, false);
        final TextView segOut = small("当前：标准");
        seg.setOnSegmentChangeListener(new SegmentedControl.OnSegmentChangeListener() {
            @Override
            public void onSegmentChanged(SegmentedControl v, int index, boolean byUser) {
                segOut.setText("当前：" + sizes[index] + (byUser ? "（手选）" : ""));
            }
        });
        col.addView(seg, top(4));
        col.addView(segOut, top(8));

        // ---------------- 设置行 ----------------
        step = "SettingRow";
        col.addView(new SectionHeader(this).withText("设置行"));
        final DSwitch sw = new DSwitch(this);
        sw.setChecked(true);
        sw.setOnCheckedChangeListener(new DSwitch.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(DSwitch v, boolean checked) {
                toast("开关：" + checked);
            }
        });
        SettingRow r1 = new SettingRow(this).setGlyph("Aa").setTitle("画笔字号").setStatus("标准");
        SettingRow r2 = new SettingRow(this).setGlyph("☾").setTitle("跟随系统").setTrailing(sw);
        SettingRow r3 = new SettingRow(this).setGlyph("⌁").setTitle("玻璃模糊").setStatus("开").setChevron(true);
        col.addView(r1, top(4));
        col.addView(r2, top(8));
        col.addView(r3, top(8));

        // ---------------- 滑块 ----------------
        step = "DSlider";
        col.addView(new SectionHeader(this).withText("滑块"));
        final DSlider slider = new DSlider(this);
        slider.setRange(0, 100, 1);
        slider.setValue(70);
        final TextView sliderOut = small("不透明度 70%");
        slider.setOnChangeListener(new DSlider.OnChangeListener() {
            @Override
            public void onChange(DSlider v, float value, boolean fromUser) {
                sliderOut.setText("不透明度 " + Math.round(value) + "%");
            }
        });
        col.addView(slider, top(4));
        col.addView(sliderOut, top(4));

        // ---------------- 按钮 ----------------
        step = "DButton";
        col.addView(new SectionHeader(this).withText("按钮"));
        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        DButton primary = new DButton(this);
        primary.setText("主要");
        DButton tonal = new DButton(this);
        tonal.setText("次要");
        tonal.setStyle(DButton.TONAL);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        blp.rightMargin = Ui.dp(this, 8);
        btns.addView(primary, blp);
        btns.addView(tonal, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        col.addView(btns, top(10));
        DButton ghost = new DButton(this);
        ghost.setText("幽灵按钮");
        ghost.setStyle(DButton.GHOST);
        col.addView(ghost, top(8));

        // ---------------- 快捷胶囊 ----------------
        step = "QuickChip";
        col.addView(new SectionHeader(this).withText("快捷胶囊"));
        LinearLayout chips = new LinearLayout(this);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        String[] chipText = {"总结", "压缩", "翻译"};
        for (int i = 0; i < chipText.length; i++) {
            QuickChip chip = new QuickChip(this);
            chip.setText(chipText[i]);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            clp.rightMargin = Ui.dp(this, 8);
            chips.addView(chip, clp);
        }
        col.addView(chips, top(4));

        // ---------------- 状态 / 长按 ----------------
        step = "StatusPill/HoldButton";
        col.addView(new SectionHeader(this).withText("状态 / 长按"));
        LinearLayout statusRow = new LinearLayout(this);
        statusRow.setOrientation(LinearLayout.HORIZONTAL);
        StatusPill ok = new StatusPill(this).setTone(StatusPill.OK).setLabel("已连接");
        StatusPill warn = new StatusPill(this).setTone(StatusPill.WARN).setLabel("需设置");
        statusRow.addView(ok);
        LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        wlp.leftMargin = Ui.dp(this, 8);
        statusRow.addView(warn, wlp);
        col.addView(statusRow, top(4));

        HoldButton hold = new HoldButton(this);
        hold.setText("按住 1 秒停止");
        hold.setOnHoldListener(new HoldButton.OnHoldListener() {
            @Override
            public void onHold() {
                toast("已停止");
            }
        });
        col.addView(hold, top(10));

        // ---------------- 磁贴 ----------------
        step = "TileGrid";
        col.addView(new SectionHeader(this).withText("磁贴（三种风格）"));
        final TileGrid tiles = new TileGrid(this);
        String[] names = {"抬笔", "映射", "投射", "设置", "模块", "岛", "日志", "颜色"};
        String[] glyphs = {"✎", "⌨", "▣", "⚙", "▤", "◉", "≡", "◐"};
        for (int i = 0; i < names.length; i++) {
            final String n = names[i];
            tiles.add(glyphs[i], n, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    toast(n);
                }
            });
        }
        col.addView(tiles, top(6));
        LinearLayout styleRow = new LinearLayout(this);
        styleRow.setOrientation(LinearLayout.HORIZONTAL);
        final String[] styles = {"扁平", "几何", "玻璃"};
        final int[] styleVals = {TileGrid.FLAT, TileGrid.GEOMETRIC, TileGrid.GLASS};
        for (int i = 0; i < styles.length; i++) {
            final int st = styleVals[i];
            DButton styleBtn = new DButton(this);
            styleBtn.setText(styles[i]);
            styleBtn.setStyle(DButton.GHOST);
            styleBtn.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    tiles.setStyle(st);
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.rightMargin = Ui.dp(this, 8);
            styleRow.addView(styleBtn, lp);
        }
        col.addView(styleRow, top(8));

        // ---------------- 确认卡 ----------------
        step = "ConfirmCard";
        col.addView(new SectionHeader(this).withText("确认卡（30 秒倒计时）"));
        ConfirmCard cc = new ConfirmCard(this);
        cc.setMessage("允许这次把颜色写进画世界Pro？");
        cc.button("取消", ConfirmCard.CANCEL, DButton.GHOST);
        cc.button("本轮允许", ConfirmCard.ALLOW_ROUND, DButton.TONAL);
        cc.button("允许一次", ConfirmCard.ALLOW_ONCE, DButton.PRIMARY);
        cc.setListener(new ConfirmCard.Listener() {
            @Override
            public void onChoice(ConfirmCard v, int choice) {
                toast("选择：" + choice);
            }
        });
        col.addView(cc, top(4));
        cc.startCountdown(30);

        // ---------------- 容器：抽屉 / 弹窗 ----------------
        step = "DSheet/DDialog";
        col.addView(new SectionHeader(this).withText("容器"));
        LinearLayout boxRow = new LinearLayout(this);
        boxRow.setOrientation(LinearLayout.HORIZONTAL);
        DButton sheetBtn = new DButton(this);
        sheetBtn.setText("打开底部抽屉");
        sheetBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                LinearLayout body = new LinearLayout(UIKitTestActivity.this);
                body.setOrientation(LinearLayout.VERTICAL);
                DInput in = new DInput(UIKitTestActivity.this);
                in.setHint("抽屉里的输入框");
                body.addView(in, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                DButton ok = new DButton(UIKitTestActivity.this);
                ok.setText("抽屉里的按钮");
                LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                olp.topMargin = Ui.dp(UIKitTestActivity.this, 10);
                body.addView(ok, olp);
                DSheet sh = new DSheet(UIKitTestActivity.this, host);
                sh.setTitle("新建");
                sh.content().addView(body);
                sh.show();
            }
        });
        DButton dlgBtn = new DButton(this);
        dlgBtn.setText("确认弹窗");
        dlgBtn.setStyle(DButton.TONAL);
        dlgBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                DDialog d = new DDialog(UIKitTestActivity.this, host);
                d.title("开启完全权限？");
                d.message("允许 PenFix 独占输入设备，按键才会改写后重发。");
                d.action("取消", DButton.GHOST, null);
                d.action("确认开启", DButton.PRIMARY, new DDialog.OnDismiss() {
                    @Override
                    public void run() {
                        toast("已确认");
                    }
                });
                d.show();
            }
        });
        LinearLayout.LayoutParams half = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        half.rightMargin = Ui.dp(this, 8);
        boxRow.addView(sheetBtn, half);
        boxRow.addView(dlgBtn, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        col.addView(boxRow, top(10));

        // ---------------- 输入框 ----------------
        step = "DInput";
        col.addView(new SectionHeader(this).withText("输入框"));
        DInput input = new DInput(this);
        input.setHint("说点什么…");
        input.setMinLines(3);
        col.addView(input, top(4));

        DBottomBar bar = new DBottomBar(this);
        bar.addItem("控件");
        bar.addItem("容器");
        bar.addItem("悬浮");
        bar.setOnItemSelected(new DBottomBar.OnItemSelected() {
            @Override
            public void onSelected(int index) {
                toast("底栏：" + index);
            }
        });
        // 固定高度：indicator 是 MATCH_PARENT，WRAP_CONTENT 会被它撑成整屏
        FrameLayout.LayoutParams barLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 56));
        barLp.gravity = Gravity.BOTTOM;
        barLp.leftMargin = Ui.dp(this, 14);
        barLp.rightMargin = Ui.dp(this, 14);
        barLp.bottomMargin = Ui.dp(this, 16);
        root.addView(sv, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        bar.setClipToOutline(true);
        root.addView(bar, barLp);
        setContentView(root);
        sv.bringToFront();
        bar.bringToFront();
        step = "GlassHost.request";
        host.request();
    }

    private LinearLayout.LayoutParams top(int dp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(this, dp);
        return lp;
    }

    private TextView small(String s) {
        TextView v = new TextView(this);
        v.setText(s);
        v.setTextColor(com.dshgo.uikit.core.Theme.t().text3);
        v.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(this, 12));
        return v;
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }
}
