package com.fileman.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.text.Layout;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.ViewConfiguration;
import android.widget.OverScroller;

import androidx.appcompat.widget.AppCompatEditText;

public final class FlingEditText extends AppCompatEditText {
    private final OverScroller fling;
    private final Paint thumb = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float density;
    private final int slop, minVelocity, maxVelocity;
    private VelocityTracker tracker;
    private float downX, downY;
    private boolean moved, grabbing;

    public FlingEditText(Context c, AttributeSet attrs) {
        super(c, attrs);
        fling = new OverScroller(c);
        ViewConfiguration v = ViewConfiguration.get(c);
        slop = v.getScaledTouchSlop();
        minVelocity = v.getScaledMinimumFlingVelocity();
        maxVelocity = v.getScaledMaximumFlingVelocity();
        density = c.getResources().getDisplayMetrics().density;
    }

    private int range() {
        Layout l = getLayout();
        if (l == null) return 0;
        return Math.max(0, l.getHeight() - (getHeight() - getTotalPaddingTop() - getTotalPaddingBottom()));
    }

    private boolean longText() {
        return range() > getHeight() * 2;
    }

    private float thumbLength() {
        return 56f * density;
    }

    private float thumbTop() {
        return 8f * density + (getHeight() - thumbLength() - 16f * density) * Math.min(1f, getScrollY() / (float) Math.max(1, range()));
    }

    private void dragThumb(float y) {
        float track = Math.max(1f, getHeight() - thumbLength() - 16f * density);
        float part = Math.max(0f, Math.min(1f, (y - thumbLength() / 2f - 8f * density) / track));
        scrollTo(getScrollX(), Math.round(part * range()));
        invalidate();
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        int action = ev.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            fling.forceFinished(true);
            downX = ev.getX();
            downY = ev.getY();
            moved = false;
            float top = thumbTop();
            grabbing = longText() && ev.getX() > getWidth() - 28f * density
                    && ev.getY() > top - 12f * density && ev.getY() < top + thumbLength() + 12f * density;
            if (tracker == null) tracker = VelocityTracker.obtain();
            else tracker.clear();
        }
        if (grabbing) {
            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) grabbing = false;
            else dragThumb(ev.getY());
            invalidate();
            return true;
        }
        if (tracker != null) tracker.addMovement(ev);
        if (action == MotionEvent.ACTION_MOVE
                && (Math.abs(ev.getY() - downY) > slop || Math.abs(ev.getX() - downX) > slop)) {
            moved = true;
        }
        boolean handled = super.onTouchEvent(ev);
        if (action == MotionEvent.ACTION_UP && moved && tracker != null && getSelectionStart() == getSelectionEnd()) {
            tracker.computeCurrentVelocity(1000, maxVelocity);
            float vy = tracker.getYVelocity();
            if (Math.abs(vy) > minVelocity && Math.abs(ev.getY() - downY) > Math.abs(ev.getX() - downX)) {
                fling.fling(0, getScrollY(), 0, Math.round(-vy), 0, 0, 0, range());
                postInvalidateOnAnimation();
            }
        }
        return handled;
    }

    @Override
    public void computeScroll() {
        super.computeScroll();
        if (fling != null && fling.computeScrollOffset()) {
            scrollTo(getScrollX(), fling.getCurrY());
            postInvalidateOnAnimation();
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (!longText()) return;
        thumb.setColor(Ui.color(getContext(), R.color.accent));
        thumb.setAlpha(grabbing ? 255 : 150);
        float wide = (grabbing ? 8f : 5f) * density;
        float right = getScrollX() + getWidth() - 4f * density;
        float top = getScrollY() + thumbTop();
        canvas.drawRoundRect(right - wide, top, right, top + thumbLength(), wide / 2f, wide / 2f, thumb);
    }

    @Override
    protected void onDetachedFromWindow() {
        fling.forceFinished(true);
        if (tracker != null) {
            tracker.recycle();
            tracker = null;
        }
        super.onDetachedFromWindow();
    }
}
