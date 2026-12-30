package com.fileman.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.RenderNode;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.view.View;
import android.widget.FrameLayout;

final class GlassSource extends FrameLayout {
    RenderNode node;
    private boolean dirty = true;

    GlassSource(Context c) {
        super(c);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) node = new RenderNode("glass-source");
    }

    int ground() {
        int own = opaque(this);
        if (own == 0 && getChildCount() > 0) own = opaque(getChildAt(0));
        return own != 0 ? own : Glass.ground(getContext());
    }

    private static int opaque(View v) {
        if (!(v.getBackground() instanceof ColorDrawable)) return 0;
        int color = ((ColorDrawable) v.getBackground()).getColor();
        return color >>> 24 == 0xFF ? color : 0;
    }

    @Override
    public void onDescendantInvalidated(View child, View target) {
        dirty = true;
        super.onDescendantInvalidated(child, target);
    }

    @Override
    public void invalidate() {
        dirty = true;
        super.invalidate();
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        if (changed) dirty = true;
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || node == null || getWidth() <= 0 || getHeight() <= 0
                || !canvas.isHardwareAccelerated() || !Glass.live(getContext())) {
            super.dispatchDraw(canvas);
            return;
        }
        if (dirty || node.getWidth() != getWidth() || node.getHeight() != getHeight()) {
            dirty = false;
            node.setPosition(0, 0, getWidth(), getHeight());
            Canvas recording = node.beginRecording();
            try {
                super.dispatchDraw(recording);
            } finally {
                node.endRecording();
            }
        }
        canvas.drawRenderNode(node);
    }
}
