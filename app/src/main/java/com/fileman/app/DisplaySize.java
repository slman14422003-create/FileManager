package com.fileman.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.content.res.Resources;

/**
 * The size of everything on screen, from 72% to 135% of the system's. The scale is applied as a density change when
 * a screen is created, so text, rows, icons and spacing grow and shrink together. The first default is 90%, which
 * suits the iOS-sized text of this design; an earlier saved choice (100% to 135%) is carried over unchanged.
 */
public final class DisplaySize {
    private DisplaySize() {
    }

    public static final int LEVELS = 10;
    public static final int DEFAULT = 3;
    private static final String KEY = "display_size2";
    private static final String OLD_KEY = "display_size";   // five levels from 100% up; maps to the last five here
    private static final float[] SCALE = {0.72f, 0.78f, 0.84f, 0.90f, 0.96f, 1f, 1.08f, 1.17f, 1.26f, 1.35f};

    private static int clamp(int v) {
        return Math.max(0, Math.min(LEVELS - 1, v));
    }

    public static int level(Context c) {
        try {
            SharedPreferences sp = c.getSharedPreferences("fm", Context.MODE_PRIVATE);
            if (sp.contains("p_" + KEY)) return clamp(sp.getInt("p_" + KEY, DEFAULT));
            if (sp.contains("p_" + OLD_KEY)) return clamp(sp.getInt("p_" + OLD_KEY, 0) + 5);
            return DEFAULT;
        } catch (Throwable t) {
            return DEFAULT;
        }
    }

    public static void setLevel(Context c, int level) {
        Store.setIntPref(c, KEY, clamp(level));
    }

    public static float scaleAt(int level) {
        return SCALE[clamp(level)];
    }

    public static float scale(Context c) {
        return SCALE[level(c)];
    }

    public static Context wrap(Context base) {
        float s = scale(base);
        if (s == 1f) return base;
        Configuration cfg = new Configuration(base.getResources().getConfiguration());
        cfg.densityDpi = Math.round(Resources.getSystem().getConfiguration().densityDpi * s);
        // the screen keeps its pixels: fewer or more dp fit, or widthPixels comes out wider than the glass
        cfg.screenWidthDp = Math.round(cfg.screenWidthDp / s);
        cfg.screenHeightDp = Math.round(cfg.screenHeightDp / s);
        cfg.smallestScreenWidthDp = Math.round(cfg.smallestScreenWidthDp / s);
        return base.createConfigurationContext(cfg);
    }
}
