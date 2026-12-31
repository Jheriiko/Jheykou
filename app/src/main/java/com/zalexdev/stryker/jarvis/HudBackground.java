package com.zalexdev.stryker.jarvis;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;

import java.util.Random;

/** Fondo holográfico: rejilla en perspectiva, red de partículas, anillos y línea de escaneo. */
final class HudBackground extends View {

    private static final int DOTS = 34;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float[][] seed = new float[DOTS][4];
    private final float[] x = new float[DOTS], y = new float[DOTS];
    private final RectF ring = new RectF();
    private final int back, accent, second;
    private final float d;
    private boolean animate;
    private Shader glow, floor, scan;

    HudBackground(Context c, int back, int accent, int second, boolean animate) {
        super(c);
        this.back = back;
        this.accent = accent;
        this.second = second;
        this.animate = animate;
        d = getResources().getDisplayMetrics().density;
        Random r = new Random(7);
        for (float[] s : seed) {
            s[0] = r.nextFloat();
            s[1] = r.nextFloat();
            s[2] = (r.nextFloat() - .5f) * .018f;
            s[3] = (r.nextFloat() - .5f) * .018f;
        }
    }

    void animate(boolean on) {
        animate = on;
        invalidate();
    }

    private static int alpha(int color, int a) {
        return (color & 0x00FFFFFF) | (a << 24);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        glow = new RadialGradient(w / 2f, h * .15f, Math.max(1, w * .8f),
                alpha(second, 0x55), alpha(second, 0), Shader.TileMode.CLAMP);
        floor = new LinearGradient(0, h * .62f, 0, Math.max(h, 1),
                alpha(accent, 0), alpha(accent, 0x66), Shader.TileMode.CLAMP);
        scan = new LinearGradient(0, 0, 0, 60 * d,
                alpha(accent, 0), alpha(accent, 0x22), Shader.TileMode.CLAMP);
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        float t = animate ? SystemClock.uptimeMillis() / 1000f : 0;
        c.drawColor(back);
        p.setStyle(Paint.Style.FILL);
        p.setShader(glow);
        c.drawRect(0, 0, w, h, p);

        // Rejilla que avanza hacia el usuario.
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(d);
        p.setShader(floor);
        float horizon = h * .62f;
        for (int i = -10; i <= 10; i++) c.drawLine(w / 2 + i * w * .03f, horizon, w / 2 + i * w * .22f, h, p);
        for (int i = 0; i < 12; i++) {
            float z = (i + (t * .6f) % 1) / 12f;
            float line = horizon + (h - horizon) * z * z;
            c.drawLine(0, line, w, line, p);
        }
        p.setShader(null);

        // Red de partículas.
        for (int i = 0; i < DOTS; i++) {
            x[i] = ((seed[i][0] + seed[i][2] * t) % 1 + 1) % 1 * w;
            y[i] = ((seed[i][1] + seed[i][3] * t) % 1 + 1) % 1 * h;
        }
        float near = 90 * d;
        for (int i = 0; i < DOTS; i++) {
            for (int j = i + 1; j < DOTS; j++) {
                float dx = x[i] - x[j], dy = y[i] - y[j], q = dx * dx + dy * dy;
                if (q < near * near) {
                    p.setColor(alpha(accent, (int) (70 * (1 - Math.sqrt(q) / near))));
                    c.drawLine(x[i], y[i], x[j], y[j], p);
                }
            }
        }
        p.setStyle(Paint.Style.FILL);
        p.setColor(alpha(accent, 0xAA));
        for (int i = 0; i < DOTS; i++) c.drawCircle(x[i], y[i], 1.6f * d, p);

        // Anillos giratorios detrás del orbe.
        p.setStyle(Paint.Style.STROKE);
        float cy = h * .15f;
        for (int i = 0; i < 4; i++) {
            float r = (95 + i * 34) * d;
            ring.set(w / 2 - r, cy - r, w / 2 + r, cy + r);
            float turn = t * (18 - i * 3) * (i % 2 == 0 ? 1 : -1) + i * 40;
            p.setStrokeWidth((i % 2 == 0 ? 1.5f : .8f) * d);
            p.setColor(alpha(i % 2 == 0 ? accent : second, 0x55 - i * 0x0E));
            for (int k = 0; k < 3; k++) c.drawArc(ring, turn + k * 120, 70 - i * 10, false, p);
        }

        // Esquinas tipo visor.
        float m = 6 * d, l = 26 * d;
        p.setStrokeWidth(2 * d);
        p.setColor(alpha(accent, 0x99));
        float[] corners = {m, m + l, m, m, m, m, m + l, m,
                w - m - l, m, w - m, m, w - m, m, w - m, m + l,
                m, h - m - l, m, h - m, m, h - m, m + l, h - m,
                w - m - l, h - m, w - m, h - m, w - m, h - m, w - m, h - m - l};
        c.drawLines(corners, p);

        if (animate) {
            float top = (t * 90 * d) % (h + 60 * d) - 60 * d;
            c.save();
            c.translate(0, top);
            p.setStyle(Paint.Style.FILL);
            p.setShader(scan);
            c.drawRect(0, 0, w, 60 * d, p);
            p.setShader(null);
            c.restore();
            // Unos 25 cuadros por segundo para cuidar la batería; se detiene si no se ve.
            postInvalidateDelayed(40);
        }
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (visibility == VISIBLE) invalidate();
    }
}
