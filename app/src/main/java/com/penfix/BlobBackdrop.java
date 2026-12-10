package com.penfix;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.view.View;

import com.dshgo.uikit.core.Theme;
import com.dshgo.uikit.core.Tokens;

/** 演示用背景：几个色块，方便看玻璃模糊有没有吃到东西。 */
public final class BlobBackdrop extends View {

    private final Paint base = new Paint();
    private final Paint blob = new Paint(Paint.ANTI_ALIAS_FLAG);

    public BlobBackdrop(Context c) {
        super(c);
    }

    @Override
    protected void onDraw(Canvas cv) {
        Tokens t = Theme.t();
        base.setShader(new LinearGradient(0, 0, 0, getHeight(),
                Theme.isDark() ? 0xFF101218 : 0xFFF7F8FB,
                Theme.isDark() ? 0xFF181C26 : 0xFFEDF0F7, Shader.TileMode.CLAMP));
        cv.drawRect(0, 0, getWidth(), getHeight(), base);
        float r = Math.max(getWidth(), getHeight()) * 0.55f;
        draw(new float[]{0.15f, 0.10f}, r, t.accent, 0.55f, cv);
        draw(new float[]{0.85f, 0.30f}, r * 0.8f, t.danger, 0.30f, cv);
        draw(new float[]{0.55f, 0.85f}, r * 0.9f, t.ok, 0.28f, cv);
    }

    private void draw(float[] at, float r, int color, float alpha, Canvas cv) {
        int c = (color & 0x00FFFFFF) | (Math.round(255 * alpha) << 24);
        blob.setShader(new RadialGradient(getWidth() * at[0], getHeight() * at[1], r,
                c, 0x00FFFFFF, Shader.TileMode.CLAMP));
        cv.drawCircle(getWidth() * at[0], getHeight() * at[1], r, blob);
    }
}
