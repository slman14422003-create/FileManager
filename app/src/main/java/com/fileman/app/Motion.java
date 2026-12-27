package com.fileman.app;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.res.TypedArray;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.Interpolator;
import android.view.animation.PathInterpolator;

final class Motion {
    /** Set on the intent of a tab switch: the screens cross-fade instead of sliding. */
    static final String EXTRA_FADE = "fm_fade";
    /** The only duration tokens (the res/values/motion.xml integers must match). */
    static final long FAST = 120L;
    static final long NORMAL = 220L;
    static final long SLOW = 320L;
    static final Interpolator OUT = new PathInterpolator(0.32f, 0.72f, 0f, 1f);
    static final Interpolator EASE = new PathInterpolator(0.25f, 0.1f, 0.25f, 1f);

    private Motion() {
    }

    /** Slides and fades a list in when the folder changes: from the side you came from, mirrored in right-to-left layouts. */
    static void pageIn(View v, boolean forward) {
        if (v == null) return;
        v.animate().cancel();
        if (!Fx.motion(v.getContext())) {
            v.setAlpha(1f);
            v.setTranslationX(0f);
            return;
        }
        boolean rtl = v.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        float dx = v.getResources().getDisplayMetrics().density * 28f * (forward ? 1f : -1f) * (rtl ? -1f : 1f);
        v.setAlpha(0f);
        v.setTranslationX(dx);
        v.animate().alpha(1f).translationX(0f).setDuration(Fx.dur(v.getContext(), NORMAL)).setInterpolator(OUT).withLayer().start();
    }

    /** A freshly created screen (not a tab switch): the content container fades in and slides up 8dp. */
    static void enterScreen(Activity a) {
        try {
            if (!Fx.motion(a)) return;
            if (a.getIntent() != null && a.getIntent().getBooleanExtra(EXTRA_FADE, false)) return;
            View c = a.findViewById(R.id.content);
            if (c == null) {
                ViewGroup root = a.findViewById(android.R.id.content);
                if (root != null && root.getChildCount() > 0) c = root.getChildAt(0);
            }
            if (c == null) return;
            c.animate().cancel();
            c.setAlpha(0f);
            c.setTranslationY(Ui.dp(a, 8));
            c.animate().alpha(1f).translationY(0f).setDuration(Fx.dur(a, NORMAL)).setInterpolator(OUT).start();
        } catch (Throwable ignored) {
        }
    }

    static boolean cascade(Activity a) {
        try {
            if (!Fx.motion(a)) return false;
            Intent in = a.getIntent();
            if (in != null && in.getBooleanExtra(EXTRA_FADE, false)) return false;
            View root = a.findViewById(android.R.id.content);
            if (root == null) return false;
            ViewGroup col = findColumn(root, 0);
            if (col == null) return false;
            int tier = Fx.tier(a);
            if (tier == Fx.TIER_LITE) return false;
            int n = Math.min(col.getChildCount(), tier == Fx.TIER_FULL ? 7 : 4);
            if (n < 2) return false;
            float rise = Ui.dp(a, 14);
            long dur = Fx.dur(a, NORMAL);
            int shown = 0;
            for (int i = 0; i < n; i++) {
                View ch = col.getChildAt(i);
                if (ch.getVisibility() != View.VISIBLE) continue;
                float rest = 1f;
                ch.animate().cancel();
                ch.setAlpha(0f);
                ch.setTranslationY(rise);
                ch.animate().alpha(rest).translationY(0f)
                        .setStartDelay(Math.min(shown, 9) * 26L)
                        .setDuration(dur)
                        .setInterpolator(OUT)
                        .withLayer()
                        .start();
                shown++;
            }
            boost(a, 700L);
            return shown > 0;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static ViewGroup findColumn(View v, int depth) {
        if (depth > 8 || !(v instanceof ViewGroup)) return null;
        if (v instanceof androidx.recyclerview.widget.RecyclerView || v instanceof android.widget.AbsListView
                || v instanceof android.webkit.WebView) return null;
        if (v instanceof android.widget.ScrollView || v instanceof androidx.core.widget.NestedScrollView) {
            ViewGroup g = (ViewGroup) v;
            if (g.getChildCount() == 1 && g.getChildAt(0) instanceof ViewGroup) {
                ViewGroup col = (ViewGroup) g.getChildAt(0);
                if (hasList(col, 0)) return null;
                return col;
            }
            return null;
        }
        ViewGroup g = (ViewGroup) v;
        for (int i = 0; i < g.getChildCount(); i++) {
            ViewGroup r = findColumn(g.getChildAt(i), depth + 1);
            if (r != null) return r;
        }
        return null;
    }

    private static boolean hasList(View v, int depth) {
        if (depth > 6) return false;
        if (v instanceof androidx.recyclerview.widget.RecyclerView || v instanceof android.widget.AbsListView) return true;
        if (!(v instanceof ViewGroup)) return false;
        ViewGroup g = (ViewGroup) v;
        for (int i = 0; i < g.getChildCount(); i++) if (hasList(g.getChildAt(i), depth + 1)) return true;
        return false;
    }

    static void pressAll(Activity a) {
        try {
            if (!Fx.motion(a) || a.isFinishing() || a.isDestroyed()) return;
            View root = a.findViewById(android.R.id.content);
            if (root == null) return;
            pressTree(a, root, root.getWidth(), 0);
        } catch (Throwable ignored) {
        }
    }

    static void pressWindow(final android.app.Dialog d) {
        try {
            if (d == null || d.getWindow() == null) return;
            final View decor = d.getWindow().getDecorView();
            decor.post(() -> {
                try {
                    if (!Fx.motion(decor.getContext()) || !d.isShowing()) return;
                    pressTree(decor.getContext(), decor, decor.getWidth(), 0);
                } catch (Throwable ignored) {
                }
            });
        } catch (Throwable ignored) {
        }
    }

    private static void pressTree(Context a, View v, int rootW, int depth) {
        if (depth > 14 || v.getVisibility() != View.VISIBLE) return;
        if (v instanceof androidx.recyclerview.widget.RecyclerView || v instanceof android.widget.AbsListView
                || v instanceof android.webkit.WebView || v instanceof android.widget.EditText
                || v instanceof android.widget.AdapterView || v instanceof android.widget.SeekBar
                || v instanceof android.widget.CompoundButton || v instanceof android.view.TextureView
                || v instanceof android.view.SurfaceView) return;
        if (v.getTag(R.id.tag_press) == null && v.isClickable() && v.isEnabled() && v.hasOnClickListeners()
                && v.getWidth() > 0 && v.getHeight() > 0
                && v.getHeight() <= Ui.dp(a, 180)
                && v.getWidth() <= rootW * 0.6f) {   // rows and full-width cards do not shrink
            Ui.press(a, v);
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) pressTree(a, g.getChildAt(i), rootW, depth + 1);
        }
    }

    static void boost(Activity a, long ms) {
        if (Build.VERSION.SDK_INT < 35) return;
        try {
            final View d = a.getWindow().getDecorView();
            d.setRequestedFrameRate(View.REQUESTED_FRAME_RATE_CATEGORY_HIGH);
            d.postDelayed(() -> d.setRequestedFrameRate(View.REQUESTED_FRAME_RATE_CATEGORY_DEFAULT), ms);
        } catch (Throwable ignored) {
        }
    }

    static void install(Activity a) {
        if (Store.reduceMotion(a)) {
            a.overridePendingTransition(0, 0);
            return;
        }
        if (Build.VERSION.SDK_INT < 34) return;
        if ((a.getIntent().getFlags() & Intent.FLAG_ACTIVITY_NO_ANIMATION) != 0) return;
        if (a.getIntent().getBooleanExtra(EXTRA_FADE, false)) return;
        TypedArray t = a.getTheme().obtainStyledAttributes(new int[]{android.R.attr.windowIsFloating, android.R.attr.windowIsTranslucent});
        boolean skip = t.getBoolean(0, false) || t.getBoolean(1, false);
        t.recycle();
        if (skip) return;
        if (Fx.tier(a) == Fx.TIER_LITE) {   // weak phones: a short fade costs far less than two sliding screens
            a.overrideActivityTransition(Activity.OVERRIDE_TRANSITION_OPEN, R.anim.tab_in, R.anim.tab_out);
            a.overrideActivityTransition(Activity.OVERRIDE_TRANSITION_CLOSE, R.anim.tab_in, R.anim.tab_out);
            return;
        }
        a.overrideActivityTransition(Activity.OVERRIDE_TRANSITION_OPEN, R.anim.act_open_enter, R.anim.act_open_exit);
        a.overrideActivityTransition(Activity.OVERRIDE_TRANSITION_CLOSE, R.anim.act_close_enter, R.anim.act_close_exit);
    }
}
