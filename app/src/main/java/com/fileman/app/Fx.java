package com.fileman.app;

import android.content.Context;
import android.os.Build;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.HapticFeedbackConstants;
import android.view.View;

import androidx.dynamicanimation.animation.DynamicAnimation;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;

/** Motion policy, haptics and spring helpers shared by every animated screen. */
final class Fx {
    private Fx() {
    }

    private static long checkedAt;
    private static boolean on = true;
    private static long liteAt;
    private static boolean liteOn;

    /** False only when the animator scale is 0 in system settings or the app's reduce-motion setting is on. */
    static boolean motion(Context c) {
        long now = SystemClock.uptimeMillis();
        if (now - checkedAt < 1500 && checkedAt != 0) return on;
        checkedAt = now;
        boolean ok = !Store.reduceMotion(c.getApplicationContext());
        try {
            Context app = c.getApplicationContext();
            float s = Settings.Global.getFloat(app.getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 1f);
            if (s == 0f) ok = false;
        } catch (Throwable ignored) {
        }
        on = ok;
        return ok;
    }

    /** True in battery saver: animations still run, only shorter (see {@link #dur}). */
    static boolean lite(Context c) {
        long now = SystemClock.uptimeMillis();
        if (now - liteAt < 1500 && liteAt != 0) return liteOn;
        liteAt = now;
        boolean v = false;
        try {
            PowerManager pm = (PowerManager) c.getApplicationContext().getSystemService(Context.POWER_SERVICE);
            v = pm != null && pm.isPowerSaveMode();
        } catch (Throwable ignored) {
        }
        liteOn = v;
        return v;
    }

    static final int TIER_LITE = 0, TIER_BALANCED = 1, TIER_FULL = 2;
    private static int autoTier = -1;
    private static long tierAt;
    private static int tierNow = TIER_FULL;

    /**
     * How much motion this device gets. Full: springs with a little overshoot and live glass. Balanced: springs
     * without overshoot, solid bars, shorter stagger. Light: plain fades. The Settings choice wins; "automatic"
     * looks at RAM class, cores and battery saver once.
     */
    static int tier(Context c) {
        long now = SystemClock.uptimeMillis();
        if (now - tierAt < 1500 && tierAt != 0) return tierNow;
        tierAt = now;
        int t;
        if (!motion(c)) {
            t = TIER_LITE;
        } else {
            Context app = c.getApplicationContext();
            int pref = Store.motionLevel(app);
            if (pref == 1) t = TIER_FULL;
            else if (pref == 2) t = TIER_BALANCED;
            else if (pref == 3) t = TIER_LITE;
            else {
                if (autoTier < 0) autoTier = detectTier(app);
                t = autoTier;
                if (lite(app) && t > TIER_BALANCED) t = TIER_BALANCED;   // battery saver never gets the heaviest level
            }
        }
        tierNow = t;
        return t;
    }

    private static int detectTier(Context app) {
        try {
            android.app.ActivityManager am = (android.app.ActivityManager) app.getSystemService(Context.ACTIVITY_SERVICE);
            if (am == null) return TIER_BALANCED;
            if (am.isLowRamDevice() || am.getMemoryClass() <= 96) return TIER_LITE;
            int cores = Runtime.getRuntime().availableProcessors();
            boolean strongClass = Build.VERSION.SDK_INT >= 31 && Build.VERSION.MEDIA_PERFORMANCE_CLASS >= 31;
            android.app.ActivityManager.MemoryInfo mi = new android.app.ActivityManager.MemoryInfo();
            am.getMemoryInfo(mi);
            // live glass over a scrolling list costs GPU time: mid-range phones (under about 8 GB) get solid bars
            if (strongClass || (am.getMemoryClass() >= 256 && cores >= 8 && mi.totalMem >= (7L << 30))) return TIER_FULL;
            return TIER_BALANCED;
        } catch (Throwable t) {
            return TIER_BALANCED;
        }
    }

    /** Called when the Settings choice changes so the next animation sees it at once. */
    static void resetTier() {
        tierAt = 0;
        checkedAt = 0;
    }

    /** True where decorative loops (pulses, glass) are worth their cost. */
    static boolean fancy(Context c) {
        return tier(c) >= TIER_BALANCED;
    }

    /** A duration for this device: 0 without motion, 60% in the light level and battery saver, otherwise as given. */
    static long dur(Context c, long ms) {
        if (!motion(c)) return 0L;
        return lite(c) || tier(c) == TIER_LITE ? Math.round(ms * 0.6) : ms;
    }

    // ------------------------------------------------------------------ haptics

    static void light(View v) {
        if (v == null) return;
        try {
            v.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK);
        } catch (Throwable ignored) {
        }
    }

    static void tick(View v) {
        if (v == null) return;
        try {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        } catch (Throwable ignored) {
        }
    }

    static void done(View v) {
        if (v == null) return;
        try {
            v.performHapticFeedback(Build.VERSION.SDK_INT >= 30 ? HapticFeedbackConstants.CONFIRM
                    : HapticFeedbackConstants.CONTEXT_CLICK);
        } catch (Throwable ignored) {
        }
    }

    // ------------------------------------------------------------------ springs

    /** Springs a view property to a value; a hardware layer exists only while it moves. */
    static SpringAnimation spring(final View v, DynamicAnimation.ViewProperty prop, float to, float velocity,
                                  float stiffness, float damping) {
        if (v == null) return null;
        final int key = keyOf(prop);
        cancelKey(v, key);
        int tier = tier(v.getContext());
        if (!motion(v.getContext()) || tier == TIER_LITE) {
            prop.setValue(v, to);
            return null;
        }
        if (tier == TIER_BALANCED && damping < 1f) damping = 1f;   // no overshoot on the middle level
        final SpringAnimation a = new SpringAnimation(v, prop);
        SpringForce f = new SpringForce(to);
        f.setStiffness(stiffness);
        f.setDampingRatio(damping);
        a.setSpring(f);
        a.setStartVelocity(velocity);
        a.setMinimumVisibleChange(prop == DynamicAnimation.ALPHA || prop == DynamicAnimation.SCALE_X
                || prop == DynamicAnimation.SCALE_Y ? DynamicAnimation.MIN_VISIBLE_CHANGE_SCALE
                : DynamicAnimation.MIN_VISIBLE_CHANGE_PIXELS);
        final int prevLayer = v.getLayerType();
        final boolean layer = prevLayer == View.LAYER_TYPE_NONE;
        if (layer) v.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        v.setTag(key, a);
        a.addEndListener((animation, canceled, value, vel) -> {
            if (layer) v.setLayerType(View.LAYER_TYPE_NONE, null);
            if (v.getTag(key) == animation) v.setTag(key, null);
        });
        a.start();
        return a;
    }

    static SpringAnimation settle(View v, DynamicAnimation.ViewProperty prop, float to, float velocity) {
        return spring(v, prop, to, velocity, SpringForce.STIFFNESS_MEDIUM, 0.82f);
    }

    private static int keyOf(DynamicAnimation.ViewProperty prop) {
        if (prop == DynamicAnimation.TRANSLATION_X) return R.id.fx_spring_x;
        if (prop == DynamicAnimation.SCALE_X) return R.id.fx_spring_sx;
        if (prop == DynamicAnimation.SCALE_Y) return R.id.fx_spring_sy;
        return R.id.fx_spring_y;
    }

    private static void cancelKey(View v, int key) {
        Object o = v.getTag(key);
        if (o instanceof SpringAnimation && ((SpringAnimation) o).isRunning()) ((SpringAnimation) o).cancel();
    }

    /** Stops springs started by {@link #spring} on this view. */
    static void cancel(View v) {
        if (v == null) return;
        cancelKey(v, R.id.fx_spring_x);
        cancelKey(v, R.id.fx_spring_y);
        cancelKey(v, R.id.fx_spring_sx);
        cancelKey(v, R.id.fx_spring_sy);
    }

    // ------------------------------------------------------------------ simple transitions

    /** Fades a view in; the layer lives only for the animation. */
    static void fadeIn(View v, long ms) {
        if (v == null) return;
        v.animate().cancel();
        if (!motion(v.getContext())) {
            v.setAlpha(1f);
            return;
        }
        v.setAlpha(0f);
        v.animate().alpha(1f).setDuration(dur(v.getContext(), ms)).setInterpolator(Motion.EASE).withLayer().start();
    }

    /** A new list item: fades in from an 8dp offset. */
    static void appear(View v) {
        if (v == null) return;
        v.animate().cancel();
        cancel(v);
        if (!motion(v.getContext())) {
            v.setAlpha(1f);
            v.setTranslationY(0f);
            return;
        }
        v.setAlpha(0f);
        v.setTranslationY(Ui.dp(v.getContext(), 8));
        v.animate().alpha(1f).translationY(0f).setDuration(dur(v.getContext(), Motion.NORMAL)).setInterpolator(Motion.OUT)
                .withLayer().start();
    }

    /** Puts a recycled row back to rest. */
    static void rest(View v) {
        v.animate().cancel();
        cancel(v);
        v.setAlpha(1f);
        v.setTranslationY(0f);
    }
}
