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

/** Language picker: a floating sheet like the other sheets, one card per language, a check on the current one. */
final class LangSheet {
    interface Pick {
        void on(int which);
    }

    private LangSheet() {
    }

    /** marks[i] is the short text shown in the badge; null shows the globe icon. */
    static AlertDialog show(final Context c, int titleRes, String[] codes, String[] names, String[] marks,
                            String cur, final Pick pick) {
        final AlertDialog[] ref = new AlertDialog[1];

        LinearLayout root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPaddingRelative(Ui.dp(c, 10), Ui.dp(c, 6), Ui.dp(c, 10), Ui.dp(c, 12));

        LinearLayout panel = new LinearLayout(c);
        panel.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Blur.surface(c, Ui.color(c, R.color.surface), 0xEC));
        bg.setCornerRadius(Ui.dp(c, 26));
        panel.setBackground(bg);
        panel.setPadding(Ui.dp(c, 14), Ui.dp(c, 12), Ui.dp(c, 14), Ui.dp(c, 14));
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
        gbp.bottomMargin = Ui.dp(c, 6);
        panel.addView(gripBox, gbp);

        TextView title = new TextView(c);
        title.setText(titleRes);
        title.setTextSize(18);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        title.setTextColor(Ui.color(c, R.color.text_primary));
        title.setPaddingRelative(Ui.dp(c, 4), 0, Ui.dp(c, 4), Ui.dp(c, 6));
        panel.addView(title);

        for (int i = 0; i < names.length; i++) {
            final int idx = i;
            boolean sel = codes[i].equals(cur);

            LinearLayout row = new LinearLayout(c);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setClickable(true);
            row.setPaddingRelative(Ui.dp(c, 12), Ui.dp(c, 10), Ui.dp(c, 14), Ui.dp(c, 10));
            GradientDrawable rb = new GradientDrawable();
            rb.setColor(sel ? Ui.color(c, R.color.accent_soft) : Ui.color(c, R.color.field));
            rb.setCornerRadius(Ui.dp(c, 16));
            if (sel) rb.setStroke(Math.max(1, Ui.dp(c, 1)), Ui.color(c, R.color.accent));
            row.setBackground(rb);

            FrameLayout badge = new FrameLayout(c);
            GradientDrawable bb = new GradientDrawable();
            bb.setColor(sel ? Ui.color(c, R.color.accent) : Ui.color(c, R.color.accent_soft));
            bb.setCornerRadius(Ui.dp(c, 12));
            badge.setBackground(bb);
            int fg = sel ? Ui.color(c, R.color.on_accent) : Ui.color(c, R.color.accent_text);
            if (marks[i] == null) {
                ImageView gi = new ImageView(c);
                gi.setImageResource(R.drawable.ic_language);
                gi.setImageTintList(ColorStateList.valueOf(fg));
                gi.setPadding(Ui.dp(c, 10), Ui.dp(c, 10), Ui.dp(c, 10), Ui.dp(c, 10));
                badge.addView(gi, new FrameLayout.LayoutParams(-1, -1));
            } else {
                TextView mt = new TextView(c);
                mt.setText(marks[i]);
                mt.setTextSize(15);
                mt.setTypeface(Typeface.DEFAULT_BOLD);
                mt.setGravity(Gravity.CENTER);
                mt.setTextColor(fg);
                badge.addView(mt, new FrameLayout.LayoutParams(-1, -1));
            }
            row.addView(badge, new LinearLayout.LayoutParams(Ui.dp(c, 42), Ui.dp(c, 42)));

            TextView name = new TextView(c);
            name.setText(names[i]);
            name.setTextSize(16);
            name.setSingleLine(true);
            name.setTypeface(sel ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            name.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
            name.setTextColor(Ui.color(c, R.color.text_primary));
            LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            np.setMarginStart(Ui.dp(c, 14));
            row.addView(name, np);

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
            row.addView(tick, new LinearLayout.LayoutParams(Ui.dp(c, 24), Ui.dp(c, 24)));

            Ui.press(c, row);
            row.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK);
                if (ref[0] != null) ref[0].dismiss();
                pick.on(idx);
            });
            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            rp.topMargin = Ui.dp(c, 8);
            panel.addView(row, rp);
        }

        final AlertDialog d = new AlertDialog.Builder(c).setView(root).create();
        ref[0] = d;
        Window w = d.getWindow();
        final float base = Blur.dim(c, 0.5f);
        if (w != null) {
            w.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            w.setWindowAnimations(R.style.SheetAnim);
            w.setBackgroundDrawable(new ColorDrawable(0));
            w.setDimAmount(base);
            int ww = Math.min(c.getResources().getDisplayMetrics().widthPixels, Ui.dp(c, 560));
            w.setLayout(ww, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        Blur.dialogWindow(w, c, true);
        Frost.apply(panel, Ui.dp(c, 26), null);
        Dlg.attachDrag(gripBox, root, ref, base);
        d.setCanceledOnTouchOutside(true);
        d.show();
        Motion.pressWindow(d);
        return d;
    }
}
