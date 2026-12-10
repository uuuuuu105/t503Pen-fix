package com.dshgo.uikit.demo;

import android.app.Activity;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.dshgo.uikit.core.Fonts;
import com.dshgo.uikit.core.Palette;
import com.dshgo.uikit.core.Theme;
import com.dshgo.uikit.core.Tokens;
import com.dshgo.uikit.core.Ui;
import com.dshgo.uikit.glass.GlassHost;
import com.dshgo.uikit.glass.GlassView;
import com.dshgo.uikit.overlay.IslandView;
import com.dshgo.uikit.overlay.LightRingView;
import com.dshgo.uikit.overlay.OverlayBar;
import com.dshgo.uikit.panel.SideNav;
import com.dshgo.uikit.panel.SidePanel;
import com.dshgo.uikit.transition.Stagger;
import com.dshgo.uikit.widget.CardGroup;
import com.dshgo.uikit.widget.HueBar;
import com.dshgo.uikit.widget.IconStyleTile;
import com.dshgo.uikit.widget.ListTile;
import com.dshgo.uikit.widget.PageHeader;
import com.dshgo.uikit.widget.PaletteRow;
import com.dshgo.uikit.widget.SwatchDots;
import com.dshgo.uikit.widget.ThemePreview;
import com.dshgo.uikit.widget.ThemeRow;
import com.dshgo.uikit.widget.StretchScrollView;
import com.dshgo.uikit.widget.PillTabs;
import com.dshgo.uikit.widget.PlayGrid;
import com.dshgo.uikit.widget.InfoBar;
import com.dshgo.uikit.sheet.DBottomBar;
import com.dshgo.uikit.sheet.DDialog;
import com.dshgo.uikit.sheet.DSheet;
import com.dshgo.uikit.shape.SquircleDrawable;
import com.dshgo.uikit.widget.DButton;
import com.dshgo.uikit.widget.DInput;
import com.dshgo.uikit.widget.DSlider;
import com.dshgo.uikit.widget.DSwitch;
import com.dshgo.uikit.widget.EmptyStateCard;
import com.dshgo.uikit.widget.HoldButton;
import com.dshgo.uikit.widget.ListRow;
import com.dshgo.uikit.widget.QuickChip;
import com.dshgo.uikit.widget.SectionHeader;
import com.dshgo.uikit.widget.SegmentedControl;
import com.dshgo.uikit.widget.SettingRow;
import com.dshgo.uikit.widget.StatusPill;
import com.dshgo.uikit.widget.TileGrid;

/** 组件画廊：竖向三段（头 / 内容 / 底栏），不玩花活，先保证能看见。 */
public class GalleryActivity extends Activity {

    private GlassHost host;
    private View backdrop;
    private LinearLayout root;
    private FrameLayout pageHost;
    private SegmentedControl tabs;
    private SidePanel panels;
    private TextView probe;
    private TextView headerTitle;
    private TextView headerSub;
    private int page = -1;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        try {
            Theme.init(this);
            Tokens t = Theme.t();

            root = new LinearLayout(this);
            root.setOrientation(LinearLayout.VERTICAL);
            root.setBackgroundColor(t.bg);

            backdrop = new BlobBackdrop(this);
            host = GlassHost.attach(this, backdrop);

            root.addView(header(t), new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            pageHost = new FrameLayout(this);
            root.addView(pageHost, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

            tabs = new SegmentedControl(this);
            tabs.setTextSizeSp(12);
            tabs.setItems("控件", "容器", "悬浮", "外观", "侧边", "社区", "主题");
            tabs.setOnSegmentChangeListener(new SegmentedControl.OnSegmentChangeListener() {
                @Override
                public void onSegmentChanged(SegmentedControl v, int index, boolean byUser) {
                    if (byUser) show(index);
                }
            });
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tlp.leftMargin = Ui.dp(this, 18);
            tlp.rightMargin = Ui.dp(this, 18);
            tlp.bottomMargin = Ui.dp(this, 10);
            root.addView(tabs, tlp);

            setContentView(root);
            panels = SidePanel.create(this);
            windowColors();
            show(0);
            probeSize();
        } catch (Throwable e) {
            TextView tv = new TextView(this);
            tv.setText("启动失败：\n" + android.util.Log.getStackTraceString(e));
            tv.setTextColor(0xFFFF6B6B);
            tv.setTextSize(11);
            tv.setPadding(30, 120, 30, 30);
            setContentView(tv);
        }
    }

    private View header(Tokens t) {
        LinearLayout h = new LinearLayout(this);
        h.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(this, 20);
        h.setPadding(p, Ui.dp(this, 12), p, Ui.dp(this, 10));

        TextView title = new TextView(this);
        headerTitle = title;
        title.setText("dshgo-kit");
        title.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(this, 23));
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        title.setTextColor(t.text);
        h.addView(title);

        TextView sub = new TextView(this);
        headerSub = sub;
        sub.setText("DSH-GO UI KIT · v" + version());
        sub.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(this, 10));
        sub.setLetterSpacing(0.16f);
        sub.setTypeface(Fonts.mono(this));
        sub.setTextColor(t.text3);
        sub.setPadding(0, Ui.dp(this, 5), 0, 0);
        h.addView(sub);

        probe = new TextView(this);
        probe.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(this, 10));
        probe.setTypeface(Fonts.mono(this));
        probe.setTextColor(t.text3);
        probe.setPadding(0, Ui.dp(this, 6), 0, 0);
        probe.setText("…");
        h.addView(probe);
        return h;
    }

    private String version() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Throwable e) {
            return "?";
        }
    }

    private void probeSize() {
        root.post(new Runnable() {
            @Override
            public void run() {
                probe.setText("root " + root.getWidth() + "×" + root.getHeight()
                        + " · page " + pageHost.getWidth() + "×" + pageHost.getHeight()
                        + " · glass " + (host != null && host.hasShot() ? "ok" : "wait"));
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (host != null) host.request();
    }

    @Override
    public void onConfigurationChanged(android.content.res.Configuration cfg) {
        super.onConfigurationChanged(cfg);
        Theme.onSystemUiMode(this);
        if (Theme.mode() == Theme.MODE_SYSTEM) reskin();
    }

    private void show(int index) {
        if (page == index) return;
        page = index;
        if (tabs != null) tabs.setSelectedIndex(index, true);
        pageHost.removeAllViews();
        try {
            View v;
            switch (index) {
                case 6:
                    v = pageTheme();
                    break;
                case 5:
                    v = pageCommunity();
                    break;
                case 1:
                    v = pageContainers();
                    break;
                case 2:
                    v = pageOverlay();
                    break;
                case 3:
                    v = pageAppearance();
                    break;
                case 4:
                    v = pageSide();
                    break;
                default:
                    v = pageWidgets();
            }
            pageHost.addView(v, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        } catch (Throwable e) {
            TextView tv = new TextView(this);
            tv.setText("这一页出错：\n" + android.util.Log.getStackTraceString(e));
            tv.setTextColor(0xFFFF6B6B);
            tv.setTextSize(11);
            tv.setPadding(30, 30, 30, 30);
            pageHost.addView(tv, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
    }

    private ScrollView scaffold(String title, String sub) {
        Tokens t = Theme.t();
        StretchScrollView sv = new StretchScrollView(this);
        sv.setFillViewport(true);
        sv.setBackgroundColor(0x00000000);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 18);
        col.setPadding(pad, Ui.dp(this, 6), pad, Ui.dp(this, 28));

        TextView h = new TextView(this);
        h.setText(title);
        h.setTextColor(t.text);
        h.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(this, 20));
        h.setTypeface(null, android.graphics.Typeface.BOLD);
        col.addView(h);

        TextView s = new TextView(this);
        s.setText(sub);
        s.setTextColor(t.text3);
        s.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(this, 10));
        s.setLetterSpacing(0.14f);
        s.setTypeface(Fonts.mono(this));
        s.setPadding(0, Ui.dp(this, 4), 0, 0);
        col.addView(s);

        sv.addView(col);
        sv.setTag(col);
        return sv;
    }

    private static LinearLayout col(ScrollView sv) {
        return (LinearLayout) sv.getTag();
    }

    private View pageWidgets() {
        ScrollView sv = scaffold("控件", "SEGMENT / ROW / SWITCH / SLIDER / TILE");
        LinearLayout c = col(sv);
        Tokens t = Theme.t();

        c.addView(new SectionHeader(this).withText("分段控件（拖动选择）"));
        final SegmentedControl seg = new SegmentedControl(this);
        seg.setItems("小", "标准", "大", "特大");
        seg.setSelectedIndex(1, false);
        final TextView out = small("当前：标准");
        seg.setOnSegmentChangeListener(new SegmentedControl.OnSegmentChangeListener() {
            @Override
            public void onSegmentChanged(SegmentedControl v, int index, boolean byUser) {
                out.setText("当前：" + new String[]{"小", "标准", "大", "特大"}[index]);
            }
        });
        c.addView(seg, lp(0));
        c.addView(out, lp(8));

        c.addView(new SectionHeader(this).withText("设置行"));
        final DSwitch sw = new DSwitch(this);
        final SettingRow rowSize = new SettingRow(this).setGlyph("Aa").setTitle("对话字号").setStatus("标准");
        final String[] sizes = {"小", "标准", "大", "特大"};
        final int[] sizeIdx = {1};
        rowSize.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                sizeIdx[0] = (sizeIdx[0] + 1) % sizes.length;
                rowSize.setStatus(sizes[sizeIdx[0]]);
                toast("对话字号：" + sizes[sizeIdx[0]]);
            }
        });
        final SettingRow rowGlass = new SettingRow(this).setGlyph("⌁").setTitle("玻璃模糊").setStatus("开").setChevron(true);
        rowGlass.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                boolean on = "开".contentEquals(rowGlass.getStatusText());
                rowGlass.setStatus(on ? "关" : "开");
                toast("玻璃模糊已" + (on ? "关闭" : "打开"));
            }
        });
        c.addView(rowSize, lp(4));
        c.addView(new SettingRow(this).setGlyph("☾").setTitle("跟随系统").setTrailing(sw), lp(8));
        c.addView(rowGlass, lp(8));

        c.addView(new SectionHeader(this).withText("滑块"));
        final DSlider slider = new DSlider(this);
        slider.setRange(0, 100, 1);
        slider.setValue(70);
        final TextView so = small("不透明度 70%");
        slider.setOnChangeListener(new DSlider.OnChangeListener() {
            @Override
            public void onChange(DSlider v, float value, boolean fromUser) {
                so.setText("不透明度 " + Math.round(value) + "%");
            }
        });
        c.addView(slider, lp(4));
        c.addView(so, lp(2));
        final TextView dbg = small("state");
        dbg.setTypeface(Fonts.mono(this));
        c.addView(dbg, lp(2));
        final android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());
        h.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (!dbg.isAttachedToWindow()) return;
                dbg.setText(slider.debugState());
                h.postDelayed(this, 500);
            }
        }, 500);

        c.addView(new SectionHeader(this).withText("手感调试（改的是上面那个滑块）"));
        final TextView jOut = small("果冻强度 1.0");
        final DSlider jelly = new DSlider(this);
        jelly.setRange(0f, 1.5f, 0.05f);
        jelly.setValue(1f);
        jelly.setOnChangeListener(new DSlider.OnChangeListener() {
            @Override
            public void onChange(DSlider v, float value, boolean fromUser) {
                slider.setJelly(value);
                jOut.setText("果冻强度 " + String.format(java.util.Locale.US, "%.2f", value));
            }
        });
        c.addView(jOut, lp(2));
        c.addView(jelly, lp(0));

        final TextView sOut = small("跟手软硬 520");
        final DSlider stiff = new DSlider(this);
        stiff.setRange(300f, 900f, 20f);
        stiff.setValue(520f);
        stiff.setOnChangeListener(new DSlider.OnChangeListener() {
            @Override
            public void onChange(DSlider v, float value, boolean fromUser) {
                slider.setSpring(value, 0.72f);
                sOut.setText("跟手软硬 " + Math.round(value));
            }
        });
        c.addView(sOut, lp(2));
        c.addView(stiff, lp(0));

        c.addView(new SectionHeader(this).withText("胶囊 / 按钮"));
        LinearLayout chips = new LinearLayout(this);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        for (String s : new String[]{"总结", "压缩", "翻译"}) {
            QuickChip chip = new QuickChip(this);
            chip.setText(s);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            clp.rightMargin = Ui.dp(this, 8);
            chips.addView(chip, clp);
        }
        c.addView(chips, lp(4));

        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        DButton b1 = new DButton(this);
        b1.setText("主要");
        DButton b2 = new DButton(this);
        b2.setText("次要");
        b2.setStyle(DButton.TONAL);
        DButton b3 = new DButton(this);
        b3.setText("幽灵");
        b3.setStyle(DButton.GHOST);
        btns.addView(b1, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams b2lp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        b2lp.leftMargin = Ui.dp(this, 8);
        btns.addView(b2, b2lp);
        LinearLayout.LayoutParams b3lp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        b3lp.leftMargin = Ui.dp(this, 8);
        btns.addView(b3, b3lp);
        c.addView(btns, lp(12));

        c.addView(new SectionHeader(this).withText("输入框"));
        DInput in = new DInput(this);
        in.setHint("说点什么…");
        in.setMinLines(2);
        c.addView(in, lp(4));

        c.addView(new SectionHeader(this).withText("磁贴"));
        final TileGrid tiles = new TileGrid(this);
        String[] names = {"对话", "模型", "插件", "设置", "手机", "酒馆", "子代理", "终端"};
        String[] glyphs = {"💬", "◆", "▣", "⚙", "▤", "◇", "◈", "▶"};
        for (int i = 0; i < names.length; i++) {
            tiles.add(glyphs[i], names[i], new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    toast("点了磁贴");
                }
            });
        }
        c.addView(tiles, lp(6));

        c.addView(new SectionHeader(this).withText("状态 / 长按"));
        LinearLayout pills = new LinearLayout(this);
        pills.setOrientation(LinearLayout.HORIZONTAL);
        pills.addView(new StatusPill(this).setTone(StatusPill.OK).setLabel("已连接"));
        LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        wlp.leftMargin = Ui.dp(this, 8);
        pills.addView(new StatusPill(this).setTone(StatusPill.WARN).setLabel("需设置"), wlp);
        c.addView(pills, lp(4));

        HoldButton hold = new HoldButton(this);
        hold.setText("按住 1 秒停止");
        hold.setOnHoldListener(new HoldButton.OnHoldListener() {
            @Override
            public void onHold() {
                toast("已停止");
            }
        });
        c.addView(hold, lp(10));
        return sv;
    }

    private View pageContainers() {
        ScrollView sv = scaffold("容器", "SHEET / DIALOG / LIST / EMPTY");
        LinearLayout c = col(sv);

        c.addView(new SectionHeader(this).withText("抽屉"));
        DButton sheetBtn = new DButton(this);
        sheetBtn.setText("打开底部抽屉");
        sheetBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                LinearLayout body = new LinearLayout(GalleryActivity.this);
                body.setOrientation(LinearLayout.VERTICAL);
                DInput in = new DInput(GalleryActivity.this);
                in.setHint("抽屉里的输入框");
                body.addView(in, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                DSheet s = new DSheet(GalleryActivity.this, host);
                s.setTitle("新建");
                s.content().addView(body);
                s.show();
            }
        });
        c.addView(sheetBtn, lp(4));

        c.addView(new SectionHeader(this).withText("弹窗"));
        DButton dlgBtn = new DButton(this);
        dlgBtn.setText("确认弹窗");
        dlgBtn.setStyle(DButton.TONAL);
        dlgBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                DDialog d = new DDialog(GalleryActivity.this, host);
                d.title("开启完全权限？");
                d.message("AI 执行命令、修改文件前不再询问。");
                d.action("取消", DButton.GHOST, null);
                d.action("确认开启", DButton.PRIMARY, null);
                d.show();
            }
        });
        c.addView(dlgBtn, lp(4));

        c.addView(new SectionHeader(this).withText("列表"));
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setBackground(new SquircleDrawable(this, Theme.t().surface, Tokens.R22));
        ListRow lr1 = new ListRow(this).setTitle("本机引擎").setRight("运行中").setChevron(true);
        lr1.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                toast("打开：本机引擎");
            }
        });
        ListRow lr2 = new ListRow(this).setTitle("远程主机").setRight("未连接").setChevron(true);
        lr2.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                toast("打开：远程主机");
            }
        });
        ListRow lr3 = new ListRow(this).setTitle("诊断").setSubtitle("环境、日志、导出")
                .setChevron(true).divider(false);
        lr3.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                toast("打开：诊断");
            }
        });
        list.addView(lr1);
        list.addView(lr2);
        list.addView(lr3);
        c.addView(list, lp(4));

        c.addView(new SectionHeader(this).withText("悬浮底栏"));
        DBottomBar bb = new DBottomBar(this);
        bb.addItem("首页");
        bb.addItem("对话");
        bb.addItem("设置");
        c.addView(bb, lp(4));

        c.addView(new SectionHeader(this).withText("空状态"));
        c.addView(new EmptyStateCard(this)
                .title("还没有对话")
                .hint("试试下面这些")
                .suggestion("读 TODO.md", "告诉我今天先做什么", new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        toast("已发起");
                    }
                }), lp(4));
        return sv;
    }

    private View pageOverlay() {
        ScrollView sv = scaffold("悬浮层", "ISLAND / BAR / BALL / RING");
        LinearLayout c = col(sv);

        c.addView(new SectionHeader(this).withText("灵动岛"));
        final IslandView island = new IslandView(this);
        island.setContent("正在操作", "00:12", "· 打开微信\n· 点「发送」");
        FrameLayout box = new FrameLayout(this);
        box.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 6));
        FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ilp.gravity = Gravity.CENTER_HORIZONTAL;
        box.addView(island, ilp);
        c.addView(box, lp(4));

        LinearLayout islBtns = new LinearLayout(this);
        islBtns.setOrientation(LinearLayout.HORIZONTAL);
        String[] sts = {"胶囊", "展开", "小球"};
        for (int i = 0; i < sts.length; i++) {
            final int st = i;
            DButton b = new DButton(this);
            b.setText(sts[i]);
            b.setStyle(DButton.GHOST);
            b.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    island.setState(st, true);
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.rightMargin = Ui.dp(this, 8);
            islBtns.addView(b, lp);
        }
        c.addView(islBtns, lp(8));

        c.addView(new SectionHeader(this).withText("悬浮条（三态预览）"));
        final OverlayBar bar = new OverlayBar(this);
        bar.setContent("微信", "点「发送」", "微信 · 第 3 步 · 00:12");
        bar.setSteps("· 打开微信\n· 点「发送」\n· 等待结果");
        FrameLayout barBox = new FrameLayout(this);
        barBox.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 6));
        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.gravity = Gravity.CENTER_HORIZONTAL;
        barBox.addView(bar, blp);
        c.addView(barBox, lp(4));

        LinearLayout barBtns = new LinearLayout(this);
        barBtns.setOrientation(LinearLayout.HORIZONTAL);
        String[] bsts = {"胶囊", "卡片", "小球"};
        for (int i = 0; i < bsts.length; i++) {
            final int st = i;
            DButton b = new DButton(this);
            b.setText(bsts[i]);
            b.setStyle(DButton.GHOST);
            b.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    bar.setState(st, true);
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.rightMargin = Ui.dp(this, 8);
            barBtns.addView(b, lp);
        }
        c.addView(barBtns, lp(8));

        c.addView(new SectionHeader(this).withText("屏幕亮环"));
        final LightRingView ring = new LightRingView(this);
        FrameLayout ringBox = new FrameLayout(this);
        ringBox.setBackground(new SquircleDrawable(this, Theme.t().surfaceAlt, Tokens.R22));
        ringBox.addView(ring, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 110));
        rlp.topMargin = Ui.dp(this, 6);
        c.addView(ringBox, rlp);
        DButton ringBtn = new DButton(this);
        ringBtn.setText("切换亮环");
        ringBtn.setStyle(DButton.TONAL);
        ringBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                ring.setActive(!ring.isActive());
            }
        });
        c.addView(ringBtn, lp(8));
        return sv;
    }

    private View pageCommunity() {
        Tokens t = Theme.t();
        StretchScrollView sv = new StretchScrollView(this);
        sv.setFillViewport(true);
        int top = Ui.lerpColor(t.bg, 0xFF6D5B8A, t.dark ? 0.22f : 0.10f);
        sv.setBackground(new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{top, t.bg}));
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(this, 16);
        c.setPadding(p, Ui.dp(this, 10), p, Ui.dp(this, 28));

        c.addView(darkLabel("玩法", 16, t.dark ? t.text2 : t.text3, Ui.dp(this, 4), Ui.dp(this, 12)));
        PlayGrid grid = new PlayGrid(this);
        String[][] plays = {
                {"\uD83D\uDCC4", "整理周报", "按提交记录写一份周报"},
                {"\u26A0", "读懂报错", "原因、修法和验证"},
                {"\uD83D\uDCC8", "数据做成图表", "表格、合计和一张图"},
                {"\uD83C\uDF93", "两周入门一门语言", "按天的计划和练习"},
                {"</>", "给项目写 README", "介绍、安装和用法"},
                {"\uD83D\uDCBC", "规划一次旅行", "三天行程和预算"},
        };
        for (String[] pl : plays) {
            final String name = pl[1];
            grid.add(pl[0], pl[1], pl[2], new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    toast("玩法：" + name);
                }
            });
        }
        c.addView(grid);
        grid.post(new Runnable() {
            @Override
            public void run() {
                Stagger.play(grid, 40);
            }
        });

        c.addView(darkLabel("交流群", 16, t.dark ? t.text2 : t.text3, Ui.dp(this, 22), Ui.dp(this, 12)));
        InfoBar group = new InfoBar(this)
                .setGlyph("</>", t.dark ? 0xFF2E4A3A : t.accentSoft)
                .setTitle("问题反馈")
                .setSubtitle("GitHub Issues")
                .setTrailing("\u229E");
        group.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                toast("打开 GitHub Issues");
            }
        });
        c.addView(group);

        c.addView(darkLabel("更新动态", 16, t.dark ? t.text2 : t.text3, Ui.dp(this, 22), Ui.dp(this, 12)));
        InfoBar news = new InfoBar(this)
                .setTitle("社区页上线")
                .setSubtitle("精选插件、玩法和交流群都在这里，内容会持续更新。")
                .setTrailing("10月24日");
        news.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                toast("查看更新动态");
            }
        });
        c.addView(news);

        sv.addView(c);
        return sv;
    }

    private TextView darkLabel(String s, float sizeSp, int color, int top, int bottom) {
        TextView v = new TextView(this);
        v.setText(s);
        v.setTextColor(color);
        v.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(this, sizeSp));
        v.setPadding(Ui.dp(this, 4), top, 0, bottom);
        return v;
    }

    private View pageSide() {
        Tokens t = Theme.t();
        ScrollView sv = scaffold("侧边", "SIDE NAV / SIDE PANEL / STAGGER");
        LinearLayout c = col(sv);

        c.addView(new SectionHeader(this).withText("侧边面板"));
        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        DButton left = new DButton(this);
        left.setText("左侧导航");
        left.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openLeft();
            }
        });
        DButton right = new DButton(this);
        right.setText("右侧面板");
        right.setStyle(DButton.TONAL);
        right.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openRight();
            }
        });
        btns.addView(left, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        rlp.leftMargin = Ui.dp(this, 8);
        btns.addView(right, rlp);
        c.addView(btns, lp(4));

        c.addView(new SectionHeader(this).withText(t.dark
                ? "深色卡片 · 由上到下依次浮现"
                : "浅色卡片 · 由上到下依次浮现"));
        final LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        SquircleDrawable cardBg = new SquircleDrawable(this,
                t.dark ? 0xFF14161B : t.surface, 22);
        if (!t.dark) cardBg.setStroke(1f, t.hairline);
        card.setBackground(cardBg);
        card.setClipToOutline(true);
        card.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 4));
        String[][] rows = {
                {"\uD83D\uDD27", "标准模式", "代码、文件和资料，适合大多数任务", "新对话默认"},
                {"\u25A3", "PTC 模式", "批量调用工具，再筛选、统计、汇总", null},
                {"\u25A1", "极简模式", "只用终端和读图，适合测试对比", null},
                {"\u2692", "创造模式", "让 Agent 写插件，定制 DSH 本身", null},
                {"\u2699", "伙伴", "伙伴小屋的对话：只有角色人设，没有工具", null},
        };
        for (int i = 0; i < rows.length; i++) {
            final String name = rows[i][1];
            ListTile tile = new ListTile(this)
                    .setGlyph(rows[i][0])
                    .setTitle(rows[i][1])
                    .setSubtitle(rows[i][2])
                    .setBadge(rows[i][3])
                    .setOnDark(t.dark)
                    .setChevron(true);
            tile.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    toast("选择：" + name);
                }
            });
            card.addView(tile, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        c.addView(card, lp(6));
        card.post(new Runnable() {
            @Override
            public void run() {
                Stagger.play(card, 45);
            }
        });
        return sv;
    }

    private void openLeft() {
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(Ui.dp(this, 14), Ui.dp(this, 18), Ui.dp(this, 14), Ui.dp(this, 14));
        TextView t = new TextView(this);
        t.setText("导航");
        t.setTextColor(Theme.t().text);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(this, 20));
        t.setTypeface(null, android.graphics.Typeface.BOLD);
        body.addView(t);
        TextView sub = new TextView(this);
        sub.setText("DSH-GO · NAV");
        sub.setTextColor(Theme.t().text3);
        sub.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(this, 10));
        sub.setTypeface(Fonts.mono(this));
        sub.setLetterSpacing(0.12f);
        sub.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 12));
        body.addView(sub);

        final PillTabs pills = new PillTabs(this);
        pills.setOnDark(Theme.isDark());
        pills.addItem("全部");
        pills.addItem("常用");
        pills.addItem("最近");
        pills.addItem("隐藏");
        pills.setOnSelect(new PillTabs.OnSelect() {
            @Override
            public void onSelect(int index, CharSequence label) {
                toast("切到：" + label);
            }
        });
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        plp.bottomMargin = Ui.dp(this, 10);
        body.addView(pills, plp);

        final SideNav nav = new SideNav(this);
        nav.addItem("\u25A0", "对话");
        nav.addItem("\u25C8", "模型");
        nav.addItem("\u2699", "设置");
        nav.addItem("\u25B6", "终端");
        nav.setOnItemSelected(new SideNav.OnItemSelected() {
            @Override
            public void onSelected(int index, CharSequence label) {
                toast("导航：" + label);
            }
        });
        body.addView(nav);
        panels.open(SidePanel.LEFT, body);
    }

    private void openRight() {
        Tokens th = Theme.t();
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(Ui.dp(this, 18), Ui.dp(this, 20), Ui.dp(this, 18), Ui.dp(this, 18));
        TextView t = new TextView(this);
        t.setText("详情");
        t.setTextColor(th.text);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(this, 20));
        t.setTypeface(null, android.graphics.Typeface.BOLD);
        body.addView(t);
        for (int i = 0; i < 4; i++) {
            ListTile tile = new ListTile(this)
                    .setGlyph("\u25CF")
                    .setTitle("属性 " + (i + 1))
                    .setSubtitle("从右侧滑出的面板，内容依次浮现")
                    .setOnDark(th.dark)
                    .setChevron(false);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tlp.topMargin = Ui.dp(this, 4);
            body.addView(tile, tlp);
        }
        panels.open(SidePanel.RIGHT, body);
    }

    private int packIndex = 0;
    private boolean themeStaggered = false;

    private View pageTheme() {
        Tokens t = Theme.t();
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);

        PageHeader ph = new PageHeader(this).setTitle("主题");
        ph.setOnBack(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                show(0);
            }
        });
        page.addView(ph, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        StretchScrollView sv = new StretchScrollView(this);
        sv.setFillViewport(true);
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 18);
        c.setPadding(pad, 0, pad, Ui.dp(this, 28));

        LinearLayout stack = new LinearLayout(this);
        stack.setOrientation(LinearLayout.VERTICAL);

        // ---------------- 明暗 ----------------
        stack.addView(new SectionHeader(this).withText("明暗"));
        CardGroup modes = new CardGroup(this).setDividers(false);
        LinearLayout modeRow = new LinearLayout(this);
        modeRow.setOrientation(LinearLayout.HORIZONTAL);
        int mp = Ui.dp(this, 12);
        modeRow.setPadding(mp, Ui.dp(this, 6), mp, Ui.dp(this, 2));
        for (int i = 0; i < 3; i++) {
            final int index = i;
            ThemePreview pv = new ThemePreview(this).setMode(i);
            pv.setChecked(Theme.mode() == i);
            pv.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Theme.setMode(GalleryActivity.this, index);
                    reskin();
                }
            });
            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) plp.leftMargin = Ui.dp(this, 8);
            modeRow.addView(pv, plp);
        }
        modes.addPlain(modeRow);
        stack.addView(modes, lp(2));

        // ---------------- 配色 ----------------
        stack.addView(new SectionHeader(this).withText("配色"));
        CardGroup palette = new CardGroup(this).setDividers(false);

        LinearLayout paletteWrap = new LinearLayout(this);
        paletteWrap.setOrientation(LinearLayout.VERTICAL);
        paletteWrap.setPadding(0, Ui.dp(this, 14), 0, Ui.dp(this, 6));

        final PaletteRow colors = new PaletteRow(this);
        colors.setSelected(Palette.indexOf(Theme.accent()) >= 0
                ? Palette.indexOf(Theme.accent()) : Palette.ALL.length);
        colors.setOnPick(new PaletteRow.OnPick() {
            @Override
            public void onPick(int index, int color, boolean custom) {
                if (custom) {
                    toast("拖动下面的色相条调自定义配色");
                    return;
                }
                Theme.setAccent(GalleryActivity.this, color);
                reskin();
            }
        });
        paletteWrap.addView(colors, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final HueBar hue = new HueBar(this);
        float[] hsv = new float[3];
        Color.colorToHSV(Theme.accent(), hsv);
        hue.setHue(hsv[0] / 360f);
        hue.setOnHueListener(new HueBar.OnHueListener() {
            @Override
            public void onHue(float h, int color) {
                // 拖动过程中实时换色，只改内存，不写盘、不重建页面
                Theme.previewAccent(color);
                colors.setSelected(Palette.ALL.length);
            }
        });
        hue.setOnHuePicked(new HueBar.OnHueListener() {
            @Override
            public void onHue(float h, int color) {
                Theme.setAccent(GalleryActivity.this, color);
                // 抬手后再重建：不要在当前 HueBar 的 touch 分发里把整页摘掉
                hue.post(new Runnable() {
                    @Override
                    public void run() {
                        reskin();
                    }
                });
            }
        });
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.leftMargin = Ui.dp(this, 8);
        hlp.rightMargin = Ui.dp(this, 8);
        hlp.topMargin = Ui.dp(this, 6);
        paletteWrap.addView(hue, hlp);

        final SwatchDots swatches = new SwatchDots(this);
        int swatchIndex = -1;
        for (int i = 0; i < Palette.PASTELS.length; i++) {
            if (Palette.PASTELS[i] == Theme.accent()) {
                swatchIndex = i;
                break;
            }
        }
        swatches.setSelected(swatchIndex);
        swatches.setOnPick(new SwatchDots.OnPick() {
            @Override
            public void onPick(int index, int color) {
                Theme.setAccent(GalleryActivity.this, color);
                reskin();
            }
        });
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.leftMargin = Ui.dp(this, 26);
        slp.rightMargin = Ui.dp(this, 26);
        slp.topMargin = Ui.dp(this, 10);
        paletteWrap.addView(swatches, slp);
        palette.addPlain(paletteWrap);

        final DSwitch followWall = new DSwitch(this);
        followWall.setOnCheckedChangeListener(new DSwitch.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(DSwitch v, boolean checked) {
                toast(checked ? "配色跟随壁纸（示意）" : "配色不再跟随壁纸");
            }
        });
        SettingRow wallRow = new SettingRow(this).setTitle("跟随壁纸").setFlush(true)
                .setTrailing(followWall);
        wallRow.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                followWall.setChecked(!followWall.isChecked());
            }
        });
        palette.addRow(wallRow);
        stack.addView(palette, lp(2));

        // ---------------- 功能图标 ----------------
        stack.addView(new SectionHeader(this).withText("功能图标"));
        CardGroup icons = new CardGroup(this).setDividers(false);
        LinearLayout iconRow = new LinearLayout(this);
        iconRow.setOrientation(LinearLayout.HORIZONTAL);
        iconRow.setPadding(mp, Ui.dp(this, 6), mp, Ui.dp(this, 2));
        int[] styles = {Theme.ICON_FLAT, Theme.ICON_GEOMETRIC, Theme.ICON_GLASS};
        String[] styleNames = {"扁平双色", "极简几何", "玻璃渐变"};
        for (int i = 0; i < styles.length; i++) {
            final int style = styles[i];
            IconStyleTile tile = new IconStyleTile(this).setStyle(style)
                    .setLabel(styleNames[i]).setChecked(Theme.iconStyle() == style);
            tile.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Theme.setIconStyle(GalleryActivity.this, style);
                    reskin();
                }
            });
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) ilp.leftMargin = Ui.dp(this, 8);
            iconRow.addView(tile, ilp);
        }
        icons.addPlain(iconRow);
        stack.addView(icons, lp(2));

        // ---------------- 主题包 ----------------
        stack.addView(new SectionHeader(this).withText("主题包与创意工坊"));
        CardGroup packs = new CardGroup(this);
        String[][] packData = {
                {"◍", "晨雾玻璃（默认）", "半透明磨砂玻璃与柔和环境光晕", "0xFF232830", "0xFFB9C2CC"},
                {"▤", "纸墨书卷", "宣纸的细颗粒、朱砂印章、宋体字", "0xFF2A2020", "0xFFD9A38F"},
                {"◈", "竹韵青瓷", "一汪青瓷釉色自天光晕开，暗浮云纹", "0xFF1B2A26", "0xFF7FC0AE"},
                {"⌘", "极夜终端", "切角荧光线框、精密工程坐标网格", "0xFF0F2326", "0xFF4FD8C8"},
                {"❀", "落樱手账", "斜向樱粉柔光与点阵手账纸，带贴纸", "0xFF2A1F27", "0xFFE79ACB"},
                {"☕", "琥珀咖啡馆", "头顶一盏琥珀暖灯，浮雕燕麦卡片", "0xFF2C2418", "0xFFE2B675"},
        };
        for (int i = 0; i < packData.length; i++) {
            final int index = i;
            final String name = packData[i][1];
            ThemeRow row = new ThemeRow(this)
                    .setGlyph(packData[i][0])
                    .setIconTint((int) Long.parseLong(packData[i][3].substring(2), 16),
                            (int) Long.parseLong(packData[i][4].substring(2), 16))
                    .setTitle(packData[i][1])
                    .setSubtitle(packData[i][2])
                    .setTrailing(packIndex == i ? ThemeRow.CHECK : ThemeRow.MORE);
            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    packIndex = index;
                    toast("切换到主题包：" + name);
                    reskin();
                }
            });
            packs.addRow(row);
        }

        String[][] navData = {
                {"◐", "自定义并创建主题包", "实时预览 · 任意色号、材质、本地字体"},
                {"↓", "导入主题包 (.zip)", "导入含 theme.json、自定义字体或插画的主题"},
                {"▣", "主题创意工坊", "浏览安装社区创作者的主题，或将你的作品分享出去"},
        };
        for (String[] nav : navData) {
            final String name = nav[1];
            ThemeRow row = new ThemeRow(this)
                    .setGlyph(nav[0])
                    .setIconTint(0, 0)
                    .setTitle(nav[1])
                    .setSubtitle(nav[2])
                    .setTrailing(ThemeRow.CHEVRON);
            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    toast(name);
                }
            });
            packs.addRow(row);
        }
        stack.addView(packs, lp(2));

        c.addView(stack);
        sv.addView(c);
        page.addView(sv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        stack.post(new Runnable() {
            @Override
            public void run() {
                if (!themeStaggered) {
                    themeStaggered = true;
                    Stagger.play(stack, 40);
                }
            }
        });
        return page;
    }

    /** 换主题后原地重建当前页，不 recreate，也不跳回第一屏。 */
    private void reskin() {
        if (root == null || pageHost == null || isFinishing()) return;
        Tokens t = Theme.t();
        root.setBackgroundColor(t.bg);
        // 页头是普通 TextView，不在 Themed 表里，原地补一次色
        if (headerTitle != null) headerTitle.setTextColor(t.text);
        if (headerSub != null) headerSub.setTextColor(t.text3);
        if (probe != null) probe.setTextColor(t.text3);
        // 分段控件自己会收 notify，但补一次更稳，避免它在动画中漏刷新
        if (tabs != null) {
            tabs.applyTheme();
            tabs.invalidate();
        }
        // 背景是自绘的，主题变了要重画；玻璃宿主也要重抓一帧
        if (backdrop != null) backdrop.invalidate();
        if (host != null) host.request();
        windowColors();
        int idx = page;
        page = -1;
        show(idx < 0 ? 0 : idx);
        probeSize();
    }

    private View pageAppearance() {        ScrollView sv = scaffold("外观", "THEME / ACCENT / GLASS");
        LinearLayout c = col(sv);
        Tokens t = Theme.t();

        c.addView(new SectionHeader(this).withText("明暗"));
        DButton dark = new DButton(this);
        dark.setText(Theme.isDark() ? "切到浅色" : "切到深色");
        dark.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Theme.setMode(GalleryActivity.this,
                        Theme.isDark() ? Theme.MODE_LIGHT : Theme.MODE_DARK);
                reskin();
            }
        });
        c.addView(dark, lp(4));

        c.addView(new SectionHeader(this).withText("配色"));
        LinearLayout sw = new LinearLayout(this);
        sw.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < Palette.ALL.length; i++) {
            final int color = Palette.ALL[i];
            View dot = new View(this);
            dot.setBackground(new SquircleDrawable(this, color, 999));
            dot.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Theme.setAccent(GalleryActivity.this, color);
                    reskin();
                }
            });
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                    Ui.dp(this, 34), Ui.dp(this, 34));
            dlp.rightMargin = Ui.dp(this, 10);
            sw.addView(dot, dlp);
        }
        c.addView(sw, lp(4));

        c.addView(new SectionHeader(this).withText("玻璃"));
        GlassView glass = new GlassView(this);
        glass.setGlassHost(host);
        glass.setCornerDp(22);
        LinearLayout inner = new LinearLayout(this);
        inner.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(this, 18);
        inner.setPadding(p, p, p, p);
        TextView gt = new TextView(this);
        gt.setText("真·背景模糊");
        gt.setTextColor(t.text);
        gt.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(this, 15));
        gt.setTypeface(null, android.graphics.Typeface.BOLD);
        TextView gb = new TextView(this);
        gb.setText("抓背景层做堆叠模糊再按超椭圆裁剪；读不到背景时降级成半透明磨砂。");
        gb.setTextColor(t.text2);
        gb.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(this, 13));
        gb.setPadding(0, Ui.dp(this, 8), 0, 0);
        inner.addView(gt);
        inner.addView(gb);
        glass.addView(inner, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        c.addView(glass, lp(6));
        return sv;
    }

    private LinearLayout.LayoutParams lp(int topDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(this, topDp);
        return lp;
    }

    private TextView small(String s) {
        TextView v = new TextView(this);
        v.setText(s);
        v.setTextColor(Theme.t().text3);
        v.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.sp(this, 12));
        return v;
    }

    private void toast(String s) {
        android.widget.Toast.makeText(this, s, android.widget.Toast.LENGTH_SHORT).show();
    }

    private void windowColors() {
        Tokens t = Theme.t();
        // 状态栏/导航栏跟页面同色，避免出现一条别的颜色
        getWindow().setStatusBarColor(t.bg);
        getWindow().setNavigationBarColor(t.bg);
        getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(t.bg));
        View decor = getWindow().getDecorView();
        if (Build.VERSION.SDK_INT >= 26) {
            int flags = decor.getSystemUiVisibility();
            if (!Theme.isDark()) {
                flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            } else {
                flags &= ~(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
            }
            decor.setSystemUiVisibility(flags);
        }
    }
}
