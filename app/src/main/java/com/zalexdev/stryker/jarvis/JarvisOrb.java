package com.zalexdev.stryker.jarvis;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;

/** Núcleo animado: anillos que giran, centro que late y onda cuando escucha. */
final class JarvisOrb extends View {

    static final int IDLE = 0, BUSY = 1, HEAR = 2;

    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private int first, second, mode;
    private boolean animate = true;
    private float turn, beat;
    private long last;

    JarvisOrb(Context context) {
        super(context);
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeCap(Paint.Cap.ROUND);
    }

    void colors(int a, int b, boolean moving) {
        first = a;
        second = b;
        animate = moving;
        invalidate();
    }

    void mode(int value) {
        mode = value;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        long now = SystemClock.uptimeMillis();
        float seconds = last == 0 ? 0 : Math.min(now - last, 50) / 1000f;
        last = now;
        if (animate) {
            turn += seconds * (mode == BUSY ? 320 : 60);
            beat += seconds * (mode == BUSY ? 9 : 2.3f);
        }
        float d = getResources().getDisplayMetrics().density;
        float x = getWidth() / 2f, y = 52 * d;

        ring.setStrokeWidth(2 * d);
        arc(canvas, x, y, 49 * d, turn, first);
        arc(canvas, x, y, 49 * d, turn + 180, second);
        arc(canvas, x, y, 39 * d, -turn * 1.7f, first);
        arc(canvas, x, y, 39 * d, -turn * 1.7f + 180, second);

        float r = (25 + 3 * (float) Math.sin(beat)) * d;
        fill.setShader(new RadialGradient(x, y, r * 1.8f,
                new int[]{first & 0x80FFFFFF, first & 0x00FFFFFF}, null, Shader.TileMode.CLAMP));
        canvas.drawCircle(x, y, r * 1.8f, fill);
        fill.setShader(new RadialGradient(x - r / 3, y - r / 3, r * 1.5f,
                new int[]{0xFFFFFFFF, first, second}, new float[]{0, 0.4f, 1}, Shader.TileMode.CLAMP));
        canvas.drawCircle(x, y, r, fill);

        fill.setShader(null);
        fill.setColor(first);
        for (int i = 0; i < 9; i++) {
            float height = 4 * d;
            if (mode == HEAR) height += Math.abs((float) Math.sin(now / 140.0 + i * 1.3)) * 14 * d;
            float left = x + (i - 4) * 8 * d - 2 * d;
            box.set(left, 114 * d - height / 2, left + 4 * d, 114 * d + height / 2);
            canvas.drawRoundRect(box, 2 * d, 2 * d, fill);
        }
        if (animate && isShown()) postInvalidateOnAnimation();
    }

    private void arc(Canvas canvas, float x, float y, float radius, float start, int color) {
        ring.setColor(color);
        box.set(x - radius, y - radius, x + radius, y + radius);
        canvas.drawArc(box, start, 80, false, ring);
    }
}
