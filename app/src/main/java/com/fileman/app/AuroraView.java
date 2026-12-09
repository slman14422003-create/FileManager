package com.fileman.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewOutlineProvider;

public final class AuroraView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int[] cols = {0xFF0A84FF, 0xFF5E5CE6, 0xFF30D5C8};
    private final float[] ax = {0.15f, 0.85f, 0.5f};
    private final float[] ay = {0.15f, 0.35f, 1.0f};
    private final float[] sp = {0.9f, 1.25f, 0.7f};
    private final RadialGradient[] shaders = new RadialGradient[3];
    private final long t0 = SystemClock.uptimeMillis();
    private int base = 0xFF0B1020;
    private float blob;
    private float corner;

    public AuroraView(Context c) {
        this(c, null);
    }

    public AuroraView(Context c, AttributeSet a) {
        super(c, a);
        setWillNotDraw(false);
    }

    public AuroraView palette(int baseColor, int a, int b, int c) {
        base = baseColor;
        cols[0] = a;
        cols[1] = b;
        cols[2] = c;
        rebuild();
        invalidate();
        return this;
    }

    public AuroraView palette(int[] p) {
        return palette(p[0], p[1], p[2], p[3]);
    }

    public AuroraView corner(float px) {
        corner = px;
        setClipToOutline(true);
        setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View v, Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), corner);
            }
        });
        invalidateOutline();
        return this;
    }

    private static int withAlpha(int color, int a) {
        return (a << 24) | (color & 0xFFFFFF);
    }

    private void rebuild() {
        blob = Math.max(getWidth(), getHeight()) * 0.72f;
        if (blob <= 0f) return;
        for (int i = 0; i < shaders.length; i++) {
            shaders[i] = new RadialGradient(0f, 0f, blob, withAlpha(cols[i], 0xC0), withAlpha(cols[i], 0),
                    Shader.TileMode.CLAMP);
        }
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        rebuild();
        invalidateOutline();
    }

    @Override
    protected void onDraw(Canvas cv) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;
        cv.drawColor(base);
        if (shaders[0] == null) rebuild();
        if (shaders[0] == null) return;
        float t = (SystemClock.uptimeMillis() - t0) / 1000f;
        for (int i = 0; i < shaders.length; i++) {
            float x = w * (ax[i] + 0.14f * (float) Math.sin(t * 0.45f * sp[i] + i * 2f));
            float y = h * (ay[i] + 0.12f * (float) Math.cos(t * 0.38f * sp[i] + i));
            cv.save();
            cv.translate(x, y);
            paint.setShader(shaders[i]);
            cv.drawCircle(0f, 0f, blob, paint);
            cv.restore();
        }
        if (isAttachedToWindow() && Fx.motion(getContext())) postInvalidateOnAnimation();
    }
}
