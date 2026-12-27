package com.fileman.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.RenderNode;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.view.View;
import android.widget.FrameLayout;

/**
 * The content that glass looks through. It records its children into a render node, which each pane redraws
 * blurred: the GPU reuses the recorded list, nothing is copied or read back. Panes must not sit inside it.
 */
final class GlassSource extends FrameLayout {
    RenderNode node;
    private boolean dirty = true;

    GlassSource(Context c) {
        super(c);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) node = new RenderNode("glass-source");
    }

    int ground() {
        return getBackground() instanceof ColorDrawable ? ((ColorDrawable) getBackground()).getColor() : 0;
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
