package com.fileman.app;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

final class SharePeers extends LinearLayout {
    private static final int[] COLORS = {0xFF007AFF, 0xFF34C759, 0xFFFF9500, 0xFFAF52DE, 0xFFFF2D55, 0xFF5856D6,
            0xFF00A5A8, 0xFFFF3B30};
    private static final String SEP = " \u00B7 ";

    private final List<String> shown = new ArrayList<>();
    private final List<TextView> states = new ArrayList<>();
    private boolean sending;
    private boolean filled;

    SharePeers(Context c) {
        super(c);
        setOrientation(VERTICAL);
        update(new ArrayList<>(), false);
    }

    void update(List<String> peers, boolean nowSending) {
        if (!filled || !shown.equals(peers)) {
            List<String> old = new ArrayList<>(shown);
            shown.clear();
            shown.addAll(peers);
            sending = nowSending;
            filled = true;
            rebuild(old);
            return;
        }
        if (sending == nowSending) return;
        sending = nowSending;
        for (TextView t : states) paint(t);
    }

    private void rebuild(List<String> old) {
        removeAllViews();
        states.clear();
        Context c = getContext();
        if (shown.isEmpty()) {
            LinearLayout card = card(c);
            SpinnerView spin = new SpinnerView(c);
            spin.setColor(Ui.color(c, R.color.accent));
            card.addView(spin, new LayoutParams(Ui.dp(c, 28), Ui.dp(c, 28)));
            TextView t = text(c, c.getString(R.string.sh_peer_search), 15, R.color.text_secondary);
            t.setMaxLines(2);
            LayoutParams tp = new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            tp.setMarginStart(Ui.dp(c, 14));
            card.addView(t, tp);
            add(card, 0, true);
            return;
        }
        for (int i = 0; i < shown.size(); i++) {
            String raw = shown.get(i);
            int cut = raw.lastIndexOf(SEP);
            String name = cut > 0 ? raw.substring(0, cut) : "";
            String ip = cut > 0 ? raw.substring(cut + SEP.length()) : raw;
            String title = name.isEmpty() ? c.getString(R.string.sh_peer_unknown) : name;
            LinearLayout card = card(c);

            TextView avatar = new TextView(c);
            int end = title.offsetByCodePoints(0, 1);
            avatar.setText(title.substring(0, end).toUpperCase(Locale.getDefault()));
            avatar.setTextSize(18);
            avatar.setTypeface(Typeface.DEFAULT_BOLD);
            avatar.setTextColor(0xFFFFFFFF);
            avatar.setGravity(Gravity.CENTER);
            GradientDrawable circle = new GradientDrawable();
            circle.setShape(GradientDrawable.OVAL);
            circle.setColor(colorOf(name.isEmpty() ? ip : name));
            avatar.setBackground(circle);
            card.addView(avatar, new LayoutParams(Ui.dp(c, 44), Ui.dp(c, 44)));

            LinearLayout info = new LinearLayout(c);
            info.setOrientation(VERTICAL);
            info.addView(text(c, title, 16, R.color.text_primary));
            info.addView(text(c, ip, 12, R.color.text_secondary));
            LayoutParams ip2 = new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            ip2.setMarginStart(Ui.dp(c, 12));
            ip2.setMarginEnd(Ui.dp(c, 8));
            card.addView(info, ip2);

            TextView state = text(c, "", 12, R.color.text_secondary);
            state.setTypeface(Typeface.DEFAULT_BOLD);
            state.setPadding(Ui.dp(c, 10), Ui.dp(c, 5), Ui.dp(c, 10), Ui.dp(c, 5));
            paint(state);
            states.add(state);
            card.addView(state);
            add(card, i, !old.contains(raw));
        }
    }

    private void paint(TextView t) {
        Context c = getContext();
        t.setText(sending ? R.string.sh_peer_sending : R.string.sh_peer_connected);
        int color = Ui.color(c, sending ? R.color.accent : R.color.ok);
        t.setTextColor(color);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor((color & 0x00FFFFFF) | 0x24000000);
        bg.setCornerRadius(Ui.dp(c, 100));
        t.setBackground(bg);
    }

    private void add(View card, int index, boolean animate) {
        LayoutParams lp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(Layout.gutter(getContext()), Ui.dp(getContext(), 4), Layout.gutter(getContext()), Ui.dp(getContext(), 4));
        addView(card, lp);
        if (animate) Ui.enter(card, index);
    }

    static int colorOf(String key) {
        return COLORS[(key.hashCode() & 0x7FFFFFFF) % COLORS.length];
    }

    private static LinearLayout card(Context c) {
        LinearLayout card = new LinearLayout(c);
        card.setOrientation(HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setMinimumHeight(Ui.dp(c, 64));
        card.setPadding(Ui.dp(c, 12), Ui.dp(c, 10), Ui.dp(c, 12), Ui.dp(c, 10));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Ui.color(c, R.color.surface));
        bg.setCornerRadius(Ui.dp(c, 18));
        bg.setStroke(Math.max(1, Ui.dp(c, 1) / 2), Ui.color(c, R.color.stroke_soft));
        card.setBackground(bg);
        return card;
    }

    private static TextView text(Context c, CharSequence value, int sp, int color) {
        TextView t = new TextView(c);
        t.setText(value);
        t.setTextSize(sp);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        t.setTextColor(Ui.color(c, color));
        return t;
    }
}
