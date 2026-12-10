package com.dshgo.uikit.widget;

import android.content.Context;
import android.view.View;
import android.widget.GridLayout;

import com.dshgo.uikit.core.Ui;

/** 两列「玩法」网格：每格一张 PlayCard，间距 12dp。 */
public class PlayGrid extends GridLayout {

    public PlayGrid(Context c) {
        super(c);
        setColumnCount(2);
        setAlignmentMode(ALIGN_MARGINS);
    }

    public PlayGrid add(String glyph, String title, String subtitle, View.OnClickListener l) {
        PlayCard card = new PlayCard(getContext())
                .setGlyph(glyph).setTitle(title).setSubtitle(subtitle);
        card.setOnClickListener(l);
        GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
        lp.width = 0;
        lp.height = LayoutParams.WRAP_CONTENT;
        lp.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f);
        int gap = Ui.dp(getContext(), 6);
        lp.setMargins(gap, gap, gap, gap);
        addView(card, lp);
        return this;
    }
}
