package com.fileman.app;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;

import androidx.dynamicanimation.animation.DynamicAnimation;
import androidx.dynamicanimation.animation.SpringForce;

import java.util.ArrayList;
import java.util.List;

final class GlassMenu {
    private final Activity a;
    private final List<Object[]> rows = new ArrayList<>();

    private GlassMenu(Activity a) {
        this.a = a;
    }

    static GlassMenu with(Activity a) {
        return new GlassMenu(a);
    }

    GlassMenu row(int icon, CharSequence label, Runnable run) {
        rows.add(new Object[]{icon, label, run, false});
        return this;
    }

    GlassMenu danger(int icon, CharSequence label, Runnable run) {
        rows.add(new Object[]{icon, label, run, true});
        return this;
    }

    void show(View anchor) {
        final LinearLayout panel = new LinearLayout(a);
        panel.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable solid = new GradientDrawable();
        solid.setColor(Ui.color(a, R.color.surface));
        solid.setCornerRadius(Ui.dp(a, Layout.SHEET_RADIUS_DP));
        panel.setBackground(solid);
        panel.setPadding(0, Ui.dp(a, 6), 0, Ui.dp(a, 6));
        panel.setElevation(Ui.dpf(a, 12));
        int screenW = a.getResources().getDisplayMetrics().widthPixels;
        int screenH = a.getResources().getDisplayMetrics().heightPixels;
        int side = Layout.sheetSide(a);
        int w = Math.min(Ui.dp(a, 248), screenW - 2 * side);
        MaxHeightScrollView scroll = new MaxHeightScrollView(a);
        scroll.setMaxHeight(Layout.sheetBodyMax(a, 0.72f));
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        LinearLayout list = new LinearLayout(a);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        panel.addView(scroll);
        final PopupWindow pw = new PopupWindow(panel, w, ViewGroup.LayoutParams.WRAP_CONTENT, true);
        pw.setBackgroundDrawable(new ColorDrawable(0));
        pw.setOutsideTouchable(true);
        pw.setElevation(Ui.dpf(a, 12));
        for (int i = 0; i < rows.size(); i++) {
            Object[] r = rows.get(i);
            final Runnable run = (Runnable) r[2];
            boolean bad = (Boolean) r[3];
            int fg = Ui.color(a, bad ? R.color.bad : R.color.text_primary);
            LinearLayout row = new LinearLayout(a);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(Ui.dp(a, 50));
            row.setPaddingRelative(Ui.dp(a, 16), 0, Ui.dp(a, 16), 0);
            TextView t = new TextView(a);
            t.setText((CharSequence) r[1]);
            t.setTextSize(16);
            t.setSingleLine(true);
            t.setEllipsize(android.text.TextUtils.TruncateAt.END);
            t.setTextColor(fg);
            t.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
            row.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            if ((Integer) r[0] != 0) {
                ImageView ic = new ImageView(a);
                ic.setImageResource((Integer) r[0]);
                ic.setImageTintList(ColorStateList.valueOf(fg));
                ic.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(Ui.dp(a, 22), Ui.dp(a, 22));
                ip.setMarginStart(Ui.dp(a, 12));
                row.addView(ic, ip);
            }
            Ui.pressRow(a, row);
            row.setOnClickListener(v -> {
                pw.dismiss();
                run.run();
            });
            list.addView(row);
            if (i < rows.size() - 1) {
                View line = new View(a);
                line.setBackgroundColor(Ui.color(a, R.color.stroke_soft));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                        Math.max(1, Ui.dp(a, 1) / 2));
                lp.setMarginStart(Ui.dp(a, 16));
                list.addView(line, lp);
            }
        }
        panel.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int[] at = new int[2];
        anchor.getLocationOnScreen(at);
        boolean rtl = anchor.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        int x = rtl ? at[0] : at[0] + anchor.getWidth() - w;
        x = Math.max(side, Math.min(screenW - w - side, x));
        int y = at[1] + anchor.getHeight() + Ui.dp(a, 6);
        boolean up = y + panel.getMeasuredHeight() > screenH - Ui.dp(a, 24);
        if (up) y = Math.max(Ui.dp(a, 8), at[1] - panel.getMeasuredHeight() - Ui.dp(a, 6));
        Frost.apply(panel, Ui.dp(a, 24), null, false, null);
        pw.showAtLocation(a.getWindow().getDecorView(), Gravity.TOP | Gravity.LEFT, x, y);
        panel.setPivotX(rtl ? 0f : w);
        panel.setPivotY(up ? panel.getMeasuredHeight() : 0f);
        panel.setScaleX(0.82f);
        panel.setScaleY(0.82f);
        panel.setAlpha(0f);
        panel.animate().alpha(1f).setDuration(Fx.dur(a, 120L)).start();
        Fx.spring(panel, DynamicAnimation.SCALE_X, 1f, 0f, SpringForce.STIFFNESS_MEDIUM, 0.8f);
        Fx.spring(panel, DynamicAnimation.SCALE_Y, 1f, 0f, SpringForce.STIFFNESS_MEDIUM, 0.8f);
    }
}
