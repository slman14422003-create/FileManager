package com.fileman.app;

import android.app.Activity;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.dynamicanimation.animation.DynamicAnimation;
import androidx.dynamicanimation.animation.SpringForce;

import java.util.List;

final class ShareOffer {
    private static final int NAMES = 3;

    private ShareOffer() {
    }

    static AlertDialog show(Activity a, String from, List<ShareItem> items, Runnable accept, Runnable reject) {
        final AlertDialog[] ref = new AlertDialog[1];
        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(0, Ui.dp(a, 6), 0, Ui.dp(a, 12));

        LinearLayout panel = new LinearLayout(a);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setGravity(Gravity.CENTER_HORIZONTAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Blur.surface(a, Ui.color(a, R.color.surface), 0xEC));
        bg.setCornerRadius(Ui.dp(a, Layout.SHEET_RADIUS_DP));
        bg.setStroke(Math.max(1, Ui.dp(a, 1) / 2), Ui.color(a, R.color.stroke_soft));
        panel.setBackground(bg);
        panel.setPadding(Ui.dp(a, 16), Ui.dp(a, 18), Ui.dp(a, 16), Ui.dp(a, 12));
        root.addView(panel, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        ImageView icon = new ImageView(a);
        icon.setImageResource(R.drawable.ic_file);
        icon.setPadding(Ui.dp(a, 14), Ui.dp(a, 14), Ui.dp(a, 14), Ui.dp(a, 14));
        icon.setImageTintList(android.content.res.ColorStateList.valueOf(0xFFFFFFFF));
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(SharePeers.colorOf(from));
        icon.setBackground(circle);
        panel.addView(icon, new LinearLayout.LayoutParams(Ui.dp(a, 60), Ui.dp(a, 60)));

        long size = 0;
        for (ShareItem i : items) size += Math.max(0, i.size);
        panel.addView(line(a, a.getString(R.string.sh_offer_title, from), 18, R.color.text_primary, true, 10));
        panel.addView(line(a, a.getResources().getQuantityString(R.plurals.sh_group_sub, items.size(), items.size(),
                Fmt.size(size)), 14, R.color.text_secondary, false, 2));
        for (int i = 0; i < Math.min(items.size(), NAMES); i++) {
            String rel = items.get(i).rel;
            panel.addView(line(a, rel.substring(rel.lastIndexOf('/') + 1), 13, R.color.text_hint, false, i == 0 ? 8 : 2));
        }
        if (items.size() > NAMES) {
            panel.addView(line(a, a.getString(R.string.sh_offer_more, items.size() - NAMES), 13, R.color.text_hint, false, 2));
        }

        LinearLayout buttons = new LinearLayout(a);
        TextView no = button(a, R.string.sh_offer_reject, false, v -> {
            if (ref[0] != null) ref[0].dismiss();
            reject.run();
        });
        TextView yes = button(a, R.string.sh_offer_accept, true, v -> {
            if (ref[0] != null) ref[0].dismiss();
            accept.run();
        });
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(0, Ui.dp(a, 50), 1f);
        np.setMarginEnd(Ui.dp(a, 5));
        buttons.addView(no, np);
        LinearLayout.LayoutParams yp = new LinearLayout.LayoutParams(0, Ui.dp(a, 50), 1f);
        yp.setMarginStart(Ui.dp(a, 5));
        buttons.addView(yes, yp);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        bp.topMargin = Ui.dp(a, 16);
        panel.addView(buttons, bp);

        TextView pick = line(a, a.getString(R.string.sh_offer_pick), 14, R.color.accent_text, true, 4);
        pick.setMinHeight(Ui.dp(a, 44));
        pick.setGravity(Gravity.CENTER);
        Ui.press(a, pick);
        pick.setOnClickListener(v -> {
            if (ref[0] != null) ref[0].dismiss();
        });
        panel.addView(pick);

        AlertDialog d = new AlertDialog.Builder(a).setView(root).create();
        ref[0] = d;
        boolean motion = Fx.motion(a);
        Window w = d.getWindow();
        if (w != null) {
            w.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            w.setWindowAnimations(motion ? R.style.SheetExitAnim : 0);
            w.setBackgroundDrawable(new ColorDrawable(0));
            w.setDimAmount(Blur.dim(a, 0.5f));
            w.setLayout(Layout.sheetWidth(a), ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        Blur.dialogWindow(w, a, true);
        Frost.apply(panel, Ui.dp(a, Layout.SHEET_RADIUS_DP), null);
        d.setCanceledOnTouchOutside(true);
        d.show();
        Motion.pressWindow(d);
        if (motion) {
            root.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
                @Override
                public boolean onPreDraw() {
                    root.getViewTreeObserver().removeOnPreDrawListener(this);
                    root.setTranslationY(root.getHeight() > 0 ? root.getHeight() : Ui.dp(a, 320));
                    Fx.spring(root, DynamicAnimation.TRANSLATION_Y, 0f, 0f, SpringForce.STIFFNESS_LOW, 0.7f);
                    return true;
                }
            });
        }
        return d;
    }

    private static TextView line(Context c, CharSequence text, int sp, int color, boolean bold, int top) {
        TextView t = new TextView(c);
        t.setText(text);
        t.setTextSize(sp);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        t.setGravity(Gravity.CENTER);
        t.setTextColor(Ui.color(c, color));
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(c, top);
        t.setLayoutParams(lp);
        return t;
    }

    private static TextView button(Context c, int text, boolean primary, View.OnClickListener l) {
        TextView t = new TextView(c);
        t.setText(text);
        t.setTextSize(16);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setGravity(Gravity.CENTER);
        t.setTextColor(Ui.color(c, primary ? R.color.on_accent : R.color.bad));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(primary ? Ui.color(c, R.color.accent) : (Ui.color(c, R.color.bad) & 0x00FFFFFF) | 0x24000000);
        bg.setCornerRadius(Ui.dp(c, 100));
        t.setBackground(bg);
        Ui.press(c, t);
        t.setOnClickListener(v -> {
            Fx.light(v);
            l.onClick(v);
        });
        return t;
    }
}
