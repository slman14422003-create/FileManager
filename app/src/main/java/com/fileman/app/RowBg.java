package com.fileman.app;

import android.animation.ValueAnimator;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.View;

/**
 * Background of one list row: rounded fill, optional selection stroke, inset separator and a press flash.
 * It is a single drawable (no layers), so its state can never be left half-faded when a row view is rebound.
 */
final class RowBg extends Drawable {
    static final class Spec extends ConstantState {
        final int fill, stroke, strokeW, line, lineInset, lineH, press;
        final float top, bottom;
        final boolean hasStroke, hasLine;

        Spec(int fill, int stroke, int strokeW, int line, int lineInset, int lineH, int press, float top, float bottom,
             boolean hasStroke, boolean hasLine) {
            this.fill = fill;
            this.stroke = stroke;
            this.strokeW = strokeW;
            this.line = line;
            this.lineInset = lineInset;
            this.lineH = lineH;
            this.press = press;
            this.top = top;
            this.bottom = bottom;
            this.hasStroke = hasStroke;
            this.hasLine = hasLine;
        }

        @Override
        public Drawable newDrawable() {
            return new RowBg(this);
        }

        @Override
        public int getChangingConfigurations() {
            return 0;
        }
    }

    private static final long FADE_MS = 220L;

    private final Spec s;
    private final Paint fillP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokeP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint lineP = new Paint();
    private final Paint pressP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final Path strokePath = new Path();
    private final RectF rect = new RectF();
    private boolean pressed;
    private int pressAlpha;
    private ValueAnimator fade;

    RowBg(Spec s) {
        this.s = s;
        fillP.setColor(s.fill);
        strokeP.setStyle(Paint.Style.STROKE);
        strokeP.setStrokeWidth(s.strokeW);
        strokeP.setColor(s.stroke);
        lineP.setColor(s.line);
        pressP.setColor(s.press);
    }

    @Override
    public ConstantState getConstantState() {
        return s;
    }

    @Override
    protected void onBoundsChange(android.graphics.Rect b) {
        float t = s.top;
        float bt = s.bottom;
        float[] r = {t, t, t, t, bt, bt, bt, bt};
        rect.set(b);
        path.reset();
        path.addRoundRect(rect, r, Path.Direction.CW);
        if (s.hasStroke) {
            float h = s.strokeW / 2f;
            RectF in = new RectF(b.left + h, b.top + h, b.right - h, b.bottom - h);
            float[] r2 = {Math.max(0, t - h), Math.max(0, t - h), Math.max(0, t - h), Math.max(0, t - h),
                    Math.max(0, bt - h), Math.max(0, bt - h), Math.max(0, bt - h), Math.max(0, bt - h)};
            strokePath.reset();
            strokePath.addRoundRect(in, r2, Path.Direction.CW);
        }
    }

    @Override
    public void draw(Canvas c) {
        c.drawPath(path, fillP);
        if (s.hasStroke) c.drawPath(strokePath, strokeP);
        if (s.hasLine) {
            android.graphics.Rect b = getBounds();
            boolean rtl = getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
            float l = rtl ? b.left : b.left + s.lineInset;
            float r = rtl ? b.right - s.lineInset : b.right;
            c.drawRect(l, b.bottom - s.lineH, r, b.bottom, lineP);
        }
        if (pressAlpha > 0) {
            pressP.setAlpha(Color.alpha(s.press) * pressAlpha / 255);
            c.drawPath(path, pressP);
        }
    }

    @Override
    public boolean isStateful() {
        return true;
    }

    @Override
    protected boolean onStateChange(int[] state) {
        boolean now = false;
        for (int st : state) {
            if (st == android.R.attr.state_pressed) {
                now = true;
                break;
            }
        }
        if (now == pressed) return false;
        pressed = now;
        if (fade != null) {
            fade.cancel();
            fade = null;
        }
        if (now) {
            pressAlpha = 255;
            invalidateSelf();
        } else if (pressAlpha > 0) {
            fade = ValueAnimator.ofInt(pressAlpha, 0);
            fade.setDuration(FADE_MS);
            fade.addUpdateListener(a -> {
                pressAlpha = (int) a.getAnimatedValue();
                invalidateSelf();
            });
            fade.start();
        }
        return true;
    }

    @Override
    public void jumpToCurrentState() {
        if (fade != null) {
            fade.cancel();
            fade = null;
        }
        pressAlpha = pressed ? 255 : 0;
        invalidateSelf();
    }

    @Override
    public boolean setVisible(boolean visible, boolean restart) {
        if (!visible) jumpToCurrentState();
        return super.setVisible(visible, restart);
    }

    @Override
    public void setAlpha(int alpha) {
    }

    @Override
    public void setColorFilter(ColorFilter cf) {
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
