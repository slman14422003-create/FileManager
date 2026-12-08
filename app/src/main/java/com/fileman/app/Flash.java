package com.fileman.app;

import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.animation.AccelerateInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.LinearInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.lang.ref.WeakReference;
import java.util.Locale;

/** Floating status capsule at the top of the screen; replaces Toast everywhere an Activity exists. */
final class Flash {
    private Flash() {
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final long SHOW_MS = 380;
    private static final long HIDE_MS = 220;
    private static final long ICON_DELAY_MS = 110;
    private static final long OK_MS = 2500;
    private static final long ERR_MS = 4000;
    private static final long SAVED_MS = 1300;
    private static final long BUSY_MAX_MS = 40000;
    private static final long LATER_DELAY_MS = 380;
    private static final long LATER_TTL_MS = 8000;

    private static WeakReference<Capsule> cur = new WeakReference<>(null);

    private static CharSequence laterText;
    private static int laterType;
    private static long laterAt;
    private static WeakReference<Activity> laterOrigin = new WeakReference<>(null);
    private static boolean hooked;

    // ------------------------------------------------------------------ public api

    static void ok(Context c, CharSequence text) {
        show(c, StatusIcon.OK, text, false);
    }

    static void ok(Context c, int res) {
        if (res != 0) show(c, StatusIcon.OK, c.getString(res), false);
    }

    static void err(Context c, CharSequence text) {
        show(c, StatusIcon.ERR, text, false);
    }

    static void err(Context c, int res) {
        if (res != 0) show(c, StatusIcon.ERR, c.getString(res), false);
    }

    static void info(Context c, CharSequence text) {
        show(c, StatusIcon.INFO, text, false);
    }

    static void info(Context c, int res) {
        if (res != 0) show(c, StatusIcon.INFO, c.getString(res), false);
    }

    static void busy(Context c, CharSequence text) {
        show(c, StatusIcon.BUSY, text, false);
    }

    static void busy(Context c, int res) {
        if (res != 0) show(c, StatusIcon.BUSY, c.getString(res), false);
    }

    /** Small, short confirmation for autosave; never covers an error or a running operation. */
    static void saved(Context c) {
        show(c, StatusIcon.OK, c.getString(R.string.saved), true);
    }

    /** Type follows the resource name of the message. */
    static void auto(Context c, int res) {
        if (res == 0) return;
        show(c, classify(c, res), c.getString(res), false);
    }

    /** Type follows the resource name; the shown text is the already formatted one (format args, plurals). */
    static void auto(Context c, int typeRes, CharSequence text) {
        show(c, classify(c, typeRes), text, false);
    }

    static void auto(Context c, CharSequence text) {
        show(c, StatusIcon.INFO, text, false);
    }

    /** Shows the message on the next Activity that resumes (for screens that close right after an operation). */
    static void later(Context c, CharSequence text) {
        stash(c, StatusIcon.OK, text);
    }

    static void later(Context c, int res) {
        if (res != 0) stash(c, classify(c, res), c.getString(res));
    }

    /** Hides the current capsule, if any. */
    static void hide() {
        if (!onMain()) {
            MAIN.post(Flash::hide);
            return;
        }
        Capsule k = cur.get();
        if (k != null) k.hide(true);
    }

    /** Horizontal sine shake, used on dialogs when input is invalid. */
    static void shake(final View v) {
        if (v == null) return;
        if (!onMain()) {
            MAIN.post(() -> shake(v));
            return;
        }
        if (!Fx.motion(v.getContext())) return;
        final float amp = 4f * v.getResources().getDisplayMetrics().density;
        ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
        a.setDuration(420);
        a.setInterpolator(new LinearInterpolator());
        a.addUpdateListener(an -> {
            float t = (float) an.getAnimatedValue();
            v.setTranslationX((float) Math.sin(t * 4 * 2 * Math.PI) * amp * (1f - t));
        });
        a.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(android.animation.Animator animation) {
                v.setTranslationX(0f);
            }
        });
        a.start();
    }

    // ------------------------------------------------------------------ routing

    static int classify(Context c, int res) {
        String n;
        try {
            n = c.getResources().getResourceEntryName(res).toLowerCase(Locale.ROOT);
        } catch (Throwable t) {
            return StatusIcon.INFO;
        }
        String[] bad = {"failed", "fail", "bad", "error", "err_", "_err", "denied", "exists", "cannot", "invalid",
                "wrong", "mismatch", "blocked", "unreachable", "missing", "unsupported", "too_big", "too_large"};
        for (String k : bad) if (n.contains(k)) return StatusIcon.ERR;
        String[] good = {"done", "saved", "copied", "created", "deleted", "renamed", "moved", "extracted"};
        for (String k : good) if (n.contains(k)) return StatusIcon.OK;
        return StatusIcon.INFO;
    }

    private static boolean onMain() {
        return Looper.myLooper() == Looper.getMainLooper();
    }

    private static Activity activity(Context c) {
        while (c instanceof ContextWrapper) {
            if (c instanceof Activity) return (Activity) c;
            c = ((ContextWrapper) c).getBaseContext();
        }
        return null;
    }

    private static void toast(Context c, CharSequence text, int type) {
        if (c == null || text == null) return;
        try {
            Toast.makeText(c.getApplicationContext(), text,
                    type == StatusIcon.ERR ? Toast.LENGTH_LONG : Toast.LENGTH_SHORT).show();
        } catch (Throwable ignored) {
        }
    }

    private static void show(final Context ctx, final int type, final CharSequence text, final boolean small) {
        if (ctx == null || text == null || text.length() == 0) return;
        if (!onMain()) {
            MAIN.post(() -> show(ctx, type, text, small));
            return;
        }
        Activity act = activity(ctx);
        if (act == null || act.isFinishing() || act.isDestroyed()) {
            toast(ctx, text, type);
            return;
        }
        ViewGroup decor;
        try {
            decor = (ViewGroup) act.getWindow().getDecorView();
        } catch (Throwable t) {
            toast(ctx, text, type);
            return;
        }
        Capsule old = cur.get();
        boolean alive = old != null && old.getParent() != null && !old.hiding;
        if (small && alive && (old.type == StatusIcon.ERR || old.type == StatusIcon.BUSY)) return;
        if (alive && old.getParent() == decor && !old.small && !small && old.type == StatusIcon.BUSY) {
            if (type == StatusIcon.OK || type == StatusIcon.ERR) {
                old.morph(type, text);
                haptic(old, type);
                return;
            }
            if (type == StatusIcon.BUSY) {
                old.setMessage(text);
                old.schedule(BUSY_MAX_MS);
                return;
            }
        }
        if (old != null) old.detach();
        Capsule k = new Capsule(act, type, small, text, decor.getWidth());
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        lp.topMargin = topInset(act, decor) + k.dp(10);
        decor.addView(k, lp);
        k.bringToFront();
        cur = new WeakReference<>(k);
        k.animateIn();
        k.schedule(type == StatusIcon.BUSY ? BUSY_MAX_MS : small ? SAVED_MS : type == StatusIcon.ERR ? ERR_MS : OK_MS);
        haptic(k, type);
    }

    private static int topInset(Activity a, View decor) {
        WindowInsets wi = decor.getRootWindowInsets();
        if (wi != null) {
            if (Build.VERSION.SDK_INT >= 30) {
                return wi.getInsets(WindowInsets.Type.statusBars() | WindowInsets.Type.displayCutout()).top;
            }
            return wi.getSystemWindowInsetTop();
        }
        int id = a.getResources().getIdentifier("status_bar_height", "dimen", "android");
        return id > 0 ? a.getResources().getDimensionPixelSize(id) : 0;
    }

    private static void haptic(View v, int type) {
        if (type != StatusIcon.OK && type != StatusIcon.ERR) return;
        try {
            if (Settings.System.getInt(v.getContext().getContentResolver(),
                    Settings.System.HAPTIC_FEEDBACK_ENABLED, 1) == 0) return;
            if (type == StatusIcon.OK) {
                v.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK);
            } else {
                v.performHapticFeedback(Build.VERSION.SDK_INT >= 30 ? HapticFeedbackConstants.REJECT
                        : HapticFeedbackConstants.LONG_PRESS);
            }
        } catch (Throwable ignored) {
        }
    }

    // ------------------------------------------------------------------ later

    private static void stash(Context c, int type, CharSequence text) {
        if (c == null || text == null) return;
        laterText = text;
        laterType = type;
        laterAt = SystemClock.uptimeMillis();
        laterOrigin = new WeakReference<>(activity(c));
        if (hooked) return;
        Context app = c.getApplicationContext();
        if (!(app instanceof Application)) return;
        hooked = true;
        ((Application) app).registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override
            public void onActivityResumed(final Activity a) {
                final CharSequence t = laterText;
                if (t == null) return;
                if (SystemClock.uptimeMillis() - laterAt > LATER_TTL_MS) {
                    laterText = null;
                    return;
                }
                if (laterOrigin.get() == a) return;
                final int ty = laterType;
                laterText = null;
                MAIN.postDelayed(() -> {
                    if (!a.isFinishing() && !a.isDestroyed()) show(a, ty, t, false);
                }, LATER_DELAY_MS);
            }

            @Override
            public void onActivityCreated(Activity a, Bundle b) {
            }

            @Override
            public void onActivityStarted(Activity a) {
            }

            @Override
            public void onActivityPaused(Activity a) {
            }

            @Override
            public void onActivityStopped(Activity a) {
            }

            @Override
            public void onActivitySaveInstanceState(Activity a, Bundle b) {
            }

            @Override
            public void onActivityDestroyed(Activity a) {
            }
        });
    }

    // ------------------------------------------------------------------ the capsule view

    private static final class Capsule extends LinearLayout {
        int type;
        final boolean small;
        final StatusIcon icon;
        final TextView text;
        final GradientDrawable bg = new GradientDrawable();
        final int surface;
        final float density;
        boolean hiding;
        int tone;
        ValueAnimator toneAnim;
        final Runnable hideRun = () -> hide(true);

        Capsule(Context c, int type, boolean small, CharSequence msg, int parentWidth) {
            super(c);
            this.type = type;
            this.small = small;
            density = c.getResources().getDisplayMetrics().density;
            surface = c.getResources().getColor(R.color.surface, c.getTheme());
            setOrientation(HORIZONTAL);
            setGravity(Gravity.CENTER_VERTICAL);
            setMinimumWidth(small ? 0 : dp(170));
            setPadding(dp(small ? 14 : 16), dp(small ? 9 : 12), dp(small ? 14 : 16), dp(small ? 9 : 12));
            bg.setCornerRadius(dp(26));
            setBackground(bg);
            applyTone(StatusIcon.colorFor(c, type));
            setElevation(dp(10));
            setClickable(true);
            setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            setOnClickListener(v -> hide(true));

            icon = new StatusIcon(c);
            icon.setType(type);
            int is = dp(small ? 18 : 24);
            LayoutParams ilp = new LayoutParams(is, is);
            ilp.setMarginEnd(dp(small ? 8 : 10));
            addView(icon, ilp);

            text = new TextView(c);
            text.setTextColor(c.getResources().getColor(R.color.text_primary, c.getTheme()));
            text.setTextSize(TypedValue.COMPLEX_UNIT_SP, small ? 13f : 14.5f);
            text.setTypeface(Typeface.DEFAULT_BOLD);
            text.setMaxLines(3);
            text.setEllipsize(TextUtils.TruncateAt.END);
            text.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
            text.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
            int screen = parentWidth > 0 ? parentWidth : c.getResources().getDisplayMetrics().widthPixels;
            int maxW = Math.min(screen - dp(32), dp(460)) - getPaddingLeft() - getPaddingRight() - is
                    - dp(small ? 8 : 10);
            text.setMaxWidth(Math.max(dp(80), maxW));
            text.setText(msg);
            addView(text, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        int dp(float v) {
            return Math.round(v * density);
        }

        void applyTone(int c) {
            tone = c;
            int a = 28;   // ~11%
            int r = (android.graphics.Color.red(surface) * (255 - a) + android.graphics.Color.red(c) * a) / 255;
            int g = (android.graphics.Color.green(surface) * (255 - a) + android.graphics.Color.green(c) * a) / 255;
            int b = (android.graphics.Color.blue(surface) * (255 - a) + android.graphics.Color.blue(c) * a) / 255;
            bg.setColor(android.graphics.Color.rgb(r, g, b));
            int border = (c & 0x00FFFFFF) | (84 << 24);   // ~33%
            bg.setStroke(Math.max(1, dp(1)), border);
        }

        void setMessage(CharSequence msg) {
            if (!TextUtils.equals(text.getText(), msg)) text.setText(msg);
        }

        void schedule(long ms) {
            removeCallbacks(hideRun);
            postDelayed(hideRun, ms);
        }

        void animateIn() {
            boolean anim = Fx.motion(getContext());
            if (!anim) {
                icon.startDraw();
                return;
            }
            setAlpha(0f);
            setScaleX(0.82f);
            setScaleY(0.82f);
            setTranslationY(-dp(22));
            animate().alpha(1f).scaleX(1f).scaleY(1f).translationY(0f).setDuration(SHOW_MS)
                    .setInterpolator(new OvershootInterpolator(1.7f)).start();
            postDelayed(icon::startDraw, ICON_DELAY_MS);
        }

        void hide(boolean animated) {
            if (hiding) return;
            hiding = true;
            removeCallbacks(hideRun);
            if (!animated || !Fx.motion(getContext())) {
                detach();
                return;
            }
            animate().alpha(0f).scaleX(0.9f).scaleY(0.9f).translationY(-dp(18)).setDuration(HIDE_MS)
                    .setInterpolator(new AccelerateInterpolator()).withEndAction(this::detach).start();
        }

        void detach() {
            hiding = true;
            removeCallbacks(hideRun);
            animate().cancel();
            if (toneAnim != null) toneAnim.cancel();
            ViewGroup p = (ViewGroup) getParent();
            if (p != null) p.removeView(this);
            if (cur.get() == this) cur = new WeakReference<>(null);
        }

        /** BUSY becomes OK or ERR in place: colour, icon, text and a small pop. */
        void morph(final int to, final CharSequence msg) {
            removeCallbacks(hideRun);
            type = to;
            final int target = StatusIcon.colorFor(getContext(), to);
            final boolean anim = Fx.motion(getContext());
            icon.morph(to);
            if (toneAnim != null) toneAnim.cancel();
            if (!anim) {
                applyTone(target);
                text.setText(msg);
                setAlpha(1f);
                setScaleX(1f);
                setScaleY(1f);
                setTranslationY(0f);
                schedule(to == StatusIcon.ERR ? ERR_MS : OK_MS);
                return;
            }
            final int from = tone;
            final ArgbEvaluator ev = new ArgbEvaluator();
            toneAnim = ValueAnimator.ofFloat(0f, 1f);
            toneAnim.setDuration(300);
            toneAnim.addUpdateListener(a -> applyTone((Integer) ev.evaluate((float) a.getAnimatedValue(), from, target)));
            toneAnim.start();

            text.animate().cancel();
            text.animate().alpha(0f).translationY(dp(6)).setDuration(110).withEndAction(() -> {
                text.setText(msg);
                text.setTranslationY(-dp(10));
                text.animate().alpha(1f).translationY(0f).setDuration(240)
                        .setInterpolator(new DecelerateInterpolator()).start();
            }).start();

            animate().cancel();
            animate().alpha(1f).translationY(0f).scaleX(1.08f).scaleY(1.08f).setDuration(140)
                    .setInterpolator(new DecelerateInterpolator()).withEndAction(() ->
                            animate().scaleX(1f).scaleY(1f).setDuration(Motion.NORMAL)
                                    .setInterpolator(new OvershootInterpolator()).start()).start();
            schedule((to == StatusIcon.ERR ? ERR_MS : OK_MS) + 400);
        }
    }
}
