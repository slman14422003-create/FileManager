package com.fileman.app;

import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;

import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.dynamicanimation.animation.DynamicAnimation;
import androidx.dynamicanimation.animation.SpringForce;

/**
 * Interactive swipe-back from the leading edge, like iOS: the screen follows the finger, and on release it either
 * slides away (the screen's own back handling runs) or springs back. Only the content view's translation moves, so
 * it costs almost nothing on weak devices. The strip starts after the system's own back-gesture inset.
 */
final class SwipeBack {
    private final BaseActivity act;
    private final int slop;
    private final float zone;
    private boolean tracking, dragging;
    private float downX, downY, offset, width;
    private int dir = 1;
    private VelocityTracker vt;
    private View page;

    SwipeBack(BaseActivity a) {
        act = a;
        slop = ViewConfiguration.get(a).getScaledTouchSlop();
        zone = Ui.dp(a, 40);
    }

    boolean isDragging() {
        return dragging;
    }

    /** Returns true while the gesture is ours: the caller then keeps the event away from the views. */
    boolean handle(MotionEvent ev) {
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                start(ev);
                return false;
            case MotionEvent.ACTION_MOVE:
                return move(ev);
            case MotionEvent.ACTION_UP:
                return end(ev, false);
            case MotionEvent.ACTION_CANCEL:
                return end(ev, true);
            default:
                if (!dragging) drop();   // a second finger: not a back swipe
                return dragging;
        }
    }

    private void drop() {
        tracking = false;
        if (vt != null) {
            vt.recycle();
            vt = null;
        }
    }

    private void start(MotionEvent ev) {
        dragging = false;
        drop();
        if (!act.swipeBackEnabled()) return;
        View decor = act.getWindow().getDecorView();
        width = decor.getWidth();
        if (width <= 0) return;
        boolean rtl = decor.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        float gesture = 0f;
        WindowInsetsCompat wi = ViewCompat.getRootWindowInsets(decor);
        if (wi != null) {
            Insets g = wi.getInsets(WindowInsetsCompat.Type.systemGestures());
            gesture = rtl ? g.right : g.left;
        }
        float x = ev.getRawX();
        float fromEdge = rtl ? width - x : x;
        if (fromEdge < gesture || fromEdge > gesture + zone) return;
        page = act.findViewById(android.R.id.content);
        if (page == null) return;
        dir = rtl ? -1 : 1;
        downX = ev.getRawX();
        downY = ev.getRawY();
        tracking = true;
        vt = VelocityTracker.obtain();
        vt.addMovement(ev);
    }

    private boolean move(MotionEvent ev) {
        if (!tracking && !dragging) return false;
        if (vt != null) vt.addMovement(ev);
        float dx = (ev.getRawX() - downX) * dir;
        float dy = Math.abs(ev.getRawY() - downY);
        if (!dragging) {
            if (dy > slop && dy > dx) {   // a vertical scroll wins
                drop();
                return false;
            }
            if (dx > slop * 2 && dx > dy * 1.5f) {
                dragging = true;
                Fx.cancel(page);
            } else {
                return false;
            }
        }
        offset = Math.max(0f, Math.min(dx, width));
        page.setTranslationX(offset * dir);
        return true;
    }

    private boolean end(MotionEvent ev, boolean canceled) {
        if (!dragging) {
            drop();
            return false;
        }
        float vx = 0f;
        if (vt != null) {
            vt.addMovement(ev);
            vt.computeCurrentVelocity(1000);
            vx = vt.getXVelocity() * dir;
        }
        dragging = false;
        drop();
        boolean done = !canceled && (offset > width * 0.33f || vx > Ui.dp(act, 700));
        if (done) complete(); else restore(vx);
        return true;
    }

    private void complete() {
        final View p = page;
        p.animate().translationX(dir * width).setDuration(Fx.dur(act, 200L)).setInterpolator(Motion.OUT)
                .withEndAction(() -> {
                    act.swipeFinishing(true);
                    try {
                        act.getOnBackPressedDispatcher().onBackPressed();
                    } finally {
                        act.swipeFinishing(false);
                    }
                    if (!act.isFinishing()) restore(0f);   // the screen handled back itself (closed a panel, went up a folder)
                }).start();
    }

    private void restore(float vx) {
        if (page == null) return;
        Fx.spring(page, DynamicAnimation.TRANSLATION_X, 0f, vx * dir, SpringForce.STIFFNESS_MEDIUM, 0.9f);
    }
}
