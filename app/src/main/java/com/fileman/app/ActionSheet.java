package com.fileman.app;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.widget.SwitchCompat;
import androidx.core.content.ContextCompat;
import androidx.dynamicanimation.animation.DynamicAnimation;
import androidx.dynamicanimation.animation.SpringForce;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * The one bottom sheet of the app: glass panel, grip, title, optional subtitle and sections of grouped rows.
 * A row can show a detail line, a check, a switch or be dangerous; a section can also hold a segmented control.
 */
final class ActionSheet {
    /** Round tile used by the older tile layout (viewer sheets). */
    static final class Item {
        final int icon;
        final String label;
        final Runnable run;
        BooleanSupplier active;
        boolean keepOpen;

        Item(int icon, String label, Runnable run) {
            this.icon = icon;
            this.label = label;
            this.run = run;
        }

        Item toggle(BooleanSupplier state) {
            this.active = state;
            this.keepOpen = true;
            return this;
        }
    }

    interface Toggled {
        void on(boolean checked);
    }

    interface Picked {
        void on(int index);
    }

    static final class Row {
        final int icon;
        final CharSequence label;
        CharSequence detail;
        Boolean checked;
        boolean danger, keepOpen, hasSwitch, switchOn;
        Runnable click;
        Toggled onToggle;
        int action;
        boolean actionOn;
        CharSequence actionLabel;
        Runnable onAction;

        Row(int icon, CharSequence label) {
            this.icon = icon;
            this.label = label;
        }

        Row detail(CharSequence d) {
            this.detail = d;
            return this;
        }

        Row checked(boolean on) {
            this.checked = on;
            return this;
        }

        Row danger() {
            this.danger = true;
            return this;
        }

        Row keepOpen() {
            this.keepOpen = true;
            return this;
        }

        Row onClick(Runnable r) {
            this.click = r;
            return this;
        }

        Row action(int icon, boolean on, CharSequence label, Runnable r) {
            this.action = icon;
            this.actionOn = on;
            this.actionLabel = label;
            this.onAction = r;
            return this;
        }

        Row toggle(boolean on, Toggled t) {
            this.hasSwitch = true;
            this.switchOn = on;
            this.onToggle = t;
            this.keepOpen = true;
            return this;
        }
    }

    static final class Segment {
        final CharSequence[] labels;
        int selected;
        final Picked picked;

        Segment(CharSequence[] labels, int selected, Picked picked) {
            this.labels = labels;
            this.selected = selected;
            this.picked = picked;
        }
    }

    private static final class Section {
        final CharSequence header;
        final List<Object> rows = new ArrayList<>();

        Section(CharSequence header) {
            this.header = header;
        }
    }

    static final class Builder {
        private final Context c;
        private CharSequence title, subtitle;
        private int badge;
        private List<Item> tiles;
        private final List<Section> sections = new ArrayList<>();
        private Section cur;

        private Builder(Context c) {
            this.c = c;
        }

        Builder title(CharSequence t) {
            this.title = t;
            return this;
        }

        Builder subtitle(CharSequence s) {
            this.subtitle = s;
            return this;
        }

        Builder badge(int icon) {
            this.badge = icon;
            return this;
        }

        Builder tiles(List<Item> t) {
            this.tiles = t;
            return this;
        }

        /** Starts a new grouped card; header may be null. */
        Builder section(CharSequence header) {
            cur = new Section(header);
            sections.add(cur);
            return this;
        }

        Builder section(int headerRes) {
            return section(c.getString(headerRes));
        }

        Builder row(Row r) {
            if (cur == null) section((CharSequence) null);
            cur.rows.add(r);
            return this;
        }

        Builder row(int icon, CharSequence label, Runnable click) {
            return row(new Row(icon, label).onClick(click));
        }

        Builder segment(CharSequence[] labels, int selected, Picked p) {
            if (cur == null) section((CharSequence) null);
            cur.rows.add(new Segment(labels, selected, p));
            return this;
        }

        AlertDialog show() {
            return ActionSheet.build(c, this);
        }
    }

    private ActionSheet() {
    }

    static Builder with(Context c) {
        return new Builder(c);
    }

    /** Older entry point: round tiles on top and one card of rows. */
    static AlertDialog show(final Context c, String title, String subtitle, int badgeIcon,
                            List<Item> tiles, List<Item> rows) {
        Builder b = with(c).title(title).subtitle(subtitle).badge(badgeIcon).tiles(tiles);
        if (rows != null && !rows.isEmpty()) {
            b.section((CharSequence) null);
            for (Item it : rows) b.row(new Row(it.icon, it.label).onClick(it.run));
        }
        return b.show();
    }

    // ------------------------------------------------------------------ build

    private static List<Section> normalize(List<Section> in) {
        List<Section> out = new ArrayList<>();
        Section dangerous = new Section(null);
        for (Section s : in) {
            Section keep = new Section(s.header);
            for (Object o : s.rows) {
                if (o instanceof Row && ((Row) o).danger) dangerous.rows.add(o);
                else keep.rows.add(o);
            }
            if (!keep.rows.isEmpty()) out.add(keep);
        }
        if (!dangerous.rows.isEmpty()) out.add(dangerous);
        return out;
    }

    private static AlertDialog build(final Context c, Builder b) {
        final AlertDialog[] ref = new AlertDialog[1];

        final LinearLayout root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPaddingRelative(Ui.dp(c, 8), Ui.dp(c, 6), Ui.dp(c, 8), Ui.dp(c, 8));

        final LinearLayout panel = new LinearLayout(c);
        panel.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Blur.surface(c, Ui.color(c, R.color.surface), 0xE0));
        bg.setCornerRadius(Ui.dp(c, 26));
        panel.setBackground(bg);
        panel.setPadding(Ui.dp(c, 14), Ui.dp(c, 12), Ui.dp(c, 14), Ui.dp(c, 14));
        panel.setElevation(Ui.dpf(c, 10));
        root.addView(panel, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        FrameLayout gripBox = new FrameLayout(c);
        View grip = new View(c);
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(Ui.color(c, R.color.text_hint));
        gd.setCornerRadius(Ui.dp(c, 2));
        grip.setBackground(gd);
        gripBox.addView(grip, new FrameLayout.LayoutParams(Ui.dp(c, 30), Ui.dp(c, 4), Gravity.CENTER));
        LinearLayout.LayoutParams gbp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(c, 18));
        gbp.bottomMargin = Ui.dp(c, 4);
        panel.addView(gripBox, gbp);

        final LinearLayout head = new LinearLayout(c);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPaddingRelative(Ui.dp(c, 4), 0, Ui.dp(c, 4), Ui.dp(c, 4));
        if (b.badge != 0) {
            ImageView badge = new ImageView(c);
            badge.setImageResource(b.badge);
            badge.setScaleType(ImageView.ScaleType.FIT_CENTER);
            badge.setPadding(Ui.dp(c, 10), Ui.dp(c, 10), Ui.dp(c, 10), Ui.dp(c, 10));
            badge.setImageTintList(ColorStateList.valueOf(Ui.color(c, R.color.accent_text)));
            badge.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            badge.setBackground(round(c, Ui.color(c, R.color.accent_soft), 14));
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(Ui.dp(c, 44), Ui.dp(c, 44));
            bp.setMarginEnd(Ui.dp(c, 12));
            head.addView(badge, bp);
        }
        LinearLayout info = new LinearLayout(c);
        info.setOrientation(LinearLayout.VERTICAL);
        if (b.title != null) {
            TextView t = new TextView(c);
            t.setText(b.title);
            t.setTextSize(18);
            t.setTypeface(Typeface.DEFAULT_BOLD);
            t.setSingleLine(true);
            t.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
            t.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
            t.setTextColor(Ui.color(c, R.color.text_primary));
            info.addView(t);
        }
        if (b.subtitle != null) {
            TextView s = new TextView(c);
            s.setText(b.subtitle);
            s.setTextSize(13);
            s.setSingleLine(true);
            s.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
            s.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
            s.setTextColor(Ui.color(c, R.color.text_secondary));
            info.addView(s);
        }
        boolean hasHead = b.title != null || b.subtitle != null || b.badge != 0;
        if (hasHead) {
            head.addView(info, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            panel.addView(head, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        final MaxHeightScrollView scroll = new MaxHeightScrollView(c);
        scroll.setMaxHeight((int) (c.getResources().getDisplayMetrics().heightPixels * 0.72f));
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        LinearLayout body = new LinearLayout(c);
        body.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(body, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        if (b.tiles != null && !b.tiles.isEmpty()) body.addView(tileGrid(c, b.tiles, ref));

        List<Section> sections = normalize(b.sections);
        for (int si = 0; si < sections.size(); si++) {
            Section sec = sections.get(si);
            if (sec.header != null) {
                TextView h = new TextView(c);
                h.setText(sec.header);
                h.setTextSize(12);
                h.setTypeface(Typeface.DEFAULT_BOLD);
                h.setSingleLine(true);
                h.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
                h.setTextColor(Ui.color(c, R.color.text_secondary));
                h.setPaddingRelative(Ui.dp(c, 8), 0, Ui.dp(c, 8), Ui.dp(c, 6));
                LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
                hp.topMargin = Ui.dp(c, 14);
                body.addView(h, hp);
            }
            LinearLayout card = new LinearLayout(c);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(round(c, Ui.color(c, R.color.field), 18));
            card.setClipToOutline(true);
            for (int i = 0; i < sec.rows.size(); i++) {
                Object o = sec.rows.get(i);
                boolean withIcon = o instanceof Row && ((Row) o).icon != 0;
                if (o instanceof Row) card.addView(buildRow(c, (Row) o, ref));
                else card.addView(buildSegment(c, (Segment) o));
                if (i < sec.rows.size() - 1) {
                    View line = new View(c);
                    line.setBackgroundColor(Ui.color(c, R.color.stroke_soft));
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                            Math.max(1, Ui.dp(c, 1) / 2));
                    lp.setMarginStart(Ui.dp(c, withIcon ? 54 : 16));
                    lp.setMarginEnd(Ui.dp(c, 0));
                    card.addView(line, lp);
                }
            }
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            cp.topMargin = sec.header != null ? 0 : Ui.dp(c, si == 0 && !hasHead ? 4 : 12);
            body.addView(card, cp);
        }
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        sp.topMargin = Ui.dp(c, hasHead ? 6 : 0);
        panel.addView(scroll, sp);

        final AlertDialog d = new AlertDialog.Builder(c).setView(root).create();
        ref[0] = d;
        Window w = d.getWindow();
        final float base = Blur.dim(c, 0.5f);
        if (w != null) {
            w.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            w.setWindowAnimations(R.style.SheetExitAnim);
            w.setBackgroundDrawable(new ColorDrawable(0));
            w.setDimAmount(Fx.motion(c) ? 0f : base);
            int ww = Math.min(c.getResources().getDisplayMetrics().widthPixels, Ui.dp(c, 560));
            boolean phone = c.getResources().getDisplayMetrics().widthPixels <= Ui.dp(c, 560);
            w.setLayout(phone ? ViewGroup.LayoutParams.MATCH_PARENT : ww, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        Blur.dialogWindow(w, c, true);
        Dlg.attachDrag(gripBox, root, ref, base);
        if (hasHead) Dlg.attachDrag(head, root, ref, base);
        d.setCanceledOnTouchOutside(true);
        Frost.apply(panel, Ui.dp(c, 26), null);
        d.show();
        Motion.pressWindow(d);

        if (Fx.motion(c)) {
            root.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
                @Override
                public boolean onPreDraw() {
                    root.getViewTreeObserver().removeOnPreDrawListener(this);
                    float h = root.getHeight() > 0 ? root.getHeight() : Ui.dp(c, 400);
                    root.setTranslationY(h);
                    Fx.spring(root, DynamicAnimation.TRANSLATION_Y, 0f, 0f, SpringForce.STIFFNESS_MEDIUM, 0.86f);
                    final Window win = d.getWindow();
                    if (win != null) {
                        ValueAnimator dim = ValueAnimator.ofFloat(0f, base);
                        dim.setDuration(Motion.NORMAL);
                        dim.addUpdateListener(a -> {
                            if (d.isShowing()) win.setDimAmount((float) a.getAnimatedValue());
                        });
                        dim.start();
                    }
                    return true;
                }
            });
        }
        return d;
    }

    // ------------------------------------------------------------------ pieces

    private static GradientDrawable round(Context c, int color, int radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(Ui.dp(c, radiusDp));
        return g;
    }

    private static View buildRow(final Context c, final Row r, final AlertDialog[] ref) {
        final boolean sel = r.checked != null && r.checked;
        final LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setClickable(true);
        row.setMinimumHeight(Ui.dp(c, 50));
        row.setPaddingRelative(Ui.dp(c, 14), Ui.dp(c, 8), Ui.dp(c, 14), Ui.dp(c, 8));
        if (sel) row.setBackgroundColor(Ui.color(c, R.color.accent_soft));

        int fg = Ui.color(c, r.danger ? R.color.bad : R.color.accent_text);
        if (r.icon != 0) {
            ImageView ic = new ImageView(c);
            ic.setImageResource(r.icon);
            ic.setImageTintList(ColorStateList.valueOf(fg));
            ic.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            row.addView(ic, new LinearLayout.LayoutParams(Ui.dp(c, 24), Ui.dp(c, 24)));
        }

        LinearLayout text = new LinearLayout(c);
        text.setOrientation(LinearLayout.VERTICAL);
        TextView t = new TextView(c);
        t.setText(r.label);
        t.setTextSize(16);
        t.setMaxLines(2);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        t.setTextColor(Ui.color(c, r.danger ? R.color.bad : R.color.text_primary));
        if (sel) t.setTypeface(Typeface.DEFAULT_BOLD);
        text.addView(t);
        if (r.detail != null) {
            TextView s = new TextView(c);
            s.setText(r.detail);
            s.setTextSize(12.5f);
            s.setSingleLine(true);
            s.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
            s.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
            s.setTextColor(Ui.color(c, R.color.text_secondary));
            text.addView(s);
        }
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (r.icon != 0) tp.setMarginStart(Ui.dp(c, 14));
        tp.setMarginEnd(Ui.dp(c, 10));
        row.addView(text, tp);

        SwitchCompat sw = null;
        if (r.hasSwitch) {
            sw = new SwitchCompat(c);
            sw.setThumbDrawable(ContextCompat.getDrawable(c, R.drawable.switch_thumb));
            sw.setTrackDrawable(ContextCompat.getDrawable(c, R.drawable.switch_track));
            sw.setShowText(false);
            sw.setChecked(r.switchOn);
            sw.setClickable(false);
            sw.setFocusable(false);
            final Toggled cb = r.onToggle;
            sw.setOnCheckedChangeListener((btn, on) -> {
                Fx.tick(btn);
                if (cb != null) cb.on(on);
            });
            row.addView(sw, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
        } else if (sel) {
            ImageView tick = new ImageView(c);
            tick.setImageResource(R.drawable.ic_check);
            tick.setImageTintList(ColorStateList.valueOf(Ui.color(c, R.color.accent_text)));
            tick.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            row.addView(tick, new LinearLayout.LayoutParams(Ui.dp(c, 22), Ui.dp(c, 22)));
        }

        if (r.action != 0) {
            ImageView act = new ImageView(c);
            act.setImageResource(r.action);
            act.setImageTintList(ColorStateList.valueOf(Ui.color(c, r.actionOn ? R.color.accent_text : R.color.text_hint)));
            act.setContentDescription(r.actionLabel);
            int pad = Ui.dp(c, 10);
            act.setPadding(pad, pad, pad, pad);
            Ui.press(c, act);
            act.setOnClickListener(v -> {
                if (ref[0] != null) ref[0].dismiss();
                if (r.onAction != null) r.onAction.run();
            });
            row.addView(act, new LinearLayout.LayoutParams(Ui.dp(c, 42), Ui.dp(c, 42)));
        }

        Ui.pressRow(c, row);
        final SwitchCompat fsw = sw;
        row.setOnClickListener(v -> {
            Fx.light(v);
            if (fsw != null) {
                fsw.toggle();
                return;
            }
            if (!r.keepOpen && ref[0] != null) ref[0].dismiss();
            if (r.click != null) r.click.run();
        });
        return row;
    }

    private static View buildSegment(final Context c, final Segment s) {
        LinearLayout wrap = new LinearLayout(c);
        wrap.setOrientation(LinearLayout.HORIZONTAL);
        wrap.setPadding(Ui.dp(c, 10), Ui.dp(c, 10), Ui.dp(c, 10), Ui.dp(c, 10));
        LinearLayout track = new LinearLayout(c);
        track.setOrientation(LinearLayout.HORIZONTAL);
        track.setPadding(Ui.dp(c, 3), Ui.dp(c, 3), Ui.dp(c, 3), Ui.dp(c, 3));
        track.setBackground(round(c, Ui.color(c, R.color.surface), 13));
        final TextView[] cells = new TextView[s.labels.length];
        for (int i = 0; i < cells.length; i++) {
            final int idx = i;
            TextView tv = new TextView(c);
            tv.setText(s.labels[i]);
            tv.setTextSize(14);
            tv.setSingleLine(true);
            tv.setGravity(Gravity.CENTER);
            tv.setClickable(true);
            Ui.press(c, tv);
            tv.setOnClickListener(v -> {
                if (idx == s.selected) return;
                Fx.tick(v);
                s.selected = idx;
                paintSegments(c, cells, s.selected);
                if (s.picked != null) s.picked.on(idx);
            });
            cells[i] = tv;
            track.addView(tv, new LinearLayout.LayoutParams(0, Ui.dp(c, 38), 1f));
        }
        paintSegments(c, cells, s.selected);
        wrap.addView(track, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        return wrap;
    }

    private static void paintSegments(Context c, TextView[] cells, int selected) {
        for (int i = 0; i < cells.length; i++) {
            boolean on = i == selected;
            cells[i].setBackground(on ? round(c, Ui.color(c, R.color.accent), 10) : null);
            cells[i].setTextColor(Ui.color(c, on ? R.color.on_accent : R.color.text_primary));
            cells[i].setTypeface(on ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        }
    }

    private static View tileGrid(final Context c, List<Item> tiles, final AlertDialog[] ref) {
        LinearLayout grid = new LinearLayout(c);
        grid.setOrientation(LinearLayout.HORIZONTAL);
        for (final Item it : tiles) {
            LinearLayout col = new LinearLayout(c);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setGravity(Gravity.CENTER_HORIZONTAL);
            col.setClickable(true);
            col.setContentDescription(it.label);

            final ImageView iv = new ImageView(c);
            iv.setImageResource(it.icon);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            iv.setPadding(Ui.dp(c, 14), Ui.dp(c, 14), Ui.dp(c, 14), Ui.dp(c, 14));
            iv.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            paint(c, iv, it.active != null && it.active.getAsBoolean());
            col.addView(iv, new LinearLayout.LayoutParams(Ui.dp(c, 54), Ui.dp(c, 54)));

            TextView tv = new TextView(c);
            tv.setText(it.label);
            tv.setTextSize(11);
            tv.setMaxLines(2);
            tv.setGravity(Gravity.CENTER);
            tv.setTextColor(Ui.color(c, R.color.text_secondary));
            LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            tp.topMargin = Ui.dp(c, 6);
            col.addView(tv, tp);

            Ui.press(c, col);
            col.setOnClickListener(v -> {
                Fx.light(v);
                if (it.keepOpen) {
                    it.run.run();
                    paint(c, iv, it.active != null && it.active.getAsBoolean());
                } else {
                    if (ref[0] != null) ref[0].dismiss();
                    it.run.run();
                }
            });
            grid.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        gp.topMargin = Ui.dp(c, 10);
        grid.setLayoutParams(gp);
        return grid;
    }

    private static void paint(Context c, ImageView iv, boolean on) {
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(on ? Ui.color(c, R.color.accent) : Ui.color(c, R.color.field));
        iv.setBackground(circle);
        iv.setImageTintList(ColorStateList.valueOf(on ? Ui.color(c, R.color.on_accent) : Ui.color(c, R.color.text_primary)));
    }
}
