package com.fileman.app;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

final class ShareUi {
    private ShareUi() {
    }

    static final int[] SEND = {0xFF070B1A, 0xFF0A84FF, 0xFF5E5CE6, 0xFF30D5C8};
    static final int[] RECV = {0xFF06140F, 0xFF30D158, 0xFF00A5A8, 0xFF0A84FF};
    static final int[] LIGHT = {0xFF000000, 0xFFFFFFFF, 0xFFDDE8FF, 0xFFFFFFFF};
    static final int[] DONE = {0xFF06140F, 0xFF34C759, 0xFF30D5C8, 0xFF0A84FF};

    static int side(Context c) {
        return Math.max(Ui.dp(c, 16), Layout.gutter(c));
    }

    /** AirDrop style: no coloured card. The content sits on the page itself and the pulses carry the screen. */
    static FrameLayout stage(Context c, int[] pal, View child) {
        FrameLayout f = new FrameLayout(c);
        f.addView(child, new FrameLayout.LayoutParams(-1, -2));
        int s = side(c);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(s, Ui.dp(c, 8), s, Ui.dp(c, 10));
        f.setLayoutParams(lp);
        return f;
    }

    static LinearLayout column(Context c, int pad) {
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setPadding(Ui.dp(c, pad), Ui.dp(c, pad), Ui.dp(c, pad), Ui.dp(c, pad));
        return col;
    }

    static TextView chip(Context c, int icon, CharSequence text) {
        TextView t = new TextView(c);
        t.setText(text);
        t.setTextColor(Ui.color(c, R.color.text_primary));
        t.setTextSize(15);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setCompoundDrawablePadding(Ui.dp(c, 8));
        android.graphics.drawable.Drawable d = androidx.core.content.ContextCompat.getDrawable(c, icon);
        if (d != null) {
            d = d.mutate();
            d.setTint(Ui.color(c, R.color.text_secondary));
            int z = Ui.dp(c, 18);
            d.setBounds(0, 0, z, z);
            t.setCompoundDrawablesRelative(d, null, null, null);
        }
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Ui.color(c, R.color.field));
        bg.setCornerRadius(Ui.dp(c, 100));
        t.setBackground(bg);
        t.setPadding(Ui.dp(c, 14), Ui.dp(c, 8), Ui.dp(c, 16), Ui.dp(c, 8));
        return t;
    }

    static View tile(Context c, int mode, int icon, int title, int sub, final View.OnClickListener click) {
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Ui.color(c, R.color.surface));
        bg.setCornerRadius(Ui.dp(c, 22));
        col.setBackground(bg);
        col.setPadding(Ui.dp(c, 8), Ui.dp(c, 10), Ui.dp(c, 8), Ui.dp(c, 16));
        AirView av = new AirView(c);
        int accent = Ui.color(c, R.color.accent);
        av.palette(accent, accent, 0xFFFFFFFF);
        av.disc(0.36f);
        av.icon(icon);
        av.setMode(mode);
        col.addView(av, new LinearLayout.LayoutParams(Ui.dp(c, 132), Ui.dp(c, 132)));
        av.start();
        TextView t = new TextView(c);
        t.setText(title);
        t.setTextColor(Ui.color(c, R.color.text_primary));
        t.setTextSize(20);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        t.setGravity(Gravity.CENTER);
        col.addView(t, new LinearLayout.LayoutParams(-1, -2));
        TextView s = new TextView(c);
        s.setText(sub);
        s.setTextColor(Ui.color(c, R.color.text_secondary));
        s.setTextSize(13);
        s.setGravity(Gravity.CENTER);
        s.setMaxLines(2);
        s.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, -2);
        sp.topMargin = Ui.dp(c, 2);
        col.addView(s, sp);
        Ui.press(c, col);
        col.setOnClickListener(v -> {
            Fx.light(v);
            click.onClick(v);
        });
        return col;
    }

    static TextView action(Context c, int textRes, int[] pal, View.OnClickListener l) {
        return action(c, textRes, pal, 0xFFFFFFFF, l);
    }

    static TextView action(Context c, int textRes, int[] pal, int textColor, View.OnClickListener l) {
        TextView t = new TextView(c);
        t.setText(textRes);
        boolean tinted = pal == LIGHT;
        int accent = Ui.color(c, pal == DONE ? R.color.ok : R.color.accent);
        t.setTextColor(tinted ? accent : 0xFFFFFFFF);
        t.setTextSize(17);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(Ui.dp(c, 54));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(tinted ? Ui.color(c, R.color.accent_soft) : accent);
        bg.setCornerRadius(Ui.dp(c, 100));
        t.setBackground(bg);
        t.setPadding(Ui.dp(c, 24), Ui.dp(c, 12), Ui.dp(c, 24), Ui.dp(c, 12));
        Ui.press(c, t);
        t.setOnClickListener(v -> {
            Fx.light(v);
            l.onClick(v);
        });
        return Ui.block(c, t);
    }

    static LinearLayout stat(Context c, CharSequence big, CharSequence small) {
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView b = new TextView(c);
        b.setText(big);
        b.setTextColor(Ui.color(c, R.color.text_primary));
        b.setTextSize(22);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setGravity(Gravity.CENTER);
        col.addView(b, new LinearLayout.LayoutParams(-2, -2));
        TextView s = new TextView(c);
        s.setText(small);
        s.setTextColor(Ui.color(c, R.color.text_secondary));
        s.setTextSize(13);
        s.setGravity(Gravity.CENTER);
        col.addView(s, new LinearLayout.LayoutParams(-2, -2));
        return col;
    }
}
