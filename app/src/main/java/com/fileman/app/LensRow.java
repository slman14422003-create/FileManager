package com.fileman.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.LinearLayout;

import androidx.dynamicanimation.animation.FloatPropertyCompat;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;

/**
 * The tab row with a liquid lens under the chosen tab. The lens springs to a new tab, stretching while it travels,
 * and can be picked up and dragged along the bar; letting go opens the tab under it.
 */
final class LensRow extends LinearLayout {
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private final int slop;
    private View target;
    private float cx = -1f, lensWidth, speed, downX, lastX;
    private long lastAt;
    private boolean dragging;
    private SpringAnimation spring;

    private static final FloatPropertyCompat<LensRow> CENTER = new FloatPropertyCompat<LensRow>("lensCenter") {
        @Override
        public float getValue(LensRow v) {
            return v.cx;
        }

        @Override
        public void setValue(LensRow v, float value) {
            v.cx = value;
            v.invalidate();
        }
    };

    LensRow(Context c) {
        super(c);
        setWillNotDraw(false);
        slop = ViewConfiguration.get(c).getScaledTouchSlop();
        boolean dark = Glass.dark(c);
        fill.setColor(dark ? 0x2EFFFFFF : 0x16000000);
        rim.setStyle(Paint.Style.STROKE);
        rim.setStrokeWidth(Math.max(1f, c.getResources().getDisplayMetrics().density));
        rim.setColor(dark ? 0x40FFFFFF : 0x14000000);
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
        if (spring != null) spring.cancel();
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
        float to = middle(child);
        lensWidth = child.getWidth();
        if (cx < 0 || !Fx.motion(getContext()) || Fx.tier(getContext()) == Fx.TIER_LITE) {
            cx = to;
            speed = 0;
            invalidate();
            return;
        }
        spring = new SpringAnimation(this, CENTER);
        spring.setSpring(new SpringForce(to).setStiffness(420f).setDampingRatio(0.72f));
        spring.addUpdateListener((a, value, velocity) -> speed = velocity);
        spring.addEndListener((a, canceled, value, velocity) -> {
            speed = 0;
            invalidate();
        });
        spring.start();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (cx < 0) return;
        float stretch = Math.min(lensWidth * 0.45f, Math.abs(speed) * 0.035f);
        float grow = dragging ? getResources().getDisplayMetrics().density * 3f : 0f;
        float half = (lensWidth + stretch) / 2f + grow;
        float squash = stretch * 0.08f;
        box.set(cx - half, getPaddingTop() + squash - grow, cx + half, getHeight() - getPaddingBottom() - squash + grow);
        float r = box.height() / 2f;
        canvas.drawRoundRect(box, r, r, fill);
        canvas.drawRoundRect(box, r, r, rim);
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        if (ev.getActionMasked() == MotionEvent.ACTION_DOWN) {
            downX = lastX = ev.getX();
            lastAt = ev.getEventTime();
            dragging = false;
        } else if (ev.getActionMasked() == MotionEvent.ACTION_MOVE && Math.abs(ev.getX() - downX) > slop) {
            dragging = true;
            if (spring != null) spring.cancel();
            getParent().requestDisallowInterceptTouchEvent(true);
            return true;
        }
        return false;
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        if (!dragging || getChildCount() == 0) return super.onTouchEvent(ev);
        int action = ev.getActionMasked();
        if (action == MotionEvent.ACTION_MOVE) {
            float a = middle(getChildAt(0)), b = middle(getChildAt(getChildCount() - 1));
            float x = Math.max(Math.min(a, b), Math.min(Math.max(a, b), ev.getX()));
            long dt = Math.max(1, ev.getEventTime() - lastAt);
            speed = (ev.getX() - lastX) * 1000f / dt;
            lastX = ev.getX();
            lastAt = ev.getEventTime();
            if (lensWidth <= 0) lensWidth = getChildAt(0).getWidth();
            cx = x;
            invalidate();
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            dragging = false;
            speed = 0;
            View nearest = null;
            float best = Float.MAX_VALUE;
            for (int i = 0; i < getChildCount(); i++) {
                float d = Math.abs(middle(getChildAt(i)) - cx);
                if (d < best) {
                    best = d;
                    nearest = getChildAt(i);
                }
            }
            if (action == MotionEvent.ACTION_UP && nearest != null && nearest != target) {
                select(nearest);
                nearest.performClick();
            } else {
                select(target);
            }
        }
        return true;
    }
}
