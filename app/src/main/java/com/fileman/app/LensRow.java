package com.fileman.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.widget.LinearLayout;

import androidx.dynamicanimation.animation.FloatPropertyCompat;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;

/**
 * The tab row with a liquid lens. At rest the lens is a pill under the chosen tab. Touch the bar and the lens lifts:
 * it grows past the capsule on every side, follows the finger left and right, magnifies the icons it passes, and on
 * release settles on the nearest tab and opens it. Moving to another tab springs the lens across, stretching.
 */
final class LensRow extends LinearLayout {
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sheen = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private final float density;
    private final boolean dark;
    private View target;
    private float cx = -1f, grow, speed, lensWidth;
    private boolean down;
    private int hovering = -1;
    private SpringAnimation travel, lift;

    private static final FloatPropertyCompat<LensRow> CENTER = new FloatPropertyCompat<LensRow>("lensCenter") {
        @Override
        public float getValue(LensRow v) {
            return v.cx;
        }

        @Override
        public void setValue(LensRow v, float value) {
            v.cx = value;
            v.magnify();
            v.invalidate();
        }
    };
    private static final FloatPropertyCompat<LensRow> GROW = new FloatPropertyCompat<LensRow>("lensGrow") {
        @Override
        public float getValue(LensRow v) {
            return v.grow;
        }

        @Override
        public void setValue(LensRow v, float value) {
            v.grow = value;
            v.magnify();
            v.invalidate();
        }
    };

    LensRow(Context c) {
        super(c);
        setWillNotDraw(false);
        setClipChildren(false);
        setClipToPadding(false);
        density = c.getResources().getDisplayMetrics().density;
        dark = Glass.dark(c);
        rim.setStyle(Paint.Style.STROKE);
        rim.setStrokeWidth(Math.max(1f, density));
    }

    private static float middle(View v) {
        return v.getLeft() + v.getWidth() / 2f;
    }

    /** Puts the lens on a tab without motion (where the previous screen left it). */
    void place(View child) {
        if (child == null || child.getWidth() == 0) return;
        target = child;
        cx = middle(child);
        lensWidth = child.getWidth();
        invalidate();
    }

    /** Sends the lens to a tab; null hides it (search has its own button). */
    void select(final View child) {
        target = child;
        if (travel != null) travel.cancel();
        if (child == null) {
            cx = -1f;
            invalidate();
            return;
        }
        if (child.getWidth() == 0) {
            post(() -> {
                if (target == child && child.getWidth() > 0) select(child);
            });
            return;
        }
        lensWidth = child.getWidth();
        moveTo(middle(child));
    }

    private void moveTo(float to) {
        if (cx < 0 || !Fx.motion(getContext()) || Fx.tier(getContext()) == Fx.TIER_LITE) {
            cx = to;
            speed = 0;
            magnify();
            invalidate();
            return;
        }
        if (travel != null) travel.cancel();
        travel = new SpringAnimation(this, CENTER);
        travel.setSpring(new SpringForce(to).setStiffness(420f).setDampingRatio(0.72f));
        travel.addUpdateListener((a, value, velocity) -> speed = velocity);
        travel.addEndListener((a, canceled, value, velocity) -> {
            speed = 0;
            invalidate();
        });
        travel.start();
    }

    private void lift(boolean up) {
        if (lift != null) lift.cancel();
        if (!Fx.motion(getContext()) || Fx.tier(getContext()) == Fx.TIER_LITE) {
            grow = up ? 1f : 0f;
            magnify();
            invalidate();
            return;
        }
        lift = new SpringAnimation(this, GROW);
        lift.setSpring(new SpringForce(up ? 1f : 0f).setStiffness(520f).setDampingRatio(0.62f));
        lift.start();
    }

    /** Icons near the lens swell a little, like glass magnifying what it sits on. */
    private void magnify() {
        for (int i = 0; i < getChildCount(); i++) {
            View ch = getChildAt(i);
            float reach = Math.abs(cx - middle(ch)) / Math.max(1f, ch.getWidth());
            float s = 1f + 0.22f * grow * Math.max(0f, 1f - reach);
            ch.setScaleX(s);
            ch.setScaleY(s);
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (cx < 0) return;
        float stretch = Math.min(lensWidth * 0.45f, Math.abs(speed) * 0.035f);
        float wide = lensWidth * (1f + 0.34f * grow) + stretch;
        float over = 9f * density * grow;   // how far the lifted lens stands out of the capsule, top and bottom
        float squash = stretch * 0.08f;
        box.set(cx - wide / 2f, getPaddingTop() + squash - over, cx + wide / 2f, getHeight() - getPaddingBottom() - squash + over);
        float r = box.height() / 2f;
        fill.setColor(dark ? 0x26FFFFFF : 0x14000000);
        canvas.drawRoundRect(box, r, r, fill);
        if (grow > 0.01f) {
            int a = Math.round(255 * grow);
            sheen.setShader(new LinearGradient(0, box.top, 0, box.bottom,
                    new int[]{(Math.round(0x50 * grow) << 24) | 0xFFFFFF, (Math.round(0x10 * grow) << 24) | 0xFFFFFF,
                            (Math.round(0x1E * grow) << 24) | 0xFFFFFF}, new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRoundRect(box, r, r, sheen);
            rim.setColor((Math.round((dark ? 0x80 : 0x40) * grow) << 24) | (dark ? 0xFFFFFF : 0x000000));
        } else {
            rim.setColor(dark ? 0x40FFFFFF : 0x14000000);
        }
        canvas.drawRoundRect(box, r, r, rim);
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        if (ev.getActionMasked() == MotionEvent.ACTION_DOWN && getChildCount() > 0) {
            getParent().requestDisallowInterceptTouchEvent(true);
            return true;   // the lens handles the bar: a tap, a hold and a drag are one gesture
        }
        return false;
    }

    private int nearest(float x) {
        int best = -1;
        float d = Float.MAX_VALUE;
        for (int i = 0; i < getChildCount(); i++) {
            float k = Math.abs(middle(getChildAt(i)) - x);
            if (k < d) {
                d = k;
                best = i;
            }
        }
        return best;
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        if (getChildCount() == 0) return false;
        float first = middle(getChildAt(0)), last = middle(getChildAt(getChildCount() - 1));
        float lo = Math.min(first, last) - lensWidth * 0.12f, hi = Math.max(first, last) + lensWidth * 0.12f;
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                down = true;
                hovering = nearest(ev.getX());
                if (lensWidth <= 0) lensWidth = getChildAt(0).getWidth();
                if (cx < 0) cx = middle(getChildAt(hovering));
                moveTo(middle(getChildAt(hovering)));
                lift(true);
                performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!down) return true;
                if (travel != null && travel.isRunning()) travel.cancel();
                float x = Math.max(lo, Math.min(hi, ev.getX()));
                speed = (x - cx) * 40f;
                cx = x;
                int n = nearest(x);
                if (n != hovering) {
                    hovering = n;
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                }
                magnify();
                invalidate();
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (!down) return true;
                down = false;
                speed = 0;
                lift(false);
                View pick = hovering >= 0 ? getChildAt(hovering) : null;
                if (ev.getActionMasked() == MotionEvent.ACTION_UP && pick != null) {
                    select(pick);
                    pick.performClick();
                } else {
                    select(target);
                }
                return true;
            default:
                return true;
        }
    }
}
