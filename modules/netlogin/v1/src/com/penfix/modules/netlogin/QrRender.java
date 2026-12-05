package com.penfix.modules.netlogin;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;

/** 把 QrCode 的布尔矩阵画成 Bitmap，白底黑块，留静区。 */
final class QrRender {

    private QrRender() {
    }

    static Bitmap bitmap(String text, int scale, int quiet) {
        boolean[][] m = QrCode.matrix(text);
        int n = m.length;
        int dim = (n + quiet * 2) * scale;
        Bitmap bmp = Bitmap.createBitmap(dim, dim, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bmp);
        canvas.drawColor(Color.WHITE);

        Paint p = new Paint();
        p.setAntiAlias(false);
        p.setColor(Color.BLACK);
        for (int r = 0; r < n; r++) {
            for (int c = 0; c < n; c++) {
                if (!m[r][c]) continue;
                int x = (c + quiet) * scale;
                int y = (r + quiet) * scale;
                canvas.drawRect(x, y, x + scale, y + scale, p);
            }
        }
        return bmp;
    }
}
