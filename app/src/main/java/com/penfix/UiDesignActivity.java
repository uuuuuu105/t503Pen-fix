package com.penfix;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Date;
import java.util.Deque;
import java.util.List;
import java.util.Locale;

/**
 * 开发者模式里的模块 UI 编辑器：拖控件、套模板、导出 PNG。
 * 产物是给人看的排版图，不是可直接加载的模块；照着图写模块代码即可。
 */
public class UiDesignActivity extends Activity {

    private static final String PREFS = "penfix_ui_design";
    private static final String KEY_DRAFT = "draft";
    private static final int REQ_IMAGE = 901;
    private static final int REQ_JSON = 902;

    private DesignCanvas canvas;
    private LinearLayout propPanel;
    private LinearLayout propRow1;
    private LinearLayout propRow2;
    private TextView gridBtn;
    private TextView hintView;
    private SharedPreferencesProxy sp;

    private final Deque<String> undo = new ArrayDeque<>();
    private final Deque<String> redo = new ArrayDeque<>();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable saveTask = new Runnable() {
        @Override
        public void run() {
            saveDraft();
        }
    };
    private boolean loading;
    private DesignNode imageTarget;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        // 只从模块页的 DEV 卡片进入；Activity exported=false，不再用 prefs 二次拦截，
        // 避免启动瞬间被“离开应用清 DEV”的逻辑误杀。
        sp = new SharedPreferencesProxy(this);
        buildUi();
        loadDraft();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (canvas != null && sp != null) saveDraft();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacks(saveTask);
        super.onDestroy();
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int[] sw = Theme.swatch(Theme.id(this), Theme.dark(this));
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{sw[0], sw[1]});
        root.setBackground(bg);
        setContentView(root);
        getWindow().setStatusBarColor(sw[0]);
        getWindow().setNavigationBarColor(sw[0]);

        // 顶栏
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(dp(10), dp(8), dp(12), dp(6));
        root.addView(top, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView back = new TextView(this);
        back.setText("‹");
        back.setTextSize(28);
        back.setTextColor(Theme.text(this));
        back.setGravity(Gravity.CENTER);
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        top.addView(back, new LinearLayout.LayoutParams(dp(40), dp(44)));

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        tlp.leftMargin = dp(4);
        top.addView(titles, tlp);

        TextView title = new TextView(this);
        title.setText("模块 UI 编辑器");
        title.setTextSize(17);
        title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        title.setTextColor(Theme.text(this));
        titles.addView(title);

        TextView subtitle = new TextView(this);
        subtitle.setText("拖控件排版 · 导入/导出 JSON · 导出 PNG");
        subtitle.setTextSize(10);
        subtitle.setTextColor(Theme.sub(this));
        titles.addView(subtitle);

        TextView sizeBtn = pill("画布");
        sizeBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showSizeDialog();
            }
        });
        top.addView(sizeBtn, new LinearLayout.LayoutParams(dp(52), dp(34)));

        TextView export = new TextView(this);
        export.setText("导出");
        export.setTextSize(12);
        export.setTextColor(Theme.contrast(Theme.accent(this)));
        export.setBackground(new SquircleDrawable(Theme.accent(this), 0, 0, dp(12)));
        export.setGravity(Gravity.CENTER);
        export.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showExportDialog();
            }
        });
        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(dp(56), dp(34));
        elp.leftMargin = dp(8);
        top.addView(export, elp);

        // 操作条
        HorizontalScrollView actions = new HorizontalScrollView(this);
        actions.setHorizontalScrollBarEnabled(false);
        LinearLayout actionRow = new LinearLayout(this);
        actionRow.setOrientation(LinearLayout.HORIZONTAL);
        actionRow.setGravity(Gravity.CENTER_VERTICAL);
        actionRow.setPadding(dp(12), 0, dp(12), dp(6));
        actions.addView(actionRow, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(42)));
        root.addView(actions, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(42)));

        actionRow.addView(action("添加", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showAddDialog();
            }
        }));

        actionRow.addView(action("素材", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showAssetDialog();
            }
        }));

        actionRow.addView(action("模板", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showTemplateDialog();
            }
        }));

        actionRow.addView(action("导入", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showImportDialog();
            }
        }));

        actionRow.addView(action("撤销", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                doUndo();
            }
        }));

        actionRow.addView(action("重做", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                doRedo();
            }
        }));

        gridBtn = action("网格", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                canvas.setGrid(!canvas.grid());
                updateGridBtn();
            }
        });
        actionRow.addView(gridBtn);

        actionRow.addView(action("复位", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                canvas.resetView();
            }
        }));

        actionRow.addView(action("清空", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                confirmClear();
            }
        }));

        // 画布
        canvas = new DesignCanvas(this);
        canvas.setListener(new DesignCanvas.Listener() {
            @Override
            public void onEditStart() {
                pushUndo();
            }

            @Override
            public void onChange() {
                scheduleSave();
            }

            @Override
            public void onSelect(DesignNode n) {
                refreshProps();
            }
        });
        LinearLayout holder = new LinearLayout(this);
        holder.setOrientation(LinearLayout.VERTICAL);
        holder.setPadding(dp(6), 0, dp(6), 0);
        holder.addView(canvas, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(holder, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // 属性条
        propPanel = new LinearLayout(this);
        propPanel.setOrientation(LinearLayout.VERTICAL);
        propPanel.setPadding(dp(10), dp(4), dp(10), 0);
        propPanel.setBackground(ghostSquircle(16));
        propPanel.setVisibility(View.INVISIBLE);
        // 固定高度：选中/取消选中、开始双指缩放时属性条不能改变画布高度，
        // 否则画布会先跳一下再缩放，看起来像“抽搐”。
        root.addView(propPanel, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(84)));

        propRow1 = new LinearLayout(this);
        propRow1.setOrientation(LinearLayout.HORIZONTAL);
        propRow1.setGravity(Gravity.CENTER_VERTICAL);
        HorizontalScrollView h1 = new HorizontalScrollView(this);
        h1.setHorizontalScrollBarEnabled(false);
        h1.addView(propRow1);
        propPanel.addView(h1, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(38)));

        propRow2 = new LinearLayout(this);
        propRow2.setOrientation(LinearLayout.HORIZONTAL);
        propRow2.setGravity(Gravity.CENTER_VERTICAL);
        HorizontalScrollView h2 = new HorizontalScrollView(this);
        h2.setHorizontalScrollBarEnabled(false);
        h2.addView(propRow2);
        propPanel.addView(h2, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(38)));

        hintView = new TextView(this);
        hintView.setText("拖节点移动 · 空白处单指平移 · 双指缩放/移动");
        hintView.setTextSize(9.5f);
        hintView.setTextColor(Theme.sub(this));
        hintView.setGravity(Gravity.CENTER);
        hintView.setPadding(0, dp(2), 0, dp(7));
        root.addView(hintView, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        updateGridBtn();
    }

    private void updateGridBtn() {
        if (gridBtn != null) gridBtn.setText(canvas.grid() ? "网格 开" : "网格 关");
    }

    private TextView action(String text, View.OnClickListener l) {
        TextView t = pill(text);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(32));
        lp.rightMargin = dp(7);
        t.setLayoutParams(lp);
        t.setPadding(dp(12), 0, dp(12), 0);
        t.setOnClickListener(l);
        return t;
    }

    private TextView pill(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(11.5f);
        t.setTextColor(Theme.text(this));
        t.setGravity(Gravity.CENTER);
        t.setBackground(ghostSquircle(11));
        t.setPadding(dp(10), 0, dp(10), 0);
        return t;
    }

    private SquircleDrawable ghostSquircle(int radiusDp) {
        boolean dark = Theme.dark(this);
        return new SquircleDrawable(
                dark ? 0xFF171C23 : 0xFFEDF1F6,
                dark ? 0xFF343F4A : 0xFFD6DEE8,
                Math.max(1, dp(1)), dp(radiusDp));
    }

    // ---------------- 属性 ----------------

    private void refreshProps() {
        if (propPanel == null) return;
        DesignNode n = canvas.selected();
        propRow1.removeAllViews();
        propRow2.removeAllViews();
        if (n == null) {
            propPanel.setVisibility(View.INVISIBLE);
            hintView.setText("拖节点移动 · 空白处单指平移 · 双指缩放/移动");
            return;
        }
        propPanel.setVisibility(View.VISIBLE);
        hintView.setText(typeName(n.type) + " · " + Math.round(n.w) + "×" + Math.round(n.h)
                + " @" + Math.round(n.x) + "," + Math.round(n.y)
                + " · " + Math.round(n.rotation) + "°");

        if (n.type != DesignNode.IMAGE && n.type != DesignNode.TOGGLE && n.type != DesignNode.PROGRESS
                && n.type != DesignNode.LINE) {
            propRow1.addView(action("文字", new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    editText();
                }
            }));
        }
        if (n.type != DesignNode.IMAGE && n.type != DesignNode.LINE) {
            propRow1.addView(action("字号", new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    editNumber("字号", canvas.selected().textSize, 6, 48, new NumberPick() {
                        @Override
                        public void onPick(float v) {
                            canvas.selected().textSize = v;
                        }
                    });
                }
            }));
            propRow1.addView(action("颜色", new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    pickColor(false);
                }
            }));
        }
        if (n.type != DesignNode.TEXT && n.type != DesignNode.LINE) {
            propRow1.addView(action("填充", new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    pickColor(true);
                }
            }));
        }
        if (n.type == DesignNode.RECT || n.type == DesignNode.BUTTON || n.type == DesignNode.INPUT
                || n.type == DesignNode.CHIP || n.type == DesignNode.IMAGE) {
            propRow1.addView(action("圆角", new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    editNumber("圆角", canvas.selected().radius, 0, 150, new NumberPick() {
                        @Override
                        public void onPick(float v) {
                            canvas.selected().radius = v;
                        }
                    });
                }
            }));
        }
        if (n.type == DesignNode.RECT) {
            propRow1.addView(action("描边", new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    editNumber("描边粗细", canvas.selected().stroke, 0, 6, new NumberPick() {
                        @Override
                        public void onPick(float v) {
                            canvas.selected().stroke = v;
                        }
                    });
                }
            }));
        }
        if (n.type == DesignNode.TOGGLE) {
            propRow1.addView(action("切换状态", new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    pushUndo();
                    DesignNode s = canvas.selected();
                    s.on = !s.on;
                    canvas.invalidate();
                    scheduleSave();
                }
            }));
        }
        if (n.type == DesignNode.PROGRESS) {
            propRow1.addView(action("进度", new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    editNumber("进度 %", canvas.selected().progress * 100, 0, 100, new NumberPick() {
                        @Override
                        public void onPick(float v) {
                            canvas.selected().progress = v / 100f;
                        }
                    });
                }
            }));
        }
        if (n.type == DesignNode.IMAGE) {
            propRow1.addView(action("选图", new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    pickImage();
                }
            }));
        }

        if (n.type == DesignNode.TEXT || n.type == DesignNode.BUTTON || n.type == DesignNode.CHIP) {
            propRow2.addView(action("对齐", new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    pushUndo();
                    DesignNode s = canvas.selected();
                    s.align = (s.align + 1) % 3;
                    canvas.invalidate();
                    scheduleSave();
                }
            }));
        }
        propRow2.addView(action("旋转", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                final DesignNode s = canvas.selected();
                if (s == null) return;
                editNumber("旋转角度 0–360°", s.rotation, 0, 360, new NumberPick() {
                    @Override
                    public void onPick(float v) {
                        s.rotation = v;
                    }
                });
            }
        }));
        propRow2.addView(action("位置", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                editBounds();
            }
        }));
        propRow2.addView(action("全宽", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pushUndo();
                DesignNode s = canvas.selected();
                s.x = 12;
                s.w = canvas.designW() - 24;
                canvas.invalidate();
                scheduleSave();
            }
        }));
        propRow2.addView(action("居中", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pushUndo();
                DesignNode s = canvas.selected();
                s.x = Math.max(0, (canvas.designW() - s.w) / 2f);
                canvas.invalidate();
                scheduleSave();
            }
        }));
        propRow2.addView(action("复制", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                DesignNode s = canvas.selected();
                if (s == null) return;
                pushUndo();
                DesignNode c = s.copy();
                c.x = Math.min(canvas.designW() - c.w, c.x + 8);
                c.y = Math.min(canvas.designH() - c.h, c.y + 8);
                canvas.add(c);
                refreshProps();
            }
        }));
        propRow2.addView(action("上移", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pushUndo();
                canvas.bringForward(canvas.selected());
            }
        }));
        propRow2.addView(action("下移", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pushUndo();
                canvas.sendBackward(canvas.selected());
            }
        }));
        propRow2.addView(action("删除", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pushUndo();
                canvas.remove(canvas.selected());
                refreshProps();
                scheduleSave();
            }
        }));
    }

    /** 精确改 x,y,w,h，格式 x,y,w,h。 */
    private void editBounds() {
        final DesignNode n = canvas.selected();
        if (n == null) return;
        final EditText et = field(Math.round(n.x) + "," + Math.round(n.y) + ","
                + Math.round(n.w) + "," + Math.round(n.h));
        et.setHint("x,y,w,h");
        et.setInputType(InputType.TYPE_CLASS_TEXT);
        final AlertDialog d = dialog("位置与尺寸 x,y,w,h").setView(pad(et))
                .setPositiveButton("确定", null).setNegativeButton("取消", null).create();
        d.setOnShowListener(new android.content.DialogInterface.OnShowListener() {
            @Override
            public void onShow(android.content.DialogInterface di) {
                d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        try {
                            String[] p = et.getText().toString().split(",");
                            float x = Float.parseFloat(p[0].trim());
                            float y = Float.parseFloat(p[1].trim());
                            float w = Float.parseFloat(p[2].trim());
                            float h = Float.parseFloat(p[3].trim());
                            pushUndo();
                            n.w = Math.max(8, Math.min(canvas.designW(), w));
                            n.h = Math.max(6, Math.min(canvas.designH(), h));
                            n.x = Math.max(0, Math.min(canvas.designW() - n.w, x));
                            n.y = Math.max(0, Math.min(canvas.designH() - n.h, y));
                            canvas.invalidate();
                            scheduleSave();
                            refreshProps();
                        } catch (Exception ignored) {
                        }
                        d.dismiss();
                    }
                });
            }
        });
        style(d);
        d.show();
    }

    private String typeName(int t) {
        switch (t) {
            case DesignNode.TEXT: return "文本";
            case DesignNode.BUTTON: return "按钮";
            case DesignNode.INPUT: return "输入框";
            case DesignNode.TOGGLE: return "开关";
            case DesignNode.PROGRESS: return "进度条";
            case DesignNode.LINE: return "分割线";
            case DesignNode.CHIP: return "标签";
            case DesignNode.ICON: return "图标";
            case DesignNode.IMAGE: return "图片";
            default: return "矩形";
        }
    }

    private void editText() {
        DesignNode n = canvas.selected();
        if (n == null) return;
        final EditText et = field(n.text == null ? "" : n.text);
        et.setSingleLine(false);
        et.setMinLines(2);
        final AlertDialog d = dialog("编辑文字").setView(pad(et)).setPositiveButton("确定", null)
                .setNegativeButton("取消", null).create();
        d.setOnShowListener(new android.content.DialogInterface.OnShowListener() {
            @Override
            public void onShow(android.content.DialogInterface di) {
                d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        DesignNode s = canvas.selected();
                        if (s != null) {
                            pushUndo();
                            s.text = et.getText().toString();
                            canvas.invalidate();
                            scheduleSave();
                        }
                        d.dismiss();
                    }
                });
            }
        });
        style(d);
        d.show();
    }

    private interface NumberPick {
        void onPick(float v);
    }

    private void editNumber(String label, float cur, final float min, final float max, final NumberPick cb) {
        final EditText et = field(String.valueOf(Math.round(cur * 10) / 10f));
        et.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        final AlertDialog d = dialog(label).setView(pad(et)).setPositiveButton("确定", null)
                .setNegativeButton("取消", null).create();
        d.setOnShowListener(new android.content.DialogInterface.OnShowListener() {
            @Override
            public void onShow(android.content.DialogInterface di) {
                d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        try {
                            float val = Float.parseFloat(et.getText().toString().trim());
                            pushUndo();
                            cb.onPick(Math.max(min, Math.min(max, val)));
                            canvas.invalidate();
                            scheduleSave();
                            refreshProps();
                        } catch (Exception ignored) {
                        }
                        d.dismiss();
                    }
                });
            }
        });
        style(d);
        d.show();
    }

    private void pickColor(final boolean fill) {
        final DesignNode n = canvas.selected();
        if (n == null) return;
        int[] colors = {
                Theme.accent(this), Theme.text(this), Theme.text2(this), Theme.sub(this),
                0xFFFFFFFF, 0xFF000000, 0x00000000,
                0xFFFF5A5F, 0xFFFFB020, 0xFF34C759, 0xFF0A84FF, 0xFFAF52DE, 0xFF8E8E93,
                0xFF22C55E, 0xFFF472B6, 0xFF38BDF8};
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(18), dp(6), dp(18), dp(6));
        LinearLayout row = null;
        for (int i = 0; i < colors.length; i++) {
            if (i % 6 == 0) {
                row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                box.addView(row);
            }
            final int col = colors[i];
            TextView sw = new TextView(this);
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.OVAL);
            g.setColor(col);
            g.setStroke(dp(1), Theme.dark(this) ? 0xFF3A4552 : 0xFFD3DCE6);
            sw.setBackground(g);
            sw.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    pushUndo();
                    if (fill) n.fill = col;
                    else n.color = col;
                    canvas.invalidate();
                    scheduleSave();
                    if (dismissColor != null) dismissColor.dismiss();
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(38), dp(38));
            lp.rightMargin = dp(12);
            lp.topMargin = dp(8);
            row.addView(sw, lp);
        }
        TextView hex = new TextView(this);
        hex.setText("自定义 #AARRGGBB");
        hex.setTextSize(11);
        hex.setTextColor(Theme.sub(this));
        hex.setPadding(0, dp(10), 0, 0);
        hex.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                final EditText et = field("#FF6EA8FE");
                et.setInputType(InputType.TYPE_CLASS_TEXT);
                final AlertDialog hd = dialog("颜色值").setView(pad(et))
                        .setPositiveButton("确定", null).setNegativeButton("取消", null).create();
                hd.setOnShowListener(new android.content.DialogInterface.OnShowListener() {
                    @Override
                    public void onShow(android.content.DialogInterface di) {
                        hd.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                try {
                                    int c = Color.parseColor(et.getText().toString().trim());
                                    pushUndo();
                                    if (fill) n.fill = c;
                                    else n.color = c;
                                    canvas.invalidate();
                                    scheduleSave();
                                    hd.dismiss();
                                    if (dismissColor != null) dismissColor.dismiss();
                                } catch (Exception e) {
                                    Toast.makeText(UiDesignActivity.this, "颜色格式不对", Toast.LENGTH_SHORT).show();
                                }
                            }
                        });
                    }
                });
                style(hd);
                hd.show();
            }
        });
        box.addView(hex);
        dismissColor = dialog(fill ? "选择填充色" : "选择颜色").setView(box)
                .setNegativeButton("关闭", null).create();
        style(dismissColor);
        dismissColor.show();
    }

    private AlertDialog dismissColor;

    // ---------------- 增删 / 模板 ----------------

    private void showAddDialog() {
        String[] names = DesignTemplates.widgetNames();
        listDialog("添加控件", names, new Pick() {
            @Override
            public void onPick(int i) {
                pushUndo();
                DesignNode n = DesignTemplates.widget(UiDesignActivity.this, i,
                        canvas.designW() / 2f, canvas.designH() / 2f);
                canvas.add(n);
                refreshProps();
            }
        });
    }

    /** 内置一套常用图标，点一下就当 ICON 节点放到画布中间。 */
    private void showAssetDialog() {
        final String[] glyphs = {"▶", "⏸", "⏮", "⏭", "⏹", "♪", "♫", "⚙", "✕", "✓",
                "＋", "－", "☰", "⌂", "⌨", "▣", "◉", "☆", "♡", "⚡", "🔍", "↻", "⤢", "●"};
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(18), dp(4), dp(18), dp(10));

        TextView tip = new TextView(this);
        tip.setText("点图标加入画布，之后可在属性栏改颜色/大小");
        tip.setTextSize(10);
        tip.setTextColor(Theme.sub(this));
        box.addView(tip);

        LinearLayout row = null;
        for (int i = 0; i < glyphs.length; i++) {
            if (i % 5 == 0) {
                row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                box.addView(row);
            }
            final String g = glyphs[i];
            TextView t = new TextView(this);
            t.setText(g);
            t.setTextSize(20);
            t.setTextColor(Theme.text(this));
            t.setGravity(Gravity.CENTER);
            t.setBackground(Theme.ghost(this, 10));
            t.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    pushUndo();
                    DesignNode n = new DesignNode(DesignNode.ICON,
                            canvas.designW() / 2f - 16, canvas.designH() / 2f - 16, 32, 32);
                    n.text = g;
                    n.textSize = 22;
                    n.color = Theme.accent(UiDesignActivity.this);
                    canvas.add(n);
                    refreshProps();
                    if (dismissList != null) dismissList.dismiss();
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(44), dp(44));
            lp.rightMargin = dp(7);
            lp.topMargin = dp(7);
            row.addView(t, lp);
        }

        dismissList = dialog("内置素材").setView(box).setNegativeButton("关闭", null).create();
        style(dismissList);
        dismissList.show();
    }

    private void showTemplateDialog() {
        listDialog("内置模板", DesignTemplates.NAMES, new Pick() {
            @Override
            public void onPick(final int i) {
                if (canvas.nodes().isEmpty()) {
                    applyTemplate(i);
                } else {
                    AlertDialog d = dialog("套用模板").setMessage("会替换当前画布上的全部控件。")
                            .setPositiveButton("替换", new android.content.DialogInterface.OnClickListener() {
                                @Override
                                public void onClick(android.content.DialogInterface di, int w) {
                                    applyTemplate(i);
                                }
                            }).setNegativeButton("取消", null).create();
                    style(d);
                    d.show();
                }
            }
        });
    }

    private void applyTemplate(int i) {
        pushUndo();
        int[] s = DesignTemplates.sizeOf(i);
        canvas.setDesign(s[0], s[1]);
        canvas.setNodes(DesignTemplates.byIndex(this, i));
        canvas.select(null);
        refreshProps();
        scheduleSave();
        hintView.setText("已套用「" + DesignTemplates.NAMES[i] + "」 · 直接拖控件改");
    }

    private void confirmClear() {
        AlertDialog d = dialog("清空画布").setMessage("所有控件都会被移除。")
                .setPositiveButton("清空", new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface di, int w) {
                        pushUndo();
                        canvas.setNodes(new ArrayList<DesignNode>());
                        refreshProps();
                        scheduleSave();
                    }
                }).setNegativeButton("取消", null).create();
        style(d);
        d.show();
    }

    private void showSizeDialog() {
        final String[] items = {"320 × 176  播放器", "300 × 172  状态", "300 × 188  弹窗",
                "320 × 96  列表行", "320 × 248  设置面板", "360 × 240  大面板",
                "360 × 1640  三角洲整页", "1080 × 2400  手机整屏", "自定义…"};
        listDialog("画布尺寸", items, new Pick() {
            @Override
            public void onPick(int i) {
                if (i < 8) {
                    int[][] s = {{320, 176}, {300, 172}, {300, 188}, {320, 96}, {320, 248},
                            {360, 240}, {360, 1640}, {1080, 2400}};
                    pushUndo();
                    canvas.setDesign(s[i][0], s[i][1]);
                    canvas.invalidate();
                    scheduleSave();
                } else {
                    final EditText et = field(canvas.designW() + "x" + canvas.designH());
                    et.setInputType(InputType.TYPE_CLASS_TEXT);
                    AlertDialog d = dialog("输入 宽x高（无上限）").setView(pad(et))
                            .setPositiveButton("确定", new android.content.DialogInterface.OnClickListener() {
                                @Override
                                public void onClick(android.content.DialogInterface di, int w) {
                                    String[] p = et.getText().toString().toLowerCase(Locale.ROOT).split("x");
                                    try {
                                        int ww = Integer.parseInt(p[0].trim());
                                        int hh = Integer.parseInt(p[1].trim());
                                        if (ww < 1 || hh < 1) throw new NumberFormatException();
                                        pushUndo();
                                        canvas.setDesign(ww, hh);
                                        canvas.invalidate();
                                        scheduleSave();
                                    } catch (Exception ignored) {
                                        toast("尺寸格式不对，要 宽x高 两个正整数");
                                    }
                                }
                            }).setNegativeButton("取消", null).create();
                    style(d);
                    d.show();
                }
            }
        });
    }

    private void pickImage() {
        imageTarget = canvas.selected();
        if (imageTarget == null) return;
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("image/*");
        try {
            startActivityForResult(i, REQ_IMAGE);
        } catch (Exception e) {
            Toast.makeText(this, "没有可用的图片选择器", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_IMAGE && res == RESULT_OK && data != null && data.getData() != null) {
            Uri u = data.getData();
            try {
                getContentResolver().takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (Exception ignored) {
            }
            if (imageTarget != null) {
                pushUndo();
                imageTarget.imageUri = u.toString();
                canvas.invalidate();
                scheduleSave();
                refreshProps();
            }
        } else if (req == REQ_JSON && res == RESULT_OK && data != null && data.getData() != null) {
            Uri u = data.getData();
            try {
                getContentResolver().takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (Exception ignored) {
            }
            try {
                receiveImport(readText(u), "文件");
            } catch (Exception e) {
                toast("读取 JSON 失败：" + e.getMessage());
            }
        }
    }

    // ---------------- 撤销 / 草稿 ----------------

    private void pushUndo() {
        if (loading) return;
        String s = snapshot();
        if (s == null) return;
        undo.push(s);
        while (undo.size() > 40) undo.removeLast();
        redo.clear();
    }

    private void doUndo() {
        if (undo.isEmpty()) {
            toast("没有可撤销的操作");
            return;
        }
        String now = snapshot();
        if (now != null) redo.push(now);
        restore(undo.pop());
    }

    private void doRedo() {
        if (redo.isEmpty()) {
            toast("没有可重做的操作");
            return;
        }
        String now = snapshot();
        if (now != null) undo.push(now);
        restore(redo.pop());
    }

    private String snapshot() {
        try {
            JSONObject o = new JSONObject();
            o.put("w", canvas.designW());
            o.put("h", canvas.designH());
            JSONArray a = new JSONArray();
            for (DesignNode n : canvas.nodes()) a.put(n.toJson());
            o.put("nodes", a);
            return o.toString();
        } catch (Exception e) {
            return null;
        }
    }

    private boolean restore(String s) {
        try {
            JSONObject o = new JSONObject(s);
            loading = true;
            canvas.setDesign(o.optInt("w", 320), o.optInt("h", 200));
            JSONArray a = o.optJSONArray("nodes");
            List<DesignNode> list = new ArrayList<>();
            for (int i = 0; a != null && i < a.length(); i++) {
                list.add(DesignNode.fromJson(a.getJSONObject(i)));
            }
            canvas.setNodes(list);
            loading = false;
            refreshProps();
            scheduleSave();
            return true;
        } catch (Exception ignored) {
            loading = false;
            return false;
        }
    }

    private void scheduleSave() {
        handler.removeCallbacks(saveTask);
        handler.postDelayed(saveTask, 400);
    }

    private void saveDraft() {
        try {
            sp.putString(KEY_DRAFT, snapshot());
        } catch (Exception ignored) {
        }
    }

    private void loadDraft() {
        String s = sp.getString(KEY_DRAFT, "");
        if (s != null && s.length() > 0) {
            try {
                restore(s);
                if (!canvas.nodes().isEmpty()) {
                    hintView.setText("已恢复上次草稿 · 点模板可重新开始");
                    return;
                }
            } catch (Exception ignored) {
            }
        }
        applyTemplate(0);
    }

    // ---------------- 导出 ----------------

    private void showExportDialog() {
        final String[] items = {"保存图片并分享", "复制布局 JSON", "导出 2x PNG 到相册"};
        listDialog("导出", items, new Pick() {
            @Override
            public void onPick(int i) {
                if (i == 1) {
                    copyJson();
                } else {
                    exportImage(i == 0);
                }
            }
        });
    }

    // ---------------- 导入 ----------------

    private void showImportDialog() {
        final String[] items = {"从剪贴板导入 JSON", "从文件导入 JSON"};
        listDialog("导入布局", items, new Pick() {
            @Override
            public void onPick(int i) {
                if (i == 0) importFromClipboard();
                else pickJsonFile();
            }
        });
    }

    private void importFromClipboard() {
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm == null || !cm.hasPrimaryClip() || cm.getPrimaryClip() == null
                || cm.getPrimaryClip().getItemCount() == 0) {
            toast("剪贴板里没有内容");
            return;
        }
        CharSequence text = cm.getPrimaryClip().getItemAt(0).coerceToText(this);
        if (text == null || text.toString().trim().length() == 0) {
            toast("剪贴板里没有文本");
            return;
        }
        receiveImport(text.toString(), "剪贴板");
    }

    private void pickJsonFile() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{
                "application/json", "text/plain", "application/octet-stream"});
        try {
            startActivityForResult(i, REQ_JSON);
        } catch (Exception e) {
            toast("没有可用的文件选择器");
        }
    }

    private String readText(Uri u) throws Exception {
        InputStream in = getContentResolver().openInputStream(u);
        if (in == null) throw new Exception("打不开文件");
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) {
                out.write(buf, 0, n);
                if (out.size() > 4 * 1024 * 1024) throw new Exception("文件太大");
            }
            return new String(out.toByteArray(), "UTF-8");
        } finally {
            in.close();
        }
    }

    private String cleanJson(String raw) {
        String s = raw == null ? "" : raw.trim();
        if (s.startsWith("```")) {
            int nl = s.indexOf('\n');
            if (nl > 0) s = s.substring(nl + 1);
            if (s.endsWith("```")) s = s.substring(0, s.length() - 3);
            s = s.trim();
        }
        int a = s.indexOf('{');
        int b = s.lastIndexOf('}');
        if (a < 0 || b <= a) return null;
        return s.substring(a, b + 1);
    }

    private JSONObject parseLayout(String raw) {
        String s = cleanJson(raw);
        if (s == null) return null;
        try {
            JSONObject o = new JSONObject(s);
            if (o.optInt("w", 0) < 1 || o.optInt("h", 0) < 1) return null;
            if (o.optJSONArray("nodes") == null) return null;
            return o;
        } catch (Exception e) {
            return null;
        }
    }

    private void receiveImport(String raw, String source) {
        final JSONObject o = parseLayout(raw);
        final String json = cleanJson(raw);
        if (o == null || json == null) {
            toast("JSON 格式不对：需要 w、h、nodes");
            return;
        }
        if (canvas.nodes().isEmpty()) {
            applyImport(json, o, source);
            return;
        }
        AlertDialog d = dialog("导入布局")
                .setMessage("会替换当前画布上的全部控件，导入后可用「撤销」恢复。")
                .setPositiveButton("导入", new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface di, int w) {
                        applyImport(json, o, source);
                    }
                }).setNegativeButton("取消", null).create();
        style(d);
        d.show();
    }

    private void applyImport(String json, JSONObject o, String source) {
        pushUndo();
        if (!restore(json)) {
            toast("导入失败：布局数据无法解析");
            return;
        }
        int count = o.optJSONArray("nodes") == null ? 0 : o.optJSONArray("nodes").length();
        hintView.setText("已从" + source + "导入 · " + canvas.designW() + "×" + canvas.designH()
                + " · " + count + " 个控件");
        refreshProps();
        scheduleSave();
    }

    private void exportImage(final boolean share) {
        try {
            Bitmap bmp = canvas.export(2f, 12);
            String name = "penfix-design-" + new SimpleDateFormat("MMdd-HHmmss", Locale.ROOT).format(new Date()) + ".png";
            File dir = new File(getCacheDir(), UpdateChecker.DIR);
            if (!dir.exists()) dir.mkdirs();
            File f = new File(dir, name);
            FileOutputStream out = new FileOutputStream(f);
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out);
            out.close();

            Uri gallery = saveToGallery(bmp, name);
            if (share) {
                Uri u = gallery != null ? gallery : UpdateFileProvider.uriFor(this, f);
                Intent send = new Intent(Intent.ACTION_SEND);
                send.setType("image/png");
                send.putExtra(Intent.EXTRA_STREAM, u);
                send.setClipData(ClipData.newRawUri("design", u));
                send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                Intent chooser = Intent.createChooser(send, "发送设计图");
                chooser.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                startActivity(chooser);
            } else {
                toast(gallery != null ? "已保存到相册 Pictures/PenFix" : "已导出");
            }
        } catch (Exception e) {
            toast("导出失败：" + e.getMessage());
        }
    }

    private Uri saveToGallery(Bitmap bmp, String name) {
        try {
            ContentValues v = new ContentValues();
            v.put(MediaStore.Images.Media.DISPLAY_NAME, name);
            v.put(MediaStore.Images.Media.MIME_TYPE, "image/png");
            if (Build.VERSION.SDK_INT >= 29) {
                v.put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/PenFix");
                v.put(MediaStore.Images.Media.IS_PENDING, 1);
            } else {
                File d = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "PenFix");
                if (!d.exists()) d.mkdirs();
                v.put(MediaStore.Images.Media.DATA, new File(d, name).getAbsolutePath());
            }
            Uri uri = getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
            if (uri == null) return null;
            OutputStream os = getContentResolver().openOutputStream(uri);
            if (os == null) {
                getContentResolver().delete(uri, null, null);
                return null;
            }
            bmp.compress(Bitmap.CompressFormat.PNG, 100, os);
            os.close();
            if (Build.VERSION.SDK_INT >= 29) {
                ContentValues done = new ContentValues();
                done.put(MediaStore.Images.Media.IS_PENDING, 0);
                getContentResolver().update(uri, done, null, null);
            }
            return uri;
        } catch (Exception e) {
            return null;
        }
    }

    private void copyJson() {
        String s = snapshot();
        if (s == null) return;
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText("PenFix design", s));
            toast("布局 JSON 已复制，可从「导入」粘贴回来");
        }
    }

    // ---------------- 对话框 ----------------

    private interface Pick {
        void onPick(int i);
    }

    private AlertDialog.Builder dialog(String title) {
        TextView t = new TextView(this);
        t.setText(title);
        t.setTextSize(15);
        t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        t.setTextColor(Theme.text(this));
        t.setPadding(dp(22), dp(18), dp(22), dp(6));
        return new AlertDialog.Builder(this).setCustomTitle(t);
    }

    private void style(AlertDialog d) {
        if (d == null) return;
        if (d.getWindow() != null) {
            d.getWindow().setBackgroundDrawable(new SquircleDrawable(
                    Theme.dark(this) ? 0xFF12171F : 0xFFFFFFFF, 0, 0, dp(20)));
            d.getWindow().getDecorView().post(new Runnable() {
                @Override
                public void run() {
                    Button pos = d.getButton(AlertDialog.BUTTON_POSITIVE);
                    Button neg = d.getButton(AlertDialog.BUTTON_NEGATIVE);
                    if (pos != null) pos.setTextColor(Theme.accent(UiDesignActivity.this));
                    if (neg != null) neg.setTextColor(Theme.sub(UiDesignActivity.this));
                    TextView msg = (TextView) d.findViewById(android.R.id.message);
                    if (msg != null) msg.setTextColor(Theme.text2(UiDesignActivity.this));
                }
            });
        }
    }

    private void listDialog(String title, String[] items, final Pick cb) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, dp(2), 0, dp(8));
        for (int i = 0; i < items.length; i++) {
            final int idx = i;
            TextView t = new TextView(this);
            t.setText(items[i]);
            t.setTextSize(13);
            t.setTextColor(Theme.text(this));
            t.setPadding(dp(22), 0, dp(22), 0);
            t.setGravity(Gravity.CENTER_VERTICAL);
            t.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (dismissList != null) dismissList.dismiss();
                    cb.onPick(idx);
                }
            });
            box.addView(t, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(46)));
        }
        ScrollView sv = new ScrollView(this);
        sv.addView(box);
        dismissList = dialog(title).setView(sv).setNegativeButton("取消", null).create();
        style(dismissList);
        dismissList.show();
    }

    private AlertDialog dismissList;

    private EditText field(String text) {
        EditText et = new EditText(this);
        et.setText(text);
        et.setTextSize(13);
        et.setTextColor(Theme.text(this));
        et.setHintTextColor(Theme.sub(this));
        et.setBackground(Theme.ghost(this, 10));
        et.setPadding(dp(12), dp(10), dp(12), dp(10));
        return et;
    }

    private View pad(View v) {
        LinearLayout b = new LinearLayout(this);
        b.setPadding(dp(20), dp(4), dp(20), dp(4));
        b.addView(v, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return b;
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    /** 只包一层 SharedPreferences，避免和 Activity 的 MODE_PRIVATE 常量混淆。 */
    private static class SharedPreferencesProxy {
        private final android.content.SharedPreferences p;

        SharedPreferencesProxy(Context c) {
            p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        }

        String getString(String k, String def) {
            return p.getString(k, def);
        }

        void putString(String k, String v) {
            p.edit().putString(k, v).apply();
        }
    }
}
