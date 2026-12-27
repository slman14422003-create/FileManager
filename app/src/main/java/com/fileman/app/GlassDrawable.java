package com.fileman.app;

import android.content.Context;
import android.graphics.BlendMode;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.View;
import android.view.ViewTreeObserver;

/**
 * A pane of live glass, used as the background of a bar: the source blurred and saturated, a tint, and a bright
 * rim. Full quality adds the lens refraction at the edge (Android 13+). Ported from the Phone app's GlassView.
 */
final class GlassDrawable extends Drawable {
    private final View host;
    private final GlassSource source;
    private final int color;
    private final float corner;
    private final float density;
    private final Paint tint = new Paint();
    private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final int[] at = new int[2], from = new int[2];
    private int lastX = Integer.MIN_VALUE, lastY, effectKey;
    private Object node;   // RenderNode, created only on Android 12+

    private GlassDrawable(View host, GlassSource source, int color, float corner) {
        this.host = host;
        this.source = source;
        this.color = color;
        this.corner = corner;
        density = host.getResources().getDisplayMetrics().density;
        rim.setStyle(Paint.Style.STROKE);
        rim.setStrokeWidth(Math.max(1f, density));
    }

    /** Makes the view a glass pane over {@code source}; redraws it when it moves. */
    static void on(final View host, GlassSource source, int color, float corner) {
        final GlassDrawable g = new GlassDrawable(host, source, color, corner);
        host.setBackground(g);
        host.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override
            public boolean onPreDraw() {
                if (host.isShown()) {
                    host.getLocationInWindow(g.at);
                    if (g.at[0] != g.lastX || g.at[1] != g.lastY) host.invalidate();
                }
                return true;
            }
        });
    }

    @Override
    public void draw(Canvas canvas) {
        int w = getBounds().width();
        int h = getBounds().height();
        if (w <= 0 || h <= 0) return;
        Context c = host.getContext();
        float r = Math.min(corner, Math.min(w, h) / 2f);
        rect.set(0, 0, w, h);
        boolean live = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && source != null && source.node != null
                && Glass.live(c) && canvas.isHardwareAccelerated();
        if (live) {
            drawBackdrop(canvas, w, h, r);
            tint.setColor(Glass.tint(c, color));
        } else {
            tint.setColor((color & 0x00FFFFFF) | 0xF2000000);
        }
        canvas.drawRoundRect(rect, r, r, tint);
        rim(canvas, w, h, r, Glass.quality(c) != Glass.FLAT);
    }

    private void rim(Canvas canvas, int w, int h, float r, boolean bright) {
        if (!bright) {
            rim.setShader(null);
            rim.setColor(Ui.color(host.getContext(), R.color.stroke_soft));
        } else {
            rim.setColor(0xFFFFFFFF);
            rim.setShader(new LinearGradient(0, 0, 0, h, new int[]{0x55FFFFFF, 0x12FFFFFF, 0x08FFFFFF, 0x2AFFFFFF},
                    new float[]{0f, 0.35f, 0.7f, 1f}, Shader.TileMode.CLAMP));
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) rim.setBlendMode(BlendMode.PLUS);
        }
        float in = rim.getStrokeWidth() / 2f;
        canvas.drawRoundRect(in, in, w - in, h - in, r, r, rim);
    }

    @android.annotation.TargetApi(Build.VERSION_CODES.S)
    private void drawBackdrop(Canvas canvas, int w, int h, float r) {
        if (node == null) node = new RenderNode("glass");
        RenderNode n = (RenderNode) node;
        host.getLocationInWindow(at);
        source.getLocationInWindow(from);
        lastX = at[0];
        lastY = at[1];
        n.setPosition(0, 0, w, h);
        int quality = Glass.quality(host.getContext());
        int key = w * 31 + h * 7 + quality;
        if (key != effectKey) {
            effectKey = key;
            n.setRenderEffect(effect(w, h, r, quality));
        }
        Canvas rec = n.beginRecording();
        try {
            int ground = source.ground();
            rec.drawColor(ground != 0 ? ground : Ui.color(host.getContext(), R.color.bg));
            rec.translate(from[0] - at[0], from[1] - at[1]);
            rec.drawRenderNode(source.node);
        } finally {
            n.endRecording();
        }
        canvas.save();
        android.graphics.Path clip = new android.graphics.Path();
        clip.addRoundRect(rect, r, r, android.graphics.Path.Direction.CW);
        canvas.clipPath(clip);
        canvas.drawRenderNode(n);
        canvas.restore();
    }

    @android.annotation.TargetApi(Build.VERSION_CODES.S)
    private RenderEffect effect(int w, int h, float r, int quality) {
        float blur = (quality == Glass.FULL ? 12f : 16f) * density;
        ColorMatrix saturate = new ColorMatrix();
        saturate.setSaturation(1.5f);
        RenderEffect frost = RenderEffect.createBlurEffect(blur, blur,
                RenderEffect.createColorFilterEffect(new ColorMatrixColorFilter(saturate)), Shader.TileMode.CLAMP);
        if (Build.VERSION.SDK_INT < 33 || quality != Glass.FULL) return frost;
        try {
            RuntimeShader lens = new RuntimeShader(GlassShaders.REFRACTION);
            lens.setFloatUniform("size", w, h);
            lens.setFloatUniform("radius", r);
            lens.setFloatUniform("refractionHeight", 18f * density);
            lens.setFloatUniform("refractionAmount", -18f * density);
            lens.setFloatUniform("depthEffect", 1f);
            lens.setFloatUniform("chromaticAberration", 1f);
            return RenderEffect.createChainEffect(RenderEffect.createRuntimeShaderEffect(lens, "content"), frost);
        } catch (Throwable t) {
            return frost;
        }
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

    @Override
    public void getOutline(android.graphics.Outline outline) {
        float r = Math.min(corner, Math.min(getBounds().width(), getBounds().height()) / 2f);
        outline.setRoundRect(getBounds(), r);
    }
}
