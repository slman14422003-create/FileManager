package com.fileman.app;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;
import android.view.animation.LinearInterpolator;

final class SkeletonView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final String label;
    private float phase = 0.35f;
    private ValueAnimator anim;

    SkeletonView(Context c, int rows) {
        super(c);
        label = c.getString(R.string.loading_files);
        setMinimumHeight(Ui.dp(c, 280));
    }

    @Override
    protected void onMeasure(int w, int h) {
        setMeasuredDimension(MeasureSpec.getSize(w), getMinimumHeight());
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (!Fx.motion(getContext())) return;
        anim = ValueAnimator.ofFloat(0f, 1f);
        anim.setDuration(1400);
        anim.setInterpolator(new LinearInterpolator());
        anim.setRepeatCount(ValueAnimator.INFINITE);
        anim.addUpdateListener(a -> {
            phase = (Float) a.getAnimatedValue();
            invalidate();
        });
        anim.start();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (anim != null) anim.cancel();
        anim = null;
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas c) {
        float size = Ui.dp(getContext(), 30), gap = Ui.dp(getContext(), 10);
        float cx = getWidth() / 2f, cy = getHeight() / 2f - Ui.dp(getContext(), 14);
        float[][] at = {{-1, -1}, {0, -1}, {0, 0}, {-1, 0}};
        int accent = Ui.color(getContext(), R.color.accent);
        for (int i = 0; i < 4; i++) {
            float t = (phase - i * 0.25f + 1f) % 1f;
            float k = t < 0.5f ? (float) Math.sin(t * 2 * Math.PI) : 0f;
            float s = size * (0.82f + 0.18f * k);
            float x = cx + at[i][0] * (size + gap) + gap / 2f + size / 2f;
            float y = cy + at[i][1] * (size + gap) + gap / 2f + size / 2f - Ui.dp(getContext(), 6) * k;
            r.set(x - s / 2f, y - s / 2f, x + s / 2f, y + s / 2f);
            paint.setColor(accent);
            paint.setAlpha(70 + (int) (185 * k));
            c.drawRoundRect(r, s * 0.3f, s * 0.3f, paint);
        }
        paint.setColor(Ui.color(getContext(), R.color.text_secondary));
        paint.setTextSize(Ui.dp(getContext(), 14));
        paint.setTextAlign(Paint.Align.CENTER);
        c.drawText(label, cx, cy + size + gap + Ui.dp(getContext(), 40), paint);
    }
}
