package com.fileman.app;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.RectF;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.LinearInterpolator;
import android.view.animation.OvershootInterpolator;

/** Self-drawing status glyph: spinner, check, exclamation mark or "i" inside a ring. */
final class StatusIcon extends View {
    static final int BUSY = 0;
    static final int OK = 1;
    static final int ERR = 2;
    static final int INFO = 3;

    private static final float SPIN_SWEEP = 250f;
    private static final long SPIN_MS = 850;
    private static final long DRAW_MS = 650;
    private static final long POP_MS = 520;
    private static final long SHAKE_MS = 420;

    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arcPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mark = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private final Path checkFull = new Path();
    private final Path checkPart = new Path();
    private final PathMeasure measure = new PathMeasure();
    private final float stroke;
    private final float shakeAmp;

    private int type = BUSY;
    private int color;

    private float arcStart = -90f;
    private float arcSweep = 0f;
    private float markAlpha = 0f;
    private float checkFrac = 0f;
    private float spinAngle = 0f;

    private ValueAnimator spin;
    private ValueAnimator draw;
    private ValueAnimator pop;
    private ValueAnimator shake;
    private ValueAnimator tint;

    StatusIcon(Context c) {
        super(c);
        float d = c.getResources().getDisplayMetrics().density;
        stroke = 2.2f * d;
        shakeAmp = 4f * d;
        for (Paint p : new Paint[]{ring, arcPaint, mark}) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(stroke);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
        }
        dot.setStyle(Paint.Style.FILL);
        color = colorFor(c, BUSY);
        applyColor(color);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    static int colorFor(Context c, int type) {
        int res = type == OK ? R.color.ok : type == ERR ? R.color.bad : R.color.accent;
        return c.getResources().getColor(res, c.getTheme());
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int def = Math.round(24f * getResources().getDisplayMetrics().density);
        setMeasuredDimension(resolveSize(def, wSpec), resolveSize(def, hSpec));
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        float pad = stroke / 2f + 0.5f;
        box.set(pad, pad, w - pad, h - pad);
        buildCheck(w, h);
    }

    private void buildCheck(int w, int h) {
        checkFull.reset();
        checkFull.moveTo(w * 0.29f, h * 0.53f);
        checkFull.lineTo(w * 0.44f, h * 0.67f);
        checkFull.lineTo(w * 0.72f, h * 0.36f);
        measure.setPath(checkFull, false);
    }

    int type() {
        return type;
    }

    /** Sets the glyph and its colour; call {@link #startDraw()} afterwards to play it. */
    void setType(int t) {
        stopAll();
        type = t;
        applyColor(colorFor(getContext(), t));
        resetState();
        invalidate();
    }

    void setColorOverride(int c) {
        applyColor(c);
        invalidate();
    }

    private void applyColor(int c) {
        color = c;
        ring.setColor(c);
        ring.setAlpha(51);
        arcPaint.setColor(c);
        mark.setColor(c);
        dot.setColor(c);
    }

    private void resetState() {
        spinAngle = 0f;
        arcStart = -90f;
        arcSweep = 0f;
        markAlpha = 0f;
        checkFrac = 0f;
        setScaleX(1f);
        setScaleY(1f);
        setTranslationX(0f);
    }

    /** Plays the animation for the current type (spin for BUSY, drawing for the others). */
    void startDraw() {
        stopAll();
        resetState();
        boolean anim = Fx.motion(getContext());
        if (type == BUSY) {
            arcSweep = SPIN_SWEEP;
            if (anim) startSpin();
            invalidate();
            return;
        }
        if (!anim) {
            finish();
            invalidate();
            return;
        }
        setScaleX(0.4f);
        setScaleY(0.4f);
        pop = ValueAnimator.ofFloat(0.4f, 1f);
        pop.setDuration(POP_MS);
        pop.setInterpolator(new OvershootInterpolator(3f));
        pop.addUpdateListener(a -> {
            float s = (float) a.getAnimatedValue();
            setScaleX(s);
            setScaleY(s);
        });
        pop.start();
        draw = ValueAnimator.ofFloat(0f, 1f);
        draw.setDuration(DRAW_MS);
        draw.setInterpolator(new DecelerateInterpolator());
        draw.addUpdateListener(a -> {
            float p = (float) a.getAnimatedValue();
            applyProgress(p);
            invalidate();
        });
        draw.start();
        if (type == ERR) startShake();
    }

    private void applyProgress(float p) {
        float ringP = Math.min(1f, p / 0.55f);
        float tailP = Math.max(0f, (p - 0.45f) / 0.55f);
        arcStart = -90f;
        arcSweep = 360f * ringP;
        if (type == OK) {
            checkFrac = tailP;
            markAlpha = 1f;
        } else {
            checkFrac = 0f;
            markAlpha = tailP;
        }
    }

    private void finish() {
        arcStart = -90f;
        arcSweep = 360f;
        checkFrac = 1f;
        markAlpha = 1f;
    }

    private void startSpin() {
        spin = ValueAnimator.ofFloat(0f, 360f);
        spin.setDuration(SPIN_MS);
        spin.setInterpolator(new LinearInterpolator());
        spin.setRepeatCount(ValueAnimator.INFINITE);
        spin.addUpdateListener(a -> {
            spinAngle = (float) a.getAnimatedValue();
            arcStart = -90f + spinAngle;
            invalidate();
        });
        spin.start();
    }

    private void startShake() {
        if (shake != null && shake.isRunning()) return;
        if (!Fx.motion(getContext())) return;
        shake = ValueAnimator.ofFloat(0f, 1f);
        shake.setDuration(SHAKE_MS);
        shake.setInterpolator(new LinearInterpolator());
        shake.addUpdateListener(a -> {
            float t = (float) a.getAnimatedValue();
            setTranslationX((float) Math.sin(t * 4 * 2 * Math.PI) * shakeAmp * (1f - t));
        });
        shake.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                setTranslationX(0f);
            }
        });
        shake.start();
    }

    /** Goes from spinning to a drawn check or exclamation mark without restarting the view. */
    void morph(int to) {
        if (to == BUSY || type != BUSY) {
            setType(to);
            startDraw();
            return;
        }
        final int from = color;
        final int target = colorFor(getContext(), to);
        type = to;
        if (!Fx.motion(getContext())) {
            stopAll();
            applyColor(target);
            finish();
            invalidate();
            return;
        }
        final float a0 = arcStart;
        final float s0 = arcSweep <= 0f ? SPIN_SWEEP : arcSweep;
        if (spin != null) {
            spin.cancel();
            spin = null;
        }
        float delta = ((-90f - a0) % 360f + 360f) % 360f;
        if (delta > 180f) delta -= 360f;
        final float dEnd = delta;
        markAlpha = 0f;
        checkFrac = 0f;
        if (draw != null) draw.cancel();
        draw = ValueAnimator.ofFloat(0f, 1f);
        draw.setDuration(DRAW_MS);
        draw.setInterpolator(new DecelerateInterpolator());
        final ArgbEvaluator ev = new ArgbEvaluator();
        draw.addUpdateListener(a -> {
            float p = (float) a.getAnimatedValue();
            float e = Math.min(1f, p / 0.55f);
            float tailP = Math.max(0f, (p - 0.45f) / 0.55f);
            arcStart = a0 + dEnd * e;
            arcSweep = s0 + (360f - s0) * e;
            applyColor((Integer) ev.evaluate(Math.min(1f, p / 0.4f), from, target));
            if (type == OK) {
                checkFrac = tailP;
                markAlpha = 1f;
            } else {
                markAlpha = tailP;
            }
            invalidate();
        });
        draw.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (type == ERR) startShake();
            }
        });
        draw.start();
    }

    private void stopAll() {
        for (ValueAnimator a : new ValueAnimator[]{spin, draw, pop, shake, tint}) {
            if (a != null) a.cancel();
        }
        spin = draw = pop = shake = tint = null;
        setTranslationX(0f);
    }

    @Override
    protected void onDetachedFromWindow() {
        stopAll();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas c) {
        c.drawOval(box, ring);
        if (arcSweep > 0f) {
            arcPaint.setAlpha(255);
            c.drawArc(box, arcStart, Math.min(360f, arcSweep), false, arcPaint);
        }
        float w = getWidth();
        float h = getHeight();
        int a = Math.round(255f * markAlpha);
        if (type == OK) {
            if (checkFrac > 0f) {
                checkPart.reset();
                measure.setPath(checkFull, false);
                measure.getSegment(0f, measure.getLength() * checkFrac, checkPart, true);
                mark.setAlpha(255);
                c.drawPath(checkPart, mark);
            }
        } else if (type == ERR) {
            if (a > 0) {
                mark.setAlpha(a);
                dot.setAlpha(a);
                c.drawLine(w * 0.5f, h * 0.29f, w * 0.5f, h * 0.55f, mark);
                c.drawCircle(w * 0.5f, h * 0.71f, stroke * 0.62f, dot);
            }
        } else if (type == INFO) {
            if (a > 0) {
                mark.setAlpha(a);
                dot.setAlpha(a);
                c.drawCircle(w * 0.5f, h * 0.30f, stroke * 0.62f, dot);
                c.drawLine(w * 0.5f, h * 0.45f, w * 0.5f, h * 0.70f, mark);
            }
        }
    }
}
