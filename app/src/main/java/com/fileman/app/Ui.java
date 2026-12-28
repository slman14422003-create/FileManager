package com.fileman.app;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.InputType;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.Spinner;
import android.widget.TextView;

import androidx.appcompat.widget.SwitchCompat;
import androidx.core.content.ContextCompat;

import java.util.List;

public final class Ui {
    private Ui() {
    }

    /** Gives a view a soft "press in, spring back" scale animation. */
    static boolean isRtl(Context c) {
        return c.getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
    }

    public static void press(Context c, View v) {
        if (v == null || v.getTag(R.id.tag_press) != null) return;   // once per (recycled) view
        v.setTag(R.id.tag_press, Boolean.TRUE);
        if (v.getStateListAnimator() != null || !Fx.motion(c)) return;
        v.setStateListAnimator(android.animation.AnimatorInflater.loadStateListAnimator(c, R.animator.press_scale));
    }

    /** A list row answers a touch by lighting up, never by shrinking. */
    public static void pressRow(Context c, View v) {
        if (v == null || v.getTag(R.id.tag_press) != null) return;
        v.setTag(R.id.tag_press, Boolean.TRUE);
        android.graphics.drawable.StateListDrawable st = new android.graphics.drawable.StateListDrawable();
        st.addState(new int[]{android.R.attr.state_pressed},
                new android.graphics.drawable.ColorDrawable(color(c, R.color.row_press)));
        st.addState(new int[0], new android.graphics.drawable.ColorDrawable(0));
        st.setExitFadeDuration(180);
        v.setForeground(st);
    }

    /** Fades and slides a freshly shown item up into place; index staggers neighbouring items. */
    public static void enter(View v, int index) {
        if (v == null) return;
        v.animate().cancel();
        if (!Fx.motion(v.getContext())) {
            v.setAlpha(1f);
            v.setTranslationY(0f);
            return;
        }
        int tier = Fx.tier(v.getContext());
        if (tier == Fx.TIER_LITE) {
            v.setAlpha(1f);
            v.setTranslationY(0f);
            return;
        }
        v.setAlpha(0f);
        v.setTranslationY(dp(v.getContext(), 8));
        v.animate().alpha(1f).translationY(0f)
                .setStartDelay(Math.min(Math.max(index, 0), tier == Fx.TIER_FULL ? 5 : 3) * 18L)
                .setDuration(Fx.dur(v.getContext(), Motion.NORMAL))
                .setInterpolator(Motion.OUT)
                .start();
    }

    /** Glyph colour of the unified outline icon style — a soft neutral that adapts to day/night. */
    public static int outlineGlyph(Context c) {
        return color(c, R.color.text_secondary);
    }

    /** Unified minimalist icon box: a soft neutral card that follows the current theme (light grey by
     *  day, elevated dark grey by night) — never a flat black square. */
    public static android.graphics.drawable.Drawable outlineBox(final Context c, final float radiusPx) {
        return cachedShape(c, (1L << 62) | (Float.floatToIntBits(radiusPx) & 0xFFFFFFFFL), () -> buildOutlineBox(c, radiusPx));
    }

    private static android.graphics.drawable.Drawable buildOutlineBox(Context c, float radiusPx) {
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setCornerRadius(radiusPx);
        g.setColor(color(c, R.color.surface_high));
        g.setStroke(Math.max(1, dp(c, 1)), color(c, R.color.stroke_soft));
        return g;
    }

    /** Home-screen tile: outline box with ~26% corners, like the iOS app-icon squircle. */
    public static android.graphics.drawable.Drawable iconTile(Context c, int sizePx) {
        return outlineBox(c, sizePx * 0.26f);
    }

    /**
     * Colourful squircle tile, like the iOS Settings app icon grid.
     * {@code solidFill} true: a fully-saturated square in {@code colorRes} with a white glyph (primary actions).
     * {@code solidFill} false: a soft tinted wash of {@code colorRes} with a coloured glyph (secondary actions).
     */
    public static android.graphics.drawable.Drawable colorTile(final Context c, final int sizePx, final int colorRes,
                                                               final boolean solidFill) {
        long key = (1L << 61) | ((long) sizePx << 32) | ((long) colorRes << 1) | (solidFill ? 1L : 0L);
        return cachedShape(c, key, () -> buildColorTile(c, sizePx, colorRes, solidFill));
    }

    private static android.graphics.drawable.Drawable buildColorTile(Context c, int sizePx, int colorRes, boolean solidFill) {
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setCornerRadius(sizePx * 0.26f);
        int tint = color(c, colorRes);
        if (solidFill) {
            g.setColor(tint);
        } else {
            g.setColor((tint & 0x00FFFFFF) | 0x24000000);
            g.setStroke(Math.max(1, dp(c, 1)), (tint & 0x00FFFFFF) | 0x3D000000);
        }
        return g;
    }

    /** Applies the outline style to a small list/row icon: soft neutral box, themed line glyph. */
    public static void outlineIcon(Context c, ImageView iv, int cornerDp) {
        iv.setImageTintList(ColorStateList.valueOf(outlineGlyph(c)));
        iv.setBackground(outlineBox(c, dp(c, cornerDp)));
    }

    /** iOS Settings style icon chip: 28dp rounded square (7dp radius) in a system colour with a white 16dp glyph. */
    /** Rows that do not choose a colour share the theme accent: one calm list, not a rainbow. */
    public static int autoChip(Context c, int iconRes) {
        return color(c, R.color.accent);
    }

    public static void iconChip(Context c, ImageView iv, final int argb) {
        iv.setImageTintList(ColorStateList.valueOf(0xFFFFFFFF));
        iv.setBackground(chipBox(c, argb));
        int pad = dp(c, 6);
        iv.setPadding(pad, pad, pad, pad);
    }

    private static android.graphics.drawable.Drawable chipBox(final Context c, final int argb) {
        return cachedShape(c, (1L << 60) | (argb & 0xFFFFFFFFL), () -> {
            GradientDrawable g = new GradientDrawable();
            g.setCornerRadius(dpf(c, 7));
            g.setColor(argb);
            return g;
        });
    }

    public static float dpf(Context c, float v) {
        return v * c.getResources().getDisplayMetrics().density;
    }

    public static int dp(Context c, int v) {
        return (int) (v * c.getResources().getDisplayMetrics().density);
    }

    /**
     * Colour by resource id. The accent family follows the user's colour theme (resolved through the
     * context's theme); every other colour comes from the day / night resources.
     */
    private static final java.util.WeakHashMap<android.content.res.Resources.Theme, android.util.SparseIntArray> COLORS =
            new java.util.WeakHashMap<>();
    private static final java.util.WeakHashMap<android.content.res.Resources.Theme,
            java.util.HashMap<Long, android.graphics.drawable.Drawable.ConstantState>> SHAPES = new java.util.WeakHashMap<>();

    /** Forgets resolved colours and shapes; called whenever a theme is (re)applied. */
    static void clearCaches() {
        synchronized (COLORS) {
            COLORS.clear();
            SHAPES.clear();
        }
    }

    /** Forgets only what was resolved against one theme, so opening a screen does not cold-start the others. */
    static void clearCaches(android.content.res.Resources.Theme theme) {
        synchronized (COLORS) {
            COLORS.remove(theme);
            SHAPES.remove(theme);
        }
    }

    public static int color(Context c, int res) {
        android.content.res.Resources.Theme th = c.getTheme();
        synchronized (COLORS) {
            android.util.SparseIntArray m = COLORS.get(th);
            if (m != null) {
                int i = m.indexOfKey(res);
                if (i >= 0) return m.valueAt(i);
            }
        }
        int v = resolveColor(c, res);
        synchronized (COLORS) {
            android.util.SparseIntArray m = COLORS.get(th);
            if (m == null) {
                m = new android.util.SparseIntArray();
                COLORS.put(th, m);
            }
            m.put(res, v);
        }
        return v;
    }

    private static android.graphics.drawable.Drawable cachedShape(Context c, long key,
                                                                  java.util.function.Supplier<android.graphics.drawable.Drawable> make) {
        android.content.res.Resources.Theme th = c.getTheme();
        android.graphics.drawable.Drawable.ConstantState cs = null;
        synchronized (COLORS) {
            java.util.HashMap<Long, android.graphics.drawable.Drawable.ConstantState> m = SHAPES.get(th);
            if (m != null) cs = m.get(key);
        }
        if (cs != null) return cs.newDrawable(c.getResources());
        android.graphics.drawable.Drawable d = make.get();
        android.graphics.drawable.Drawable.ConstantState s = d.getConstantState();
        if (s != null) {
            synchronized (COLORS) {
                java.util.HashMap<Long, android.graphics.drawable.Drawable.ConstantState> m = SHAPES.get(th);
                if (m == null) {
                    m = new java.util.HashMap<>();
                    SHAPES.put(th, m);
                }
                m.put(key, s);
            }
        }
        return d;
    }

    private static int resolveColor(Context c, int res) {
        int attr = 0;
        if (res == R.color.accent) attr = R.attr.cAccent;
        else if (res == R.color.accent_text) attr = R.attr.cAccentText;
        else if (res == R.color.accent_soft) attr = R.attr.cAccentSoft;
        else if (res == R.color.on_accent) attr = R.attr.cOnAccent;
        else if (res == R.color.brand_start) attr = R.attr.cBrandStart;
        else if (res == R.color.brand_mid) attr = R.attr.cBrandMid;
        else if (res == R.color.brand_end) attr = R.attr.cBrandEnd;
        else if (res == R.color.bg) attr = R.attr.cBg;
        else if (res == R.color.bg_group) attr = R.attr.cGroupBg;
        else if (res == R.color.surface) attr = R.attr.cSurface;
        else if (res == R.color.surface_high) attr = R.attr.cSurfaceHigh;
        else if (res == R.color.field) attr = R.attr.cField;
        else if (res == R.color.stroke) attr = R.attr.cStroke;
        else if (res == R.color.stroke_soft) attr = R.attr.cStrokeSoft;
        else if (res == R.color.text_primary) attr = R.attr.cTextPrimary;
        else if (res == R.color.text_secondary) attr = R.attr.cTextSecondary;
        else if (res == R.color.text_hint) attr = R.attr.cTextHint;
        else if (res == R.color.neutral_soft) attr = R.attr.cNeutralSoft;
        if (attr != 0) {
            android.util.TypedValue tv = new android.util.TypedValue();
            if (c.getTheme().resolveAttribute(attr, tv, true)
                    && tv.type >= android.util.TypedValue.TYPE_FIRST_COLOR_INT
                    && tv.type <= android.util.TypedValue.TYPE_LAST_COLOR_INT) {
                return tv.data;
            }
        }
        return ContextCompat.getColor(c, res);
    }

    public static EditText edit(Context c, CharSequence hint, CharSequence text) {
        EditText e = new EditText(c);
        e.setHint(hint);
        if (text != null) e.setText(text);
        e.setBackgroundResource(R.drawable.bg_input);
        e.setTextColor(color(c, R.color.text_primary));
        e.setHintTextColor(color(c, R.color.text_hint));
        e.setTextSize(15);
        e.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        e.setMinHeight(dp(c, 52));
        int p = dp(c, 14);
        e.setPaddingRelative(dp(c, 18), p, dp(c, 18), p);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(c, 10);
        e.setLayoutParams(lp);
        return e;
    }

    /** Restyles an {@link #edit} field as the app's pill search field (same look as the files / home search bars). */
    public static EditText searchStyle(Context c, EditText e) {
        e.setBackgroundResource(R.drawable.bg_search);
        e.setMinHeight(dp(c, 44));
        e.setPaddingRelative(dp(c, 16), dp(c, 10), dp(c, 16), dp(c, 10));
        e.setTextSize(14);
        android.graphics.drawable.Drawable d = ContextCompat.getDrawable(c, R.drawable.ic_search);
        if (d != null) {
            d = d.mutate();
            d.setTint(color(c, R.color.text_hint));
            d.setBounds(0, 0, dp(c, 20), dp(c, 20));
            e.setCompoundDrawablesRelative(d, null, null, null);
            e.setCompoundDrawablePadding(dp(c, 10));
        }
        return e;
    }

    /** Multi-line input (notes, comments, descriptions). */
    public static EditText editMulti(Context c, CharSequence hint, CharSequence text, int minLines) {
        EditText e = edit(c, hint, text);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        e.setMinLines(minLines);
        e.setMaxLines(10);
        e.setGravity(Gravity.TOP | Gravity.START);
        return e;
    }

    public static CheckBox check(Context c, int textRes, boolean checked) {
        CheckBox cb = new CheckBox(c);
        cb.setText(textRes);
        cb.setChecked(checked);
        cb.setTextColor(color(c, R.color.text_primary));
        cb.setTextSize(15);
        cb.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        cb.setButtonDrawable(R.drawable.bg_check);
        cb.setBackground(null);
        cb.setMinHeight(dp(c, 48));
        cb.setPaddingRelative(dp(c, 10), 0, 0, 0);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(c, 2);
        cb.setLayoutParams(lp);
        return cb;
    }

    /** A selectable card row (icon, title, note, round check) used by every cleanup / organize list. */
    public static View pickRow(Context c, ViewGroup parent, int icon, String title, String sub, boolean checked,
                               final java.util.function.Consumer<Boolean> onChange) {
        final View v = LayoutInflater.from(c).inflate(R.layout.item_row, parent, false);
        RowAdapter.bind(c, v, new Row(icon, false, title, sub, false, false));
        final ImageView mark = v.findViewById(R.id.chevron);
        mark.setImageResource(R.drawable.bg_check);
        mark.setImageTintList(null);
        ViewGroup.LayoutParams lp = mark.getLayoutParams();
        lp.width = dp(c, 24);
        lp.height = dp(c, 24);
        mark.setLayoutParams(lp);
        mark.setVisibility(View.VISIBLE);
        mark.setSelected(checked);
        v.setTag(R.id.tag_pick, checked);
        v.setOnClickListener(x -> {
            boolean on = !Boolean.TRUE.equals(v.getTag(R.id.tag_pick));
            v.setTag(R.id.tag_pick, on);
            mark.setSelected(on);
            Fx.tick(v);
            if (onChange != null) onChange.accept(on);
        });
        return v;
    }

    public static LinearLayout box(Context c) {
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(c, 22), dp(c, 12), dp(c, 22), 0);
        return box;
    }

    public static void tint(Context c, ProgressBar bar) {
        ColorStateList accent = ColorStateList.valueOf(color(c, R.color.accent));
        bar.setProgressTintList(accent);
        bar.setIndeterminateTintList(accent);
    }

    /** Same look as the "working…" dialog bar: a thicker, fully-rounded pill instead of the thin system line. */
    public static void tintRounded(Context c, ProgressBar bar) {
        tint(c, bar);
        bar.setProgressDrawable(c.getDrawable(R.drawable.progress_rounded));
        ViewGroup.LayoutParams p = bar.getLayoutParams();
        int h = dp(c, 6);
        if (p != null) {
            p.height = h;
            bar.setLayoutParams(p);
        } else {
            bar.setMinimumHeight(h);
        }
    }

    /** Eases a progress bar to {@code target} (0..max) instead of snapping, so transfer updates feel alive. */
    public static void animateProgress(ProgressBar bar, int target) {
        if (bar == null) return;
        int from = bar.getProgress();
        if (from == target) return;
        android.animation.ValueAnimator va = android.animation.ValueAnimator.ofInt(from, target);
        va.setDuration(Motion.SLOW);
        va.setInterpolator(Motion.OUT);
        va.addUpdateListener(a -> bar.setProgress((int) a.getAnimatedValue()));
        va.start();
    }

    /** Pops a freshly-shown "success" view in with a gentle scale + fade (checkmark / done cards). */
    public static void successPop(View v) {
        if (v == null) return;
        v.setScaleX(0.7f);
        v.setScaleY(0.7f);
        v.setAlpha(0f);
        v.animate().scaleX(1f).scaleY(1f).alpha(1f)
                .setDuration(Motion.NORMAL)
                .setInterpolator(Motion.OUT)
                .start();
    }

    public static TextView label(Context c, CharSequence text) {
        TextView t = new TextView(c);
        t.setText(text);
        t.setTextColor(color(c, R.color.text_secondary));
        t.setTextSize(13);
        t.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        t.setPaddingRelative(dp(c, 6), dp(c, 6), dp(c, 6), dp(c, 4));
        return t;
    }

    public static Spinner spinner(Context c, List<String> items, int selected) {
        Spinner sp = new Spinner(c);
        ArrayAdapter<String> a = new ArrayAdapter<>(c, R.layout.spinner_item, items);
        a.setDropDownViewResource(R.layout.spinner_dropdown_item);
        sp.setAdapter(a);
        if (selected >= 0 && selected < items.size()) sp.setSelection(selected);
        sp.setBackgroundResource(R.drawable.bg_spinner);
        sp.setPaddingRelative(dp(c, 16), dp(c, 6), dp(c, 44), dp(c, 6));
        sp.setPopupBackgroundResource(R.drawable.bg_popup);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(c, 52));
        lp.bottomMargin = dp(c, 10);
        sp.setLayoutParams(lp);
        return sp;
    }

    /** A small selectable filter chip. */
    public static TextView chip(Context c, CharSequence text, boolean selected) {
        TextView t = new TextView(c);
        t.setText(text);
        t.setTextSize(14);
        t.setSingleLine(true);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        int ph = dp(c, 16);
        int pv = dp(c, 8);
        t.setPadding(ph, pv, ph, pv);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginEnd(dp(c, 8));
        t.setLayoutParams(lp);
        setChip(c, t, selected);
        press(c, t);
        return t;
    }

    public static void setChip(Context c, TextView t, boolean selected) {
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(c, 100));
        g.setColor(color(c, selected ? R.color.accent : R.color.neutral_soft));
        t.setBackground(g);
        t.setTextColor(color(c, selected ? R.color.on_accent : R.color.text_primary));
    }

    public static TextView sectionTitle(Context c, CharSequence text) {
        TextView t = new TextView(c);
        t.setText(text);
        t.setTextColor(color(c, R.color.text_secondary));
        t.setTextSize(13);
        t.setAllCaps(false);
        t.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        t.setPaddingRelative(dp(c, 32), dp(c, 24), dp(c, 32), dp(c, 7));
        return t;
    }

    /** Body text block with horizontal page padding. */
    public static TextView body(Context c, CharSequence text, int sizeSp, int colorRes) {
        TextView t = new TextView(c);
        t.setText(text);
        t.setTextColor(color(c, colorRes));
        t.setTextSize(sizeSp);
        t.setLineSpacing(0, 1.15f);
        t.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        t.setPaddingRelative(dp(c, 32), dp(c, 6), dp(c, 32), dp(c, 6));
        t.setTextIsSelectable(true);
        return t;
    }

    public static Button button(Context c, int textRes, boolean primary) {
        Button b = new Button(c);
        b.setText(textRes);
        b.setAllCaps(false);
        b.setBackgroundResource(primary ? R.drawable.btn_primary : R.drawable.btn_secondary);
        b.setTextColor(color(c, primary ? R.color.on_accent : R.color.text_primary));
        b.setTextSize(17);
        b.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        b.setMinHeight(dp(c, 52));
        press(c, b);
        return b;
    }

    /** A horizontal progress bar made of two weighted views (0..100). */
    public static View bar(Context c, double percent, int colorRes) {
        return bar(c, percent, colorRes, 26, 8);
    }

    /** Same bar with custom side margin and bottom margin (dp). */
    public static View bar(Context c, double percent, int colorRes, int sideDp, int bottomDp) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(c, 6));
        lp.setMargins(dp(c, sideDp), dp(c, 2), dp(c, sideDp), dp(c, bottomDp));
        l.setLayoutParams(lp);
        float pct = (float) Math.max(1, Math.min(100, percent));
        View fill = new View(c);
        GradientDrawable g1 = new GradientDrawable();
        g1.setCornerRadius(dp(c, 6));
        if (colorRes == R.color.accent) {   // the brand gradient (same colours as the app icon)
            g1.setOrientation(GradientDrawable.Orientation.LEFT_RIGHT);
            g1.setColors(new int[]{color(c, R.color.brand_start), color(c, R.color.brand_mid), color(c, R.color.brand_end)});
        } else {
            g1.setColor(color(c, colorRes));
        }
        fill.setBackground(g1);
        fill.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, pct));
        View rest = new View(c);
        GradientDrawable g2 = new GradientDrawable();
        g2.setCornerRadius(dp(c, 6));
        g2.setColor(color(c, R.color.neutral_soft));
        rest.setBackground(g2);
        rest.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 100f - pct));
        l.addView(fill);
        l.addView(rest);
        return l;
    }

    /** Shapes a row card so rows of one section read as a single rounded group (ChatGPT style). */
    public static void shapeRow(Context c, View v, boolean first, boolean last) {
        shapeRow(c, v, first, last, R.color.surface);
    }

    /** Same as above with a custom fill (used to highlight selected rows). */
    public static void shapeRow(Context c, View v, boolean first, boolean last, int fillRes) {
        View card = v.findViewById(R.id.card);
        if (card == null) return;
        // recycled rows usually keep the same shape: one tag check per bind, drawables come from the per-theme cache
        final View ringNow = card.findViewById(R.id.check);
        final boolean ringOn = ringNow != null && ringNow.getVisibility() == View.VISIBLE;
        final Long shapeKey = ((long) color(c, fillRes) << 32) ^ ((long) color(c, R.color.stroke) * 31L)
                ^ (long) (fillRes * 8 + (ringOn ? 4 : 0) + (first ? 1 : 0) + (last ? 2 : 0));
        if (shapeKey.equals(card.getTag(R.id.tag_shape))) return;
        card.setTag(R.id.tag_shape, shapeKey);
        card.setBackground(rowBackground(c, card, first, last, fillRes));
    }

    /** The layered card background (fill, separator, press flash) for one corner shape, cached per theme. */
    static android.graphics.drawable.Drawable rowBackground(final Context c, final View card, final boolean first,
                                                            final boolean last, final int fillRes) {
        View ic = card.findViewById(R.id.icon);
        int in = 14;
        View ring = card.findViewById(R.id.check);
        if (card.findViewById(R.id.thumb) != null) in = ring != null && ring.getVisibility() == View.VISIBLE ? 102 : 66;
        else if (ic != null && ic.getVisibility() == View.VISIBLE) in = 56;
        final int inset = in;
        long h = 0xcbf29ce484222325L;
        long[] parts = {color(c, fillRes), color(c, R.color.stroke), color(c, R.color.accent), color(c, R.color.row_press),
                fillRes, inset, (first ? 1 : 0) | (last ? 2 : 0)};
        for (long part : parts) h = (h ^ part) * 0x100000001b3L;
        long key = (3L << 60) | (h & 0x0FFFFFFFFFFFFFFFL);
        return cachedShape(c, key, () -> buildRowBackground(c, first, last, fillRes, inset));
    }

    private static android.graphics.drawable.Drawable buildRowBackground(Context c, boolean first, boolean last,
                                                                         int fillRes, int inset) {
        final boolean selected = fillRes == R.color.accent_soft;
        float big = dp(c, 12);   // inset-grouped list: rounded outer corners, square inside
        RowBg.Spec spec = new RowBg.Spec(color(c, fillRes), color(c, R.color.accent), Math.max(1, dp(c, 1)),
                color(c, R.color.stroke), dp(c, inset),
                Math.max(1, Math.round(c.getResources().getDisplayMetrics().density * 0.5f)),
                color(c, R.color.row_press), first ? big : 0f, last ? big : 0f, selected, !last && !selected);
        return new RowBg(spec);
    }

    private static boolean isRow(View v) {
        View card = v.findViewById(R.id.card);
        return card != null && card.getParent() == v;
    }

    static View tile(Context c, int icon, int colorRes, CharSequence title, CharSequence sub, View.OnClickListener click) {
        LinearLayout t = new LinearLayout(c);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setBackgroundResource(R.drawable.bg_tile);
        int p = dp(c, 14);
        t.setPadding(p, p, p, p);
        t.setMinimumHeight(dp(c, 118));
        ImageView chip = new ImageView(c);
        chip.setImageResource(icon);
        chip.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        iconChip(c, chip, color(c, colorRes));
        t.addView(chip, new LinearLayout.LayoutParams(dp(c, 34), dp(c, 34)));
        TextView name = new TextView(c);
        name.setText(title);
        name.setTextSize(15);
        name.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        name.setMaxLines(2);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        name.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        name.setTextColor(color(c, R.color.text_primary));
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(-1, -2);
        np.topMargin = dp(c, 12);
        t.addView(name, np);
        if (sub != null && sub.length() > 0) {
            TextView s = new TextView(c);
            s.setText(sub);
            s.setTextSize(12);
            s.setMaxLines(2);
            s.setEllipsize(android.text.TextUtils.TruncateAt.END);
            s.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
            s.setTextColor(color(c, R.color.text_secondary));
            LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, -2);
            sp.topMargin = dp(c, 2);
            t.addView(s, sp);
        }
        press(c, t);
        t.setOnClickListener(click);
        return t;
    }

    static View grid(Context c, List<View> tiles) {
        int cols = Layout.isWide(c) ? Layout.columns(c, 2, 4) : 2;
        LinearLayout grid = new LinearLayout(c);
        grid.setOrientation(LinearLayout.VERTICAL);
        int edge = Math.max(0, Layout.gutter(c) - dp(c, 5));
        grid.setPadding(edge, 0, edge, 0);
        for (int i = 0; i < tiles.size(); i += cols) {
            LinearLayout row = new LinearLayout(c);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setBaselineAligned(false);
            for (int k = 0; k < cols; k++) {
                View cell = i + k < tiles.size() ? tiles.get(i + k) : new View(c);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                        i + k < tiles.size() ? ViewGroup.LayoutParams.MATCH_PARENT : 0, 1f);
                lp.setMargins(dp(c, 5), dp(c, 5), dp(c, 5), dp(c, 5));
                row.addView(cell, lp);
            }
            grid.addView(row, new LinearLayout.LayoutParams(-1, -2));
        }
        return grid;
    }

    /** Groups every run of consecutive row cards inside a container. */
    public static void group(Context c, ViewGroup g) {
        int n = g.getChildCount();
        for (int i = 0; i < n; i++) {
            View v = g.getChildAt(i);
            if (!isRow(v)) continue;
            boolean first = i == 0 || !isRow(g.getChildAt(i - 1));
            boolean last = i == n - 1 || !isRow(g.getChildAt(i + 1));
            shapeRow(c, v, first, last);
        }
    }

    /** Keeps row groups shaped automatically while a screen adds or removes rows. */
    public static void autoGroup(final Context c, final ViewGroup g) {
        final Runnable r = () -> group(c, g);
        g.setOnHierarchyChangeListener(new ViewGroup.OnHierarchyChangeListener() {
            @Override
            public void onChildViewAdded(View parent, View child) {
                int idx = g.indexOfChild(child);
                if (idx >= 0 && idx < 14 && child.getVisibility() == View.VISIBLE) enter(child, idx);
                g.removeCallbacks(r);
                g.post(r);
            }

            @Override
            public void onChildViewRemoved(View parent, View child) {
                g.removeCallbacks(r);
                g.post(r);
            }
        });
    }

    /** Inflates a row and binds it. */
    public static View rowView(Context c, ViewGroup parent, Row row, View.OnClickListener click) {
        View v = LayoutInflater.from(c).inflate(R.layout.item_row, parent, false);
        RowAdapter.bind(c, v, row);
        if (click != null) v.setOnClickListener(click);
        return v;
    }

    // ------------------------------------------------------------------ settings building blocks

    /** Gives a view full-width layout params with the page margins used by every row card. */
    public static <T extends View> T block(Context c, T v) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(Math.max(dp(c, 16), Layout.gutter(c)), dp(c, 10), Math.max(dp(c, 16), Layout.gutter(c)), dp(c, 6));
        v.setLayoutParams(lp);
        return v;
    }

    /** Rounded surface that holds a label + input (or spinner) so form fields sit on a card. */
    public static LinearLayout formCard(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setBackgroundResource(R.drawable.bg_card);
        l.setPaddingRelative(dp(c, 16), dp(c, 12), dp(c, 16), dp(c, 6));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(Math.max(dp(c, 16), Layout.gutter(c)), dp(c, 2), Math.max(dp(c, 16), Layout.gutter(c)), dp(c, 6));
        l.setLayoutParams(lp);
        return l;
    }

    /** A rounded note / status card with wrapped text (release notes, hints, errors). */
    public static TextView noteCard(Context c, CharSequence text, int colorRes) {
        TextView t = new TextView(c);
        t.setText(text);
        t.setTextColor(color(c, colorRes));
        t.setTextSize(14);
        t.setLineSpacing(0, 1.2f);
        t.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        t.setBackgroundResource(R.drawable.bg_note);
        t.setPaddingRelative(dp(c, 18), dp(c, 14), dp(c, 18), dp(c, 14));
        t.setTextIsSelectable(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(Math.max(dp(c, 16), Layout.gutter(c)), dp(c, 4), Math.max(dp(c, 16), Layout.gutter(c)), dp(c, 6));
        t.setLayoutParams(lp);
        return t;
    }

    /** A settings row with a title, optional description and an on/off switch. */
    public static final class Toggle {
        public final View view;
        private final SwitchCompat sw;

        Toggle(View view, SwitchCompat sw) {
            this.view = view;
            this.sw = sw;
        }

        public boolean isChecked() {
            return sw.isChecked();
        }

        public void setChecked(boolean on) {
            sw.setChecked(on);
        }

        public void onChange(CompoundButton.OnCheckedChangeListener l) {
            sw.setOnCheckedChangeListener(l);
        }

        /** Shows the same outline icon box every other settings row has, so rows line up. */
        public Toggle withIcon(int iconRes) {
            ImageView icon = view.findViewById(R.id.icon);
            if (icon != null) {
                icon.setImageResource(iconRes);
                iconChip(view.getContext(), icon, autoChip(view.getContext(), iconRes));
                icon.setVisibility(View.VISIBLE);
            }
            return this;
        }
    }

    public static View hero(Context c, CharSequence name, CharSequence sub) {
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(dp(c, 16), dp(c, 12), dp(c, 16), dp(c, 6));
        ImageView icon = new ImageView(c);
        icon.setImageResource(R.drawable.ic_brand_mark);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xFFFFFFFF, 0xFFEAF3FF});
        g.setCornerRadius(dp(c, 20));
        g.setStroke(1, 0x14000000);
        icon.setBackground(g);
        icon.setClipToOutline(true);
        box.addView(icon, new LinearLayout.LayoutParams(dp(c, 84), dp(c, 84)));
        TextView n = new TextView(c);
        n.setText(name);
        n.setTextColor(color(c, R.color.text_primary));
        n.setTextSize(22);
        n.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        n.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(-2, -2);
        np.topMargin = dp(c, 12);
        box.addView(n, np);
        TextView v = new TextView(c);
        v.setText(sub);
        v.setTextColor(color(c, R.color.text_secondary));
        v.setTextSize(13);
        v.setGravity(Gravity.CENTER);
        box.addView(v, new LinearLayout.LayoutParams(-2, -2));
        return box;
    }

    public static TextView footer(Context c, CharSequence text) {
        TextView t = new TextView(c);
        t.setText(text);
        t.setTextColor(color(c, R.color.text_secondary));
        t.setTextSize(13);
        t.setLineSpacing(0, 1.15f);
        t.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        t.setPaddingRelative(dp(c, 32), dp(c, 8), dp(c, 32), dp(c, 4));
        return t;
    }

    public static Toggle toggle(Context c, ViewGroup parent, int titleRes, int subRes, boolean checked, int iconRes, int iconColor) {
        Toggle t = toggle(c, parent, titleRes, subRes, checked);
        ImageView icon = t.view.findViewById(R.id.icon);
        if (icon != null) {
            icon.setImageResource(iconRes);
            iconChip(c, icon, iconColor != 0 ? iconColor : autoChip(c, iconRes));
            icon.setVisibility(View.VISIBLE);
        }
        return t;
    }

    /** Inflates a switch row. Add {@code result.view} to a container; consecutive rows group into one card. */
    public static Toggle toggle(Context c, ViewGroup parent, int titleRes, int subRes, boolean checked) {
        View v = LayoutInflater.from(c).inflate(R.layout.item_toggle, parent, false);
        ((TextView) v.findViewById(R.id.title)).setText(titleRes);
        TextView sub = v.findViewById(R.id.sub);
        if (subRes != 0) {
            sub.setText(subRes);
            sub.setVisibility(View.VISIBLE);
        }
        final SwitchCompat sw = v.findViewById(R.id.sw);
        // set in code: SwitchCompat's thumb/track attributes are not reliably exposed to XML
        sw.setThumbDrawable(ContextCompat.getDrawable(c, R.drawable.switch_thumb));
        sw.setTrackDrawable(ContextCompat.getDrawable(c, R.drawable.switch_track));
        sw.setShowText(false);
        sw.setChecked(checked);
        v.setOnClickListener(x -> sw.toggle());
        return new Toggle(v, sw);
    }
}
