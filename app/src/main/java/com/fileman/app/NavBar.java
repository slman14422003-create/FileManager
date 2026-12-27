package com.fileman.app;

import android.app.Activity;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import eightbitlab.com.blurview.BlurView;

/** Floating capsule tab bar: Home, Files, Search, Settings. Added to the screen's root column. */
final class NavBar {
    static final int HOME = 0, FILES = 1, SEARCH = 2, SETTINGS = 3;

    private NavBar() {
    }

    private static final android.animation.ArgbEvaluator ARGB = new android.animation.ArgbEvaluator();

    /** The four tab views of one bar, so a tab can be switched without opening another screen. */
    private static final class Tabs {
        final LinearLayout[] items = new LinearLayout[4];
        final ImageView[] icons = new ImageView[4];
        final TextView[] labels = new TextView[4];
        final int[] pillA = new int[4];
        final int[] tint = new int[4];
        final int[] line = new int[4];
        final int[] fill = new int[4];
        final android.animation.ValueAnimator[] anims = new android.animation.ValueAnimator[4];
        LensRow lens;
        int cur;

        private void paint(int i, int alpha, int color) {
            pillA[i] = alpha;
            tint[i] = color;
            if (items[i].getBackground() != null) items[i].getBackground().setAlpha(alpha);
            icons[i].setImageTintList(ColorStateList.valueOf(color));
            labels[i].setTextColor(color);
        }

        /** Moves the selected pill: its alpha and the icon tint ease over FAST instead of snapping. */
        void apply(Activity a, int idx) {
            cur = idx;
            if (lens != null) lens.select(idx == SEARCH || idx < 0 || idx > 3 ? null : items[idx]);
            final int on = Ui.color(a, R.color.accent);
            final int off = Ui.color(a, R.color.text_secondary);
            final boolean animate = Fx.motion(a);
            final long d = Fx.dur(a, Motion.FAST);
            for (int i = 0; i < 4; i++) {
                final int k = i;
                boolean sel = i == idx;
                items[i].setSelected(sel);
                if (fill[i] != 0) icons[i].setImageResource(sel ? fill[i] : line[i]);   // the chosen tab is filled, like iOS
                if (anims[i] != null) {
                    anims[i].cancel();
                    anims[i] = null;
                }
                final int fromA = pillA[i];
                final int fromC = tint[i];
                final int toA = sel ? 255 : 0;
                final int toC = sel ? on : off;
                if (!animate || d <= 0 || (fromA == toA && fromC == toC)) {
                    paint(i, toA, toC);
                    continue;
                }
                android.animation.ValueAnimator va = android.animation.ValueAnimator.ofFloat(0f, 1f);
                va.setDuration(d);
                va.setInterpolator(Motion.OUT);
                va.addUpdateListener(an -> {
                    float f = (float) an.getAnimatedValue();
                    int c = (Integer) ARGB.evaluate(f, fromC, toC);
                    paint(k, Math.round(fromA + (toA - fromA) * f), c);
                });
                va.addListener(new android.animation.AnimatorListenerAdapter() {
                    @Override
                    public void onAnimationEnd(android.animation.Animator an) {
                        paint(k, toA, toC);
                    }
                });
                anims[i] = va;
                va.start();
            }
        }
    }

    private static int lastTab = -1;

    /**
     * What sits behind the bars: a soft fade above them and, over the navigation area at the very bottom, a solid
     * surface so nothing scrolls visibly under the gesture handle. Behind the capsules themselves it stays light.
     */
    private static final class FadePlate extends android.graphics.drawable.Drawable {
        private final View host;
        private final int color, fade, ramp;
        private final android.graphics.Paint paint = new android.graphics.Paint();

        FadePlate(View host, int color, int fade, int ramp) {
            this.host = host;
            this.color = color & 0x00FFFFFF;
            this.fade = fade;
            this.ramp = ramp;
        }

        @Override
        public void draw(android.graphics.Canvas c) {
            int h = getBounds().height();
            if (h <= 0) return;
            Object o = host.getTag(R.id.tag_nav_inset);
            int inset = o instanceof int[] ? ((int[]) o)[1] : 0;
            float solid = inset > 0 ? Math.max(0f, 1f - (inset + 0f) / h) : 1f;
            float rampStart = inset > 0 ? Math.max(0.01f, solid - (float) ramp / h) : 1f;
            float fadeEnd = Math.min(rampStart - 0.001f, (float) fade / h);
            paint.setShader(new android.graphics.LinearGradient(0, 0, 0, h,
                    new int[]{color, color | 0x73000000, color | 0x73000000, color | 0xFF000000, color | 0xFF000000},
                    new float[]{0f, Math.max(0.001f, fadeEnd), rampStart, Math.min(1f, solid), 1f},
                    android.graphics.Shader.TileMode.CLAMP));
            c.drawRect(getBounds(), paint);
        }

        @Override
        public void setAlpha(int alpha) {
        }

        @Override
        public void setColorFilter(android.graphics.ColorFilter cf) {
        }

        @Override
        public int getOpacity() {
            return android.graphics.PixelFormat.TRANSLUCENT;
        }
    }

    /** Scrolling down pulls the bar in (smaller, no names); scrolling up gives it back. Transforms only. */
    private static void shrinkOnScroll(final Activity a, final View wrap, final View bar, final View cap, final Tabs tabs) {
        final View root = a.findViewById(android.R.id.content);
        if (root == null) return;
        final int[] last = {0};
        final boolean[] small = {false};
        root.getViewTreeObserver().addOnScrollChangedListener(() -> {
            if (!wrap.isShown() || Fx.tier(a) == Fx.TIER_LITE) return;
            int y = Blur.scrollOffset(a);
            int dy = y - last[0];
            if (Math.abs(dy) < Ui.dp(a, 8)) return;
            last[0] = y;
            boolean want = dy > 0 && y > Ui.dp(a, 48);
            if (want == small[0]) return;
            small[0] = want;
            for (View v : new View[]{bar, cap}) {   // the capsules shrink; the protective fade stays full width
                v.setPivotX(v.getWidth() / 2f);
                v.setPivotY(v.getHeight());
                v.animate().scaleX(want ? 0.88f : 1f).scaleY(want ? 0.88f : 1f)
                        .setDuration(240).setInterpolator(Motion.OUT).start();
            }
            for (int i = 0; i < tabs.labels.length; i++) {
                TextView t = tabs.labels[i];
                if (t == null || t.getVisibility() == View.GONE) continue;
                t.animate().alpha(want ? 0f : 1f).setDuration(180).start();
                // without its name the icon moves to the middle of the capsule and grows to fill it
                float shift = (t.getHeight() + ((ViewGroup.MarginLayoutParams) t.getLayoutParams()).topMargin) / 2f;
                tabs.icons[i].animate().translationY(want ? shift : 0f).scaleX(want ? 1.22f : 1f).scaleY(want ? 1.22f : 1f)
                        .setDuration(240).setInterpolator(Motion.OUT).start();
            }
                });
    }

    static void select(View bar, Activity a, int idx) {
        java.lang.ref.WeakReference<Tabs> r = TABS.get(bar);
        Tabs t = r != null ? r.get() : null;
        if (t != null) t.apply(a, idx);
    }

    /** Weak on both sides: the bar's click listeners already keep its Tabs alive, so a closed screen is never pinned here. */
    private static final java.util.Map<View, java.lang.ref.WeakReference<Tabs>> TABS = new java.util.WeakHashMap<>();

    static View attach(final Activity a, final int selected) {
        LinearLayout host = Blur.bottomHost(a);
        if (host == null) return null;

        BlurView bar = new BlurView(a);
        BlurView searchCap = new BlurView(a);
        LinearLayout searchRow = new LinearLayout(a);
        searchRow.setGravity(Gravity.CENTER);
        searchRow.setPadding(Ui.dp(a, 4), Ui.dp(a, 4), Ui.dp(a, 4), Ui.dp(a, 4));
        searchCap.addView(searchRow, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        final LensRow row = new LensRow(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(a, 4), Ui.dp(a, 4), Ui.dp(a, 4), Ui.dp(a, 4));
        bar.addView(row, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        int[] iconRes = {R.drawable.ic_home, R.drawable.ic_folder, R.drawable.ic_search, R.drawable.ic_settings};
        int[] labelRes = {R.string.nav_home, R.string.nav_files, R.string.nav_search, R.string.nav_settings};
        final Tabs tabs = new Tabs();
        tabs.cur = selected;
        tabs.lens = row;
        tabs.line[HOME] = R.drawable.ic_home;
        tabs.fill[HOME] = R.drawable.ic_home_fill;
        tabs.line[FILES] = R.drawable.ic_folder;
        tabs.fill[FILES] = R.drawable.ic_folder_fill;
        int on = Ui.color(a, R.color.accent);
        int off = Ui.color(a, R.color.text_secondary);
        for (int i = 0; i < 4; i++) {
            final int idx = i;
            boolean sel = i == selected;
            int tint = sel ? on : off;
            LinearLayout item = new LinearLayout(a);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.CENTER);
            item.setContentDescription(a.getString(labelRes[i]));
            item.setSelected(sel);
            if (i == SEARCH) {   // only the lone search button keeps a pill; the row has the lens
                item.setBackgroundResource(R.drawable.bg_nav_pill);
                item.getBackground().mutate().setAlpha(sel ? 255 : 0);
            }
            tabs.pillA[i] = sel ? 255 : 0;
            tabs.tint[i] = tint;

            ImageView icon = new ImageView(a);
            icon.setImageResource(tabs.fill[i] != 0 && sel ? tabs.fill[i] : iconRes[i]);
            icon.setImageTintList(ColorStateList.valueOf(tint));
            icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
            item.addView(icon, new LinearLayout.LayoutParams(Ui.dp(a, 24), Ui.dp(a, 24)));

            TextView t = new TextView(a);
            t.setText(labelRes[i]);
            t.setTextSize(11);
            t.setSingleLine(true);
            t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            t.setTextColor(tint);
            t.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tp.topMargin = Ui.dp(a, 2);
            item.addView(t, tp);

            tabs.items[i] = item;
            tabs.icons[i] = icon;
            tabs.labels[i] = t;
            Ui.press(a, item);
            item.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                go(a, idx, tabs.cur, tabs);
            });
            if (i == SEARCH) {   // iOS 26: search is its own round glass button next to the bar
                t.setVisibility(View.GONE);
                searchRow.addView(item, new LinearLayout.LayoutParams(Ui.dp(a, 48), Ui.dp(a, 48)));
            } else {
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(a, 48), 1f);
                lp.setMargins(Ui.dp(a, 2), 0, Ui.dp(a, 2), 0);
                row.addView(item, lp);
            }
        }
        LinearLayout wrap = new LinearLayout(a);
        wrap.setOrientation(LinearLayout.HORIZONTAL);
        wrap.setGravity(Gravity.CENTER_VERTICAL);
        wrap.addView(bar, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        sp.setMarginStart(Ui.dp(a, 10));
        wrap.addView(searchCap, sp);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        wrap.setBackground(new FadePlate(wrap, Ui.color(a, R.color.bg), Ui.dp(a, 30), Ui.dp(a, 10)));
        wrap.setPadding(Ui.dp(a, 18), Ui.dp(a, 30), Ui.dp(a, 18), Ui.dp(a, 10));
        bar.setClipChildren(false);
        searchCap.setClipChildren(false);
        wrap.setClipChildren(false);
        wrap.setClipToPadding(false);
        TABS.put(wrap, new java.lang.ref.WeakReference<>(tabs));
        host.addView(wrap, blp);
        Layout.markNav(wrap);
        Layout.refreshNav(a);
        Blur.glass(a, bar, 100, Blur.ALPHA_CAPSULE, true);
        Blur.glass(a, searchCap, 100, Blur.ALPHA_CAPSULE, true);
        // the lens starts where the previous screen left it and flows to this tab
        final int from = lastTab;
        lastTab = selected;
        row.post(() -> {
            if (selected == SEARCH || selected < 0 || selected > 3) return;
            if (from >= 0 && from != selected && from != SEARCH) row.place(tabs.items[from]);
            row.select(tabs.items[selected]);
        });
        shrinkOnScroll(a, wrap, bar, searchCap, tabs);
        // switching tabs keeps the bar where it is (no flicker); only a fresh entry slides it in
        if (!a.getIntent().getBooleanExtra(Motion.EXTRA_FADE, false) && Fx.motion(a)) {
            wrap.setAlpha(0f);
            wrap.setTranslationY(Ui.dp(a, 16));
            wrap.animate().alpha(1f).translationY(0f).setDuration(Fx.dur(a, Motion.NORMAL))
                    .setInterpolator(Motion.OUT).start();
        }
        return wrap;
    }

    private static void go(Activity a, int idx, int selected, Tabs tabs) {
        if (idx == selected) return;
        if (a instanceof FileManagerActivity && (idx == FILES || idx == SEARCH)
                && (selected == FILES || selected == SEARCH)) {
            tabs.apply(a, idx);
            ((FileManagerActivity) a).tabSwitch(idx == SEARCH);
            return;
        }
        Intent i;
        switch (idx) {
            case HOME:
                i = new Intent(a, HomeActivity.class);
                break;
            case FILES:
                i = new Intent(a, FileManagerActivity.class);
                break;
            case SEARCH:
                i = new Intent(a, FileManagerActivity.class);
                i.putExtra("search", true);
                break;
            default:
                i = new Intent(a, SettingsActivity.class);
                break;
        }
        launch(a, i, idx > selected);
    }

    /** Brings the already-running tab to the front (it is created only the first time), with the tab slide. */
    private static void launch(Activity a, Intent i, boolean forward) {
        i.addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT | Intent.FLAG_ACTIVITY_NO_ANIMATION);
        i.putExtra(Motion.EXTRA_FADE, true);
        a.startActivity(i);
        if (Fx.motion(a)) {   // a higher tab slides in from the end side, a lower one from the start side
            a.overridePendingTransition(forward ? R.anim.tab_in : R.anim.tab_in_rev, R.anim.tab_out);
        } else {
            a.overridePendingTransition(0, 0);
        }
    }

    /** Back from Files (root) or Settings: Home is below every other tab, so it slides in from the start side. */
    static void home(Activity a) {
        launch(a, new Intent(a, HomeActivity.class), false);
    }
}
