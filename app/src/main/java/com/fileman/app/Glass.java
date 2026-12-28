package com.fileman.app;

import android.content.Context;
import android.os.Build;

/**
 * How much of the glass this device draws. Full: live blur with lens refraction. Light: live blur and a bright rim.
 * Flat: a solid surface (the reduced level, battery saver, reduced motion). The Settings slider sets how much of
 * what is behind shows through.
 */
final class Glass {
    static final int FLAT = 0, LIGHT = 1, FULL = 2;

    private Glass() {
    }

    static int quality(Context c) {
        if (!Blur.enabled(c)) return FLAT;
        return Fx.tier(c) == Fx.TIER_FULL ? FULL : LIGHT;
    }

    /** Blur of what is behind needs the render-node effects of Android 12. */
    static boolean live(Context c) {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && quality(c) != FLAT;
    }

    /** Alpha of the glass fill: the slider runs from clear (0) to nearly solid (100). */
    static int fillAlpha(Context c) {
        int clarity = Math.max(0, Math.min(100, Store.glassClarity(c)));
        return 0x1C + clarity * (0xC0 - 0x1C) / 100;
    }

    static int inset(Context c) {
        if (quality(c) == FLAT) return Ui.color(c, R.color.field);
        return dark(c) ? 0x1AFFFFFF : 0x8CFFFFFF;
    }

    static int tint(Context c, int color) {
        return (color & 0x00FFFFFF) | (fillAlpha(c) << 24);
    }

    /** True when the current theme is a dark one, judged by its background. */
    static boolean dark(Context c) {
        int bg = Ui.color(c, R.color.bg);
        return ((bg >> 16 & 0xFF) * 299 + (bg >> 8 & 0xFF) * 587 + (bg & 0xFF) * 114) / 1000 < 128;
    }
}
