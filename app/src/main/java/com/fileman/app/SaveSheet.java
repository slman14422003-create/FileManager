package com.fileman.app;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

final class SaveSheet {
    interface Pick {
        void on(int which);
    }

    static final int ASK = 0, PUBLIC = 1, FOLDER = 2, ACCESS = 3;

    private SaveSheet() {
    }

    static AlertDialog show(final Context c, String cur, String folderLabel, final Pick pick) {
        final AlertDialog[] ref = new AlertDialog[1];

        LinearLayout root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPaddingRelative(0, Ui.dp(c, 6), 0, Ui.dp(c, 12));

        LinearLayout panel = new LinearLayout(c);
        panel.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Blur.surface(c, Ui.color(c, R.color.surface), 0xEC));
        bg.setCornerRadius(Ui.dp(c, 26));
        panel.setBackground(bg);
        panel.setPadding(Ui.dp(c, 16), Ui.dp(c, 12), Ui.dp(c, 16), Ui.dp(c, 16));
        panel.setElevation(Ui.dpf(c, 12));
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

        TextView title = new TextView(c);
        title.setText(R.string.dl_title);
        title.setTextSize(20);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        title.setTextColor(Ui.color(c, R.color.text_primary));
        title.setPaddingRelative(Ui.dp(c, 4), 0, Ui.dp(c, 4), 0);
        panel.addView(title);

        TextView sub = new TextView(c);
        sub.setText(R.string.dl_sub);
        sub.setTextSize(13.5f);
        sub.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        sub.setTextColor(Ui.color(c, R.color.text_secondary));
        sub.setPaddingRelative(Ui.dp(c, 4), Ui.dp(c, 4), Ui.dp(c, 4), Ui.dp(c, 14));
        panel.addView(sub);

        MaxHeightScrollView scroll = new MaxHeightScrollView(c);
        scroll.setMaxHeight(Layout.sheetBodyMax(c, 0.55f));
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        LinearLayout body = new LinearLayout(c);
        body.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(body, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        panel.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout group = new LinearLayout(c);
        group.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable gb = new GradientDrawable();
        gb.setColor(Glass.inset(c));
        gb.setCornerRadius(Ui.dp(c, 18));
        group.setBackground(gb);
        group.setClipToOutline(true);
        body.addView(group, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        int[] icons = {R.drawable.ic_search, R.drawable.ic_download, R.drawable.ic_folder};
        int[] names = {R.string.dl_loc_ask, R.string.dl_loc_public, R.string.dl_choose};
        String[] codes = {SaveTarget.ASK, SaveTarget.PUBLIC, SaveTarget.FOLDER};
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            boolean sel = codes[i].equals(cur);
            String detail = i == FOLDER && sel && folderLabel != null ? folderLabel : null;
            if (i > 0) group.addView(divider(c));
            group.addView(optionRow(c, icons[i], c.getString(names[i]), detail, sel, v -> {
                v.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK);
                if (ref[0] != null) ref[0].dismiss();
                pick.on(idx);
            }));
        }

        LinearLayout access = new LinearLayout(c);
        access.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable ab = new GradientDrawable();
        ab.setColor(Glass.inset(c));
        ab.setCornerRadius(Ui.dp(c, 18));
        access.setBackground(ab);
        access.setClipToOutline(true);
        access.addView(actionRow(c, R.drawable.ic_shield, c.getString(R.string.dl_full_access), v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK);
            if (ref[0] != null) ref[0].dismiss();
            pick.on(ACCESS);
        }));
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        ap.topMargin = Ui.dp(c, 12);
        body.addView(access, ap);

        TextView cancel = new TextView(c);
        cancel.setText(android.R.string.cancel);
        cancel.setTextSize(16);
        cancel.setTypeface(Typeface.DEFAULT_BOLD);
        cancel.setGravity(Gravity.CENTER);
        cancel.setClickable(true);
        cancel.setTextColor(Ui.color(c, R.color.accent_text));
        GradientDrawable cb = new GradientDrawable();
        cb.setColor(Ui.color(c, R.color.accent_soft));
        cb.setCornerRadius(Ui.dp(c, 16));
        cancel.setBackground(cb);
        Ui.press(c, cancel);
        cancel.setOnClickListener(v -> {
            if (ref[0] != null) ref[0].dismiss();
        });
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(c, 50));
        cp.topMargin = Ui.dp(c, 14);
        panel.addView(cancel, cp);

        final AlertDialog d = new AlertDialog.Builder(c).setView(root).create();
        ref[0] = d;
        Window w = d.getWindow();
        final float base = Blur.dim(c, 0.5f);
        if (w != null) {
            w.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            w.setWindowAnimations(R.style.SheetAnim);
            w.setBackgroundDrawable(new ColorDrawable(0));
            w.setDimAmount(base);
            w.setLayout(Layout.sheetWidth(c), ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        Blur.dialogWindow(w, c, true);
        Frost.apply(panel, Ui.dp(c, 26), null);
        Dlg.attachDrag(gripBox, root, ref, base);
        d.setCanceledOnTouchOutside(true);
        d.show();
        Motion.pressWindow(d);
        return d;
    }

    private static View divider(Context c) {
        View v = new View(c);
        v.setBackgroundColor(Ui.color(c, R.color.stroke_soft));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                Math.max(1, Ui.dp(c, 1) / 2));
        p.setMarginStart(Ui.dp(c, 62));
        v.setLayoutParams(p);
        return v;
    }

    private static ImageView chip(Context c, int icon, boolean sel) {
        ImageView iv = new ImageView(c);
        iv.setImageResource(icon);
        iv.setImageTintList(ColorStateList.valueOf(sel ? Ui.color(c, R.color.on_accent) : Ui.color(c, R.color.accent_text)));
        iv.setPadding(Ui.dp(c, 8), Ui.dp(c, 8), Ui.dp(c, 8), Ui.dp(c, 8));
        GradientDrawable b = new GradientDrawable();
        b.setColor(sel ? Ui.color(c, R.color.accent) : Ui.color(c, R.color.accent_soft));
        b.setCornerRadius(Ui.dp(c, 10));
        iv.setBackground(b);
        iv.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return iv;
    }

    private static View optionRow(Context c, int icon, String label, String detail, boolean sel, View.OnClickListener l) {
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setClickable(true);
        row.setMinimumHeight(Ui.dp(c, 50));
        row.setPaddingRelative(Ui.dp(c, 14), Ui.dp(c, 8), Ui.dp(c, 14), Ui.dp(c, 8));

        row.addView(chip(c, icon, sel), new LinearLayout.LayoutParams(Ui.dp(c, 34), Ui.dp(c, 34)));

        LinearLayout text = new LinearLayout(c);
        text.setOrientation(LinearLayout.VERTICAL);
        TextView t = new TextView(c);
        t.setText(label);
        t.setTextSize(16);
        t.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        t.setTextColor(Ui.color(c, R.color.text_primary));
        t.setTypeface(sel ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        text.addView(t);
        if (detail != null) {
            TextView s = new TextView(c);
            s.setText(detail);
            s.setTextSize(12.5f);
            s.setSingleLine(true);
            s.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
            s.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
            s.setTextColor(Ui.color(c, R.color.text_secondary));
            text.addView(s);
        }
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tp.setMarginStart(Ui.dp(c, 14));
        tp.setMarginEnd(Ui.dp(c, 10));
        row.addView(text, tp);

        ImageView tick = new ImageView(c);
        GradientDrawable tb = new GradientDrawable();
        tb.setShape(GradientDrawable.OVAL);
        if (sel) {
            tb.setColor(Ui.color(c, R.color.accent));
            tick.setImageResource(R.drawable.ic_check);
            tick.setImageTintList(ColorStateList.valueOf(Ui.color(c, R.color.on_accent)));
            tick.setPadding(Ui.dp(c, 4), Ui.dp(c, 4), Ui.dp(c, 4), Ui.dp(c, 4));
        } else {
            tb.setColor(0);
            tb.setStroke(Math.max(1, Ui.dp(c, 1)), Ui.color(c, R.color.text_hint));
        }
        tick.setBackground(tb);
        tick.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(tick, new LinearLayout.LayoutParams(Ui.dp(c, 24), Ui.dp(c, 24)));

        row.setSelected(sel);
        Ui.press(c, row);
        row.setOnClickListener(l);
        return row;
    }

    private static View actionRow(Context c, int icon, String label, View.OnClickListener l) {
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setClickable(true);
        row.setMinimumHeight(Ui.dp(c, 50));
        row.setPaddingRelative(Ui.dp(c, 14), Ui.dp(c, 8), Ui.dp(c, 14), Ui.dp(c, 8));

        row.addView(chip(c, icon, false), new LinearLayout.LayoutParams(Ui.dp(c, 34), Ui.dp(c, 34)));

        TextView t = new TextView(c);
        t.setText(label);
        t.setTextSize(15.5f);
        t.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        t.setTextColor(Ui.color(c, R.color.text_primary));
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tp.setMarginStart(Ui.dp(c, 14));
        tp.setMarginEnd(Ui.dp(c, 10));
        row.addView(t, tp);

        ImageView ch = new ImageView(c);
        ch.setImageResource(R.drawable.ic_chevron);
        ch.setImageTintList(ColorStateList.valueOf(Ui.color(c, R.color.text_hint)));
        ch.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(ch, new LinearLayout.LayoutParams(Ui.dp(c, 20), Ui.dp(c, 20)));

        Ui.press(c, row);
        row.setOnClickListener(l);
        return row;
    }
}
