package com.fileman.app;

import android.graphics.BlendMode;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RenderEffect;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.os.Build;

import androidx.annotation.RequiresApi;

final class GlassFx {
    private GlassFx() {
    }

    @RequiresApi(Build.VERSION_CODES.S)
    static RenderEffect glass(float w, float h, float radius, float density, float blurDp, float lensDp, int quality) {
        float blur = Math.max(1f, blurDp * density);
        ColorMatrix saturate = new ColorMatrix();
        saturate.setSaturation(1.2f);
        RenderEffect frost = RenderEffect.createBlurEffect(blur, blur,
                RenderEffect.createColorFilterEffect(new ColorMatrixColorFilter(saturate)), Shader.TileMode.CLAMP);
        if (Build.VERSION.SDK_INT < 33 || quality != Glass.FULL || lensDp <= 0f) return frost;
        try {
            return Api33.lens(frost, w, h, radius, lensDp * density);
        } catch (Throwable t) {
            return frost;
        }
    }

    static Shader rim(float w, float h, float radius, boolean dark, boolean hardware) {
        if (hardware && Build.VERSION.SDK_INT >= 33) {
            try {
                return Api33.highlight(w, h, radius, dark);
            } catch (Throwable ignored) {
            }
        }
        return new LinearGradient(0f, 0f, 0f, h,
                new int[]{dark ? 0x80FFFFFF : 0xF2FFFFFF, 0x1AFFFFFF, 0x0DFFFFFF, dark ? 0x3DFFFFFF : 0x99FFFFFF},
                new float[]{0f, 0.32f, 0.72f, 1f}, Shader.TileMode.CLAMP);
    }

    static Shader sheen(float h, boolean dark) {
        return new LinearGradient(0f, 0f, 0f, h * 0.48f, dark ? 0x1CFFFFFF : 0x52FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP);
    }

    static void edge(Canvas canvas, float w, float h, float r, boolean dark, Paint sheenPaint, Paint rimPaint) {
        sheenPaint.setShader(sheen(h, dark));
        canvas.drawRoundRect(0f, 0f, w, h, r, r, sheenPaint);
        float line = rimPaint.getStrokeWidth();
        float in = line / 2f;
        rimPaint.setShader(null);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) rimPaint.setBlendMode(null);
        rimPaint.setColor(dark ? 0x26FFFFFF : 0x1F000000);
        canvas.drawRoundRect(in, in, w - in, h - in, r, r, rimPaint);
        rimPaint.setColor(0xFFFFFFFF);
        rimPaint.setShader(rim(w, h, r, dark, canvas.isHardwareAccelerated()));
        if (dark && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) rimPaint.setBlendMode(BlendMode.PLUS);
        float inner = dark ? in : in + line;
        float ir = Math.max(0f, r - (inner - in));
        canvas.drawRoundRect(inner, inner, w - inner, h - inner, ir, ir, rimPaint);
    }

    @RequiresApi(33)
    private static final class Api33 {
        static RenderEffect lens(RenderEffect frost, float w, float h, float radius, float depth) {
            RuntimeShader s = new RuntimeShader(GlassShaders.REFRACTION);
            s.setFloatUniform("size", w, h);
            s.setFloatUniform("radius", radius);
            s.setFloatUniform("refractionHeight", Math.min(depth, Math.min(w, h) / 2f));
            s.setFloatUniform("refractionAmount", -Math.min(depth, Math.min(w, h) / 2f));
            s.setFloatUniform("depthEffect", 1f);
            s.setFloatUniform("chromaticAberration", 1f);
            return RenderEffect.createChainEffect(RenderEffect.createRuntimeShaderEffect(s, "content"), frost);
        }

        static Shader highlight(float w, float h, float radius, boolean dark) {
            RuntimeShader s = new RuntimeShader(GlassShaders.HIGHLIGHT);
            s.setColorUniform("color", dark ? 0xB3FFFFFF : 0xFFFFFFFF);
            s.setFloatUniform("angle", (float) Math.toRadians(45.0));
            s.setFloatUniform("falloff", 1f);
            s.setFloatUniform("size", w, h);
            s.setFloatUniform("radius", radius);
            return s;
        }
    }
}
