package com.penfix.modules.notes;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.penfix.Theme;
import com.penfix.module.Module;

/**
 * 便签模块：验证模块加载、独立 prefs、热更新。
 * 不打包任何资源，UI 全代码建，所以只要 classes.dex + module.json 就能跑。
 */
public class NotesModule implements Module {

    private SharedPreferences sp;
    private EditText input;
    private TextView count;

    @Override
    public void mount(Activity host, ViewGroup box) {
        Context c = host;
        sp = c.getSharedPreferences("pfmod_notes", Context.MODE_PRIVATE);
        boolean dark = Theme.dark(c);
        int fg = dark ? 0xFFE6EDF3 : 0xFF1B2430;
        int sub = dark ? 0xFF8B98A5 : 0xFF5E6B78;

        LinearLayout root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(0, dp(c, 12), 0, 0);

        TextView tip = new TextView(c);
        tip.setText("便签 · 模块 v2");
        tip.setTextSize(12);
        tip.setTextColor(sub);
        root.addView(tip);

        input = new EditText(c);
        input.setTextSize(14);
        input.setTextColor(fg);
        input.setHintTextColor(sub);
        input.setHint("写点什么，内容存在模块自己的 prefs 里");
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        input.setMinLines(4);
        input.setGravity(Gravity.TOP);
        input.setBackground(null);
        input.setText(sp.getString("text", ""));
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ilp.topMargin = dp(c, 8);
        root.addView(input, ilp);

        // v2 新增：字数统计
        count = new TextView(c);
        count.setTextSize(11);
        count.setTextColor(sub);
        count.setPadding(0, dp(c, 4), 0, 0);
        root.addView(count);
        updateCount();
        input.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {
                updateCount();
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });

        LinearLayout bar = new LinearLayout(c);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = dp(c, 10);
        bar.setLayoutParams(blp);

        Button save = button(c, "保存", fg);
        save.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                sp.edit().putString("text", input.getText().toString()).apply();
                Toast.makeText(v.getContext(), "已保存", Toast.LENGTH_SHORT).show();
            }
        });
        bar.addView(save);

        // v2 新增：清空
        Button clear = button(c, "清空", fg);
        clear.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                input.setText("");
                sp.edit().putString("text", "").apply();
            }
        });
        bar.addView(clear);
        root.addView(bar);

        box.addView(root);
    }

    private void updateCount() {
        if (count != null && input != null) count.setText(input.getText().length() + " 字");
    }

    @Override
    public void unmount() {
        input = null;
        sp = null;
    }

    static Button button(Context c, String text, int fg) {
        Button b = new Button(c);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(12);
        b.setTextColor(fg);
        b.setBackground(Theme.ghost(c, 14));
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setStateListAnimator(null);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(c, 38));
        lp.rightMargin = dp(c, 8);
        b.setLayoutParams(lp);
        return b;
    }

    static int dp(Context c, int v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }
}
