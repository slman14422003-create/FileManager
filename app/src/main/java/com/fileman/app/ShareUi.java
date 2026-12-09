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

    static FrameLayout stage(Context c, int[] pal, View child) {
        FrameLayout f = new FrameLayout(c);
        AuroraView a = new AuroraView(c).palette(pal).corner(Ui.dpf(c, 32f));
        f.addView(a, new FrameLayout.LayoutParams(-1, -1));
        f.addView(child, new FrameLayout.LayoutParams(-1, -2));
        f.setClipToOutline(true);
        f.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View v, android.graphics.Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), Ui.dpf(v.getContext(), 32f));
            }
        });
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
        t.setTextColor(0xFFFFFFFF);
        t.setTextSize(13);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setCompoundDrawablePadding(Ui.dp(c, 8));
        android.graphics.drawable.Drawable d = androidx.core.content.ContextCompat.getDrawable(c, icon);
        if (d != null) {
            d = d.mutate();
            d.setTint(0xFFFFFFFF);
            int z = Ui.dp(c, 16);
            d.setBounds(0, 0, z, z);
            t.setCompoundDrawablesRelative(d, null, null, null);
        }
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0x2EFFFFFF);
        bg.setStroke(Ui.dp(c, 1), 0x40FFFFFF);
        bg.setCornerRadius(Ui.dp(c, 100));
        t.setBackground(bg);
        t.setPadding(Ui.dp(c, 14), Ui.dp(c, 8), Ui.dp(c, 16), Ui.dp(c, 8));
        return t;
    }

    static View tile(Context c, int mode, int icon, int title, int sub, final View.OnClickListener click) {
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0x4AFFFFFF, 0x14FFFFFF});
        bg.setCornerRadius(Ui.dp(c, 26));
        bg.setStroke(Ui.dp(c, 1), 0x55FFFFFF);
        col.setBackground(bg);
        col.setPadding(Ui.dp(c, 8), Ui.dp(c, 10), Ui.dp(c, 8), Ui.dp(c, 16));
        AirView av = new AirView(c);
        av.palette(0xFFFFFFFF, 0x38FFFFFF, 0xFFFFFFFF);
        av.disc(0.36f);
        av.icon(icon);
        av.setMode(mode);
        col.addView(av, new LinearLayout.LayoutParams(Ui.dp(c, 132), Ui.dp(c, 132)));
        av.start();
        TextView t = new TextView(c);
        t.setText(title);
        t.setTextColor(0xFFFFFFFF);
        t.setTextSize(20);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setGravity(Gravity.CENTER);
        col.addView(t, new LinearLayout.LayoutParams(-1, -2));
        TextView s = new TextView(c);
        s.setText(sub);
        s.setTextColor(0xCCFFFFFF);
        s.setTextSize(12);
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
        t.setTextColor(textColor);
        t.setTextSize(16);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(Ui.dp(c, 54));
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{pal[1], pal[2]});
        bg.setCornerRadius(Ui.dp(c, 100));
        t.setBackground(bg);
        t.setPadding(Ui.dp(c, 24), Ui.dp(c, 12), Ui.dp(c, 24), Ui.dp(c, 12));
        t.setElevation(Ui.dpf(c, 2f));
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
        b.setTextColor(0xFFFFFFFF);
        b.setTextSize(22);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setGravity(Gravity.CENTER);
        col.addView(b, new LinearLayout.LayoutParams(-2, -2));
        TextView s = new TextView(c);
        s.setText(small);
        s.setTextColor(0xCCFFFFFF);
        s.setTextSize(12);
        s.setGravity(Gravity.CENTER);
        col.addView(s, new LinearLayout.LayoutParams(-2, -2));
        return col;
    }
}
