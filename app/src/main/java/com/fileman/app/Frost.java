package com.fileman.app;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.RenderNode;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.view.PixelCopy;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.ImageView;

/**
 * Glass for sheets, dialogs and popup menus. Nothing behind a modal panel moves, so the screen is photographed
 * once, small, and blurred once: the dimmed backdrop and the panel both draw from that picture. It costs a few
 * milliseconds when the panel opens and nothing per frame, on every Android version.
 */
final class Frost {
    private static final float SCALE = 0.25f;

    private Frost() {
    }

    static Activity activityOf(Context c) {
        while (c instanceof ContextWrapper) {
            if (c instanceof Activity) return (Activity) c;
            c = ((ContextWrapper) c).getBaseContext();
        }
        return null;
    }

    /**
     * Turns a panel of a dialog window into frosted glass and blurs the screen behind it. Does nothing on the reduced
     * level (the panel keeps its own solid background). {@code onGlass} runs when the glass is in place.
     */
    static void apply(final View panel, final float corner, final Runnable onGlass) {
        apply(panel, corner, null, true, onGlass);
    }

    /** {@code inset} is l,t,r,b in pixels when the glass sits inside the window; {@code dim} adds the blurred screen behind. */
    static void apply(final View panel, final float corner, final int[] inset, final boolean backdropOn, final Runnable onGlass) {
        if (panel == null) return;
        final View.OnAttachStateChangeListener l = new View.OnAttachStateChangeListener() {
            private View backdrop;
            private boolean open;

            @Override
            public void onViewAttachedToWindow(final View v) {
                final Activity a = activityOf(v.getContext());
                if (a == null || a.isFinishing() || Glass.quality(a) == Glass.FLAT) return;
                final View decor = a.getWindow().getDecorView();
                open = true;
                capture(a, decor, shot -> {
                    if (!open || shot == null || a.isDestroyed()) return;
                    if (backdropOn && decor instanceof ViewGroup) {
                        ImageView back = new ImageView(a);
                        back.setScaleType(ImageView.ScaleType.FIT_XY);
                        back.setImageBitmap(shot);
                        back.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                        back.setAlpha(0f);
                        ((ViewGroup) decor).addView(back, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT));
                        back.animate().alpha(1f).setDuration(Fx.dur(a, Motion.NORMAL)).start();
                        backdrop = back;
                    }
                    Pane pane = new Pane(v, decor, shot, Glass.tint(v.getContext(), Ui.color(v.getContext(), R.color.surface)), corner);
                    v.setBackground(inset == null ? pane
                            : new android.graphics.drawable.InsetDrawable(pane, inset[0], inset[1], inset[2], inset[3]));
                    pane.follow();
                    if (onGlass != null) onGlass.run();
                });
            }

            @Override
            public void onViewDetachedFromWindow(View v) {
                open = false;
                final View b = backdrop;
                backdrop = null;
                if (b != null && b.getParent() instanceof ViewGroup) {
                    b.animate().alpha(0f).setDuration(Fx.dur(b.getContext(), 230L))
                            .withEndAction(() -> {
                                if (b.getParent() instanceof ViewGroup) ((ViewGroup) b.getParent()).removeView(b);
                            }).start();
                }
            }
        };
        panel.addOnAttachStateChangeListener(l);
        if (panel.isAttachedToWindow()) l.onViewAttachedToWindow(panel);
    }

    private interface Ready {
        void run(Bitmap shot);
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static Handler worker;

    private static synchronized Handler worker() {
        if (worker == null) {
            HandlerThread t = new HandlerThread("frost");
            t.start();
            worker = new Handler(t.getLooper());
        }
        return worker;
    }

    private static void capture(Activity a, View decor, Ready ready) {
        int w = Math.round(decor.getWidth() * SCALE);
        int h = Math.round(decor.getHeight() * SCALE);
        if (w <= 8 || h <= 8) return;
        if (Build.VERSION.SDK_INT >= 26) {
            try {
                final Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                PixelCopy.request(a.getWindow(), b, result -> {
                    if (result != PixelCopy.SUCCESS) {
                        MAIN.post(() -> ready.run(snapshot(decor, Ui.color(a, R.color.bg))));
                        return;
                    }
                    blur(b, 2);
                    MAIN.post(() -> ready.run(b));
                }, worker());
                return;
            } catch (Throwable ignored) {
            }
        }
        ready.run(snapshot(decor, Ui.color(a, R.color.bg)));
    }

    private static Bitmap snapshot(View decor, int ground) {
        try {
            int w = Math.round(decor.getWidth() * SCALE);
            int h = Math.round(decor.getHeight() * SCALE);
            if (w <= 8 || h <= 8) return null;
            Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(b);
            c.drawColor(ground);
            c.scale(SCALE, SCALE);
            decor.draw(c);
            blur(b, 2);
            return b;
        } catch (Throwable t) {
            return null;
        }
    }

    /** One box blur, across then down. */
    private static void blur(Bitmap bmp, int r) {
        int w = bmp.getWidth(), h = bmp.getHeight();
        int[] src = new int[w * h];
        int[] out = new int[w * h];
        bmp.getPixels(src, 0, w, 0, 0, w, h);
        for (int pass = 0; pass < 2; pass++) {
            int lines = pass == 0 ? h : w;
            int len = pass == 0 ? w : h;
            int step = pass == 0 ? 1 : w;
            for (int line = 0; line < lines; line++) {
                int start = pass == 0 ? line * w : line;
                int red = 0, green = 0, blue = 0;
                for (int i = -r; i <= r; i++) {
                    int p = src[start + Math.max(0, Math.min(len - 1, i)) * step];
                    red += p >> 16 & 0xFF;
                    green += p >> 8 & 0xFF;
                    blue += p & 0xFF;
                }
                int n = 2 * r + 1;
                for (int i = 0; i < len; i++) {
                    out[start + i * step] = 0xFF000000 | (red / n) << 16 | (green / n) << 8 | (blue / n);
                    int add = src[start + Math.min(len - 1, i + r + 1) * step];
                    int drop = src[start + Math.max(0, i - r) * step];
                    red += (add >> 16 & 0xFF) - (drop >> 16 & 0xFF);
                    green += (add >> 8 & 0xFF) - (drop >> 8 & 0xFF);
                    blue += (add & 0xFF) - (drop & 0xFF);
                }
            }
            int[] swap = src;
            src = out;
            out = swap;
        }
        bmp.setPixels(src, 0, w, 0, 0, w, h);
    }

    /** The panel: the part of the picture behind it, the tint, and the rim light. */
    private static final class Pane extends Drawable {
        private final View panel, decor;
        private final Bitmap shot;
        private final float corner;
        private final Paint picture = new Paint(Paint.FILTER_BITMAP_FLAG);
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint sheen = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int[] at = new int[2], base = new int[2];
        private Object node;
        private int nodeKey;
        private int lastY = Integer.MIN_VALUE;

        Pane(View panel, View decor, Bitmap shot, int tint, float corner) {
            this.panel = panel;
            this.decor = decor;
            this.shot = shot;
            this.corner = corner;
            fill.setColor(tint);
            rim.setStyle(Paint.Style.STROKE);
            rim.setStrokeWidth(Math.max(1f, panel.getResources().getDisplayMetrics().density));
        }

        void follow() {
            panel.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
                @Override
                public boolean onPreDraw() {
                    panel.getLocationOnScreen(at);
                    if (at[1] != lastY) panel.invalidate();
                    return true;
                }
            });
        }

        @Override
        public void draw(Canvas c) {
            Rect b = getBounds();
            if (b.isEmpty()) return;
            panel.getLocationOnScreen(at);
            decor.getLocationOnScreen(base);
            lastY = at[1];
            float r = Math.min(corner, Math.min(b.width(), b.height()) / 2f);
            RectF box = new RectF(b);
            Path clip = new Path();
            clip.addRoundRect(box, r, r, Path.Direction.CW);
            c.save();
            c.clipPath(clip);
            float left = (at[0] - base[0] + b.left) * SCALE, top = (at[1] - base[1] + b.top) * SCALE;
            Rect from = new Rect(Math.round(left), Math.round(top), Math.round(left + b.width() * SCALE),
                    Math.round(top + b.height() * SCALE));
            if (Build.VERSION.SDK_INT >= 31 && c.isHardwareAccelerated()) lens(c, b, from, r);
            else c.drawBitmap(shot, from, box, picture);
            c.drawRect(box, fill);
            boolean dark = Glass.dark(panel.getContext());
            c.save();
            c.translate(box.left, box.top);
            sheen.setShader(GlassFx.sheen(box.height(), dark));
            c.drawRect(0, 0, box.width(), box.height(), sheen);
            c.restore();
            c.restore();
            rim.setShader(GlassFx.rim(box.width(), box.height(), r, dark, c.isHardwareAccelerated()));
            if (Build.VERSION.SDK_INT >= 29) rim.setBlendMode(android.graphics.BlendMode.PLUS);
            float in = rim.getStrokeWidth() / 2f;
            c.save();
            c.translate(box.left, box.top);
            c.drawRoundRect(in, in, box.width() - in, box.height() - in, r, r, rim);
            c.restore();
        }

        @android.annotation.TargetApi(31)
        private void lens(Canvas c, Rect b, Rect from, float r) {
            if (node == null) node = new RenderNode("frost");
            RenderNode n = (RenderNode) node;
            int w = b.width(), h = b.height();
            n.setPosition(b.left, b.top, b.right, b.bottom);
            int quality = Glass.quality(panel.getContext());
            int key = (w * 31 + h) * 31 + quality;
            if (key != nodeKey) {
                nodeKey = key;
                n.setRenderEffect(GlassFx.glass(w, h, r, panel.getResources().getDisplayMetrics().density,
                        2f, 30f, quality));
            }
            Canvas rec = n.beginRecording();
            try {
                rec.drawColor(Ui.color(panel.getContext(), R.color.bg));
                rec.drawBitmap(shot, from, new Rect(0, 0, w, h), picture);
            } finally {
                n.endRecording();
            }
            c.drawRenderNode(n);
        }

        @Override
        public void getOutline(android.graphics.Outline outline) {
            outline.setRoundRect(getBounds(), Math.min(corner, Math.min(getBounds().width(), getBounds().height()) / 2f));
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
}
