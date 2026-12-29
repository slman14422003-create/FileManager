package com.fileman.app;

import android.content.Context;
import android.os.Build;

final class Glass {
    static final int FLAT = 0, LIGHT = 1, FULL = 2;

    private Glass() {
    }

    static int quality(Context c) {
        if (!Blur.enabled(c)) return FLAT;
        return Fx.tier(c) == Fx.TIER_FULL ? FULL : LIGHT;
    }

    static boolean live(Context c) {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && quality(c) != FLAT;
    }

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

    static boolean dark(Context c) {
        int bg = Ui.color(c, R.color.bg);
        return ((bg >> 16 & 0xFF) * 299 + (bg >> 8 & 0xFF) * 587 + (bg & 0xFF) * 114) / 1000 < 128;
    }
}
