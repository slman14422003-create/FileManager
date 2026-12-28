package com.fileman.app;

import android.content.Context;
import android.graphics.BlendMode;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Region;
import android.graphics.RenderNode;
import android.os.Build;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.LinearLayout;

import androidx.dynamicanimation.animation.FloatPropertyCompat;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;

final class LensRow extends LinearLayout {
    private static final float ZOOM = 1.2f;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sheen = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private final Path shape = new Path();
    private final int[] here = new int[2], there = new int[2];
    private final float density;
    private final boolean dark;
    private final int slop;
    private View target;
    private float cx = -1f, grow, speed, lensWidth, downX, downY;
    private boolean pressed, lifted;
    private int hovering = -1;
    private SpringAnimation travel, lift;
    private GlassSource backdrop;
    private Object node;
    private int effectKey;

    private final Runnable hold = this::raise;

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
    private static final FloatPropertyCompat<LensRow> GROW = new FloatPropertyCompat<LensRow>("lensGrow") {
        @Override
        public float getValue(LensRow v) {
            return v.grow;
        }

        @Override
        public void setValue(LensRow v, float value) {
            v.grow = value;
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
        slop = ViewConfiguration.get(c).getScaledTouchSlop();
        rim.setStyle(Paint.Style.STROKE);
        rim.setStrokeWidth(Math.max(1f, density));
    }

    private static float middle(View v) {
        return v.getLeft() + v.getWidth() / 2f;
    }

    void place(View child) {
        if (child == null || child.getWidth() == 0) return;
        if (travel != null) travel.cancel();
        target = child;
        cx = middle(child);
        lensWidth = child.getWidth();
        invalidate();
    }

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

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (visibility == VISIBLE && target != null) post(() -> place(target));
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        if (changed && target != null && !pressed) place(target);
    }

    private boolean still() {
        return !Fx.motion(getContext()) || Fx.tier(getContext()) == Fx.TIER_LITE;
    }

    private void moveTo(float to) {
        if (cx < 0 || still()) {
            cx = to;
            speed = 0;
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

    private void lens(boolean up) {
        if (lift != null) lift.cancel();
        if (still()) {
            grow = up ? 1f : 0f;
            invalidate();
            return;
        }
        lift = new SpringAnimation(this, GROW);
        lift.setMinimumVisibleChange(0.002f);
        lift.setSpring(new SpringForce(up ? 1f : 0f).setStiffness(520f).setDampingRatio(up ? 0.62f : 1f));
        lift.start();
    }

    private void measureLens() {
        float stretch = Math.min(lensWidth * 0.4f, Math.abs(speed) * 0.03f);
        float wide = lensWidth * (1f + 0.22f * grow) + stretch;
        float over = 11f * density * grow;
        float squash = stretch * 0.08f;
        box.set(cx - wide / 2f, getPaddingTop() + squash - over, cx + wide / 2f,
                getHeight() - getPaddingBottom() - squash + over);
        shape.reset();
        float r = box.height() / 2f;
        shape.addRoundRect(box, r, r, Path.Direction.CW);
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        if (cx < 0) {
            super.dispatchDraw(canvas);
            return;
        }
        measureLens();
        float r = box.height() / 2f;
        if (grow <= 0.02f) {
            fill.setColor(dark ? 0x26FFFFFF : 0x14000000);
            canvas.drawRoundRect(box, r, r, fill);
            rim.setShader(null);
            rim.setColor(dark ? 0x40FFFFFF : 0x14000000);
            canvas.drawRoundRect(box, r, r, rim);
            super.dispatchDraw(canvas);
            return;
        }
        int save = canvas.save();
        if (Build.VERSION.SDK_INT >= 26) canvas.clipOutPath(shape);
        else canvas.clipPath(shape, Region.Op.DIFFERENCE);
        super.dispatchDraw(canvas);
        canvas.restoreToCount(save);
        drawGlass(canvas, r);
    }

    private void drawGlass(Canvas canvas, float r) {
        save:
        {
            if (Build.VERSION.SDK_INT >= 31 && canvas.isHardwareAccelerated() && Glass.live(getContext())) {
                drawRefracted(canvas, r);
                break save;
            }
            int s = canvas.save();
            canvas.clipPath(shape);
            fill.setColor(dark ? 0x33FFFFFF : 0x1F000000);
            canvas.drawRect(box, fill);
            magnified(canvas);
            canvas.restoreToCount(s);
        }
        canvas.save();
        canvas.translate(box.left, box.top);
        float w = box.width(), h = box.height();
        sheen.setShader(GlassFx.sheen(h, dark));
        sheen.setAlpha(Math.min(255, Math.round(255 * grow)));
        canvas.drawRoundRect(0, 0, w, h, r, r, sheen);
        rim.setColor(0xFFFFFFFF);
        rim.setShader(GlassFx.rim(w, h, r, dark, canvas.isHardwareAccelerated()));
        rim.setAlpha(Math.min(255, Math.round(255 * grow)));
        if (Build.VERSION.SDK_INT >= 29) rim.setBlendMode(dark ? BlendMode.PLUS : BlendMode.SRC_OVER);
        float in = rim.getStrokeWidth() / 2f;
        canvas.drawRoundRect(in, in, w - in, h - in, r, r, rim);
        if (!dark) {
            rim.setShader(null);
            rim.setColor(0x26000000);
            if (Build.VERSION.SDK_INT >= 29) rim.setBlendMode(BlendMode.SRC_OVER);
            canvas.drawRoundRect(in, in, w - in, h - in, r, r, rim);
        }
        rim.setAlpha(255);
        if (Build.VERSION.SDK_INT >= 29) rim.setBlendMode(null);
        canvas.restore();
    }

    private void magnified(Canvas canvas) {
        float z = 1f + (ZOOM - 1f) * Math.min(1f, grow);
        int s = canvas.save();
        canvas.scale(z, z, box.centerX(), box.centerY());
        long time = getDrawingTime();
        for (int i = 0; i < getChildCount(); i++) drawChild(canvas, getChildAt(i), time);
        canvas.restoreToCount(s);
    }

    private GlassSource backdrop() {
        if (backdrop == null || !backdrop.isAttachedToWindow()) backdrop = find(getRootView());
        return backdrop;
    }

    private static GlassSource find(View v) {
        if (v instanceof GlassSource) return (GlassSource) v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                GlassSource s = find(g.getChildAt(i));
                if (s != null) return s;
            }
        }
        return null;
    }

    @android.annotation.TargetApi(31)
    private void drawRefracted(Canvas canvas, float r) {
        if (node == null) node = new RenderNode("lens");
        RenderNode n = (RenderNode) node;
        int w = Math.max(1, Math.round(box.width())), h = Math.max(1, Math.round(box.height()));
        int left = Math.round(box.left), top = Math.round(box.top);
        n.setPosition(left, top, left + w, top + h);
        int quality = Glass.quality(getContext());
        int key = (w * 31 + h) * 31 + quality;
        if (key != effectKey) {
            effectKey = key;
            n.setRenderEffect(GlassFx.glass(w, h, h / 2f, density, 0.4f, 16f, quality));
        }
        GlassSource src = backdrop();
        Canvas rec = n.beginRecording();
        try {
            rec.drawColor(Ui.color(getContext(), R.color.bg));
            if (src != null && src.node != null) {
                getLocationInWindow(here);
                src.getLocationInWindow(there);
                rec.save();
                rec.translate(there[0] - here[0] - left, there[1] - here[1] - top);
                rec.drawRenderNode(src.node);
                rec.restore();
            }
            rec.drawColor(Glass.tint(getContext(), Ui.color(getContext(), R.color.surface)));
            rec.drawColor(dark ? 0x1FFFFFFF : 0x0D000000);
            rec.translate(-left, -top);
            magnified(rec);
        } finally {
            n.endRecording();
        }
        int s = canvas.save();
        canvas.clipPath(shape);
        canvas.drawRenderNode(n);
        canvas.restoreToCount(s);
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        return getChildCount() > 0;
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

    private float clamp(float x) {
        float first = middle(getChildAt(0)), last = middle(getChildAt(getChildCount() - 1));
        return Math.max(Math.min(first, last), Math.min(Math.max(first, last), x));
    }

    private void raise() {
        if (!pressed) return;
        lifted = true;
        hovering = nearest(downX);
        if (lensWidth <= 0) lensWidth = getChildAt(0).getWidth();
        if (cx < 0) cx = middle(getChildAt(hovering));
        moveTo(clamp(downX));
        lens(true);
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
    }

    private void release() {
        pressed = false;
        removeCallbacks(hold);
        if (lifted) {
            lifted = false;
            speed = 0;
            lens(false);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        release();
        super.onDetachedFromWindow();
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        if (getChildCount() == 0) return false;
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                getParent().requestDisallowInterceptTouchEvent(true);
                pressed = true;
                lifted = false;
                downX = ev.getX();
                downY = ev.getY();
                postDelayed(hold, Math.min(350, ViewConfiguration.getLongPressTimeout()));
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!pressed) return true;
                if (!lifted) {
                    if (Math.abs(ev.getX() - downX) > slop || Math.abs(ev.getY() - downY) > slop) release();
                    return true;
                }
                if (travel != null && travel.isRunning()) travel.cancel();
                float x = clamp(ev.getX());
                speed = (x - cx) * 40f;
                cx = x;
                int n = nearest(x);
                if (n != hovering) {
                    hovering = n;
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                }
                invalidate();
                return true;
            case MotionEvent.ACTION_UP: {
                if (!pressed) return true;
                boolean dragged = lifted;
                View pick = getChildAt(dragged ? hovering : nearest(ev.getX()));
                release();
                if (dragged && target != null) select(target);
                if (pick != null) pick.performClick();
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                release();
                if (target != null) select(target);
                return true;
            default:
                return true;
        }
    }
}
