package com.fileman.app;

import android.app.Activity;
import android.content.Context;
import android.os.Build;
import android.provider.Settings;
import android.view.View;
import android.view.Window;

import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

final class Edges {
    private Edges() {
    }

    static void dialog(final Window w) {
        if (w == null) return;
        try {
            final View decor = w.getDecorView();
            decor.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                @Override
                public void onViewAttachedToWindow(View v) {
                    View content = w.findViewById(android.R.id.content);
                    if (content == null) return;
                    ViewCompat.setOnApplyWindowInsetsListener(content, (cv, insets) -> {
                        Insets nav = insets.getInsets(WindowInsetsCompat.Type.navigationBars());
                        Object o = cv.getTag(R.id.tag_edges_pad);
                        int cur = o instanceof Integer ? (Integer) o : 0;
                        if (nav.bottom != cur) {
                            cv.setPadding(cv.getPaddingLeft(), cv.getPaddingTop(), cv.getPaddingRight(),
                                    Math.max(0, cv.getPaddingBottom() - cur + nav.bottom));
                            cv.setTag(R.id.tag_edges_pad, nav.bottom);
                        }
                        return insets;
                    });
                    ViewCompat.requestApplyInsets(content);
                }

                @Override
                public void onViewDetachedFromWindow(View v) {
                }
            });
        } catch (Throwable ignored) {
        }
    }

    static void immersiveContent(final Activity a) {
        if (a == null || a instanceof ImageViewActivity) return;
        try {
            View content = a.findViewById(android.R.id.content);
            if (content == null || content.getTag(R.id.tag_insets) != null || content.getTag(R.id.tag_edges_pad) != null) return;
            content.setTag(R.id.tag_edges_pad, 0);
            ViewCompat.setOnApplyWindowInsetsListener(content, (v, insets) -> {
                Insets b = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
                v.setPadding(b.left, b.top, b.right, b.bottom);
                return insets;
            });
            ViewCompat.requestApplyInsets(content);
        } catch (Throwable ignored) {
        }
    }

    static int barClearance(Activity a) {
        int fallback = Ui.dp(a, 96);
        try {
            View content = a.findViewById(android.R.id.content);
            if (content == null || content.getHeight() <= 0) return fallback;
            View nav = content.findViewWithTag(Layout.NAV_TAG);
            View[] bars = {nav, content.findViewById(R.id.pasteBar), content.findViewById(R.id.selBar)};
            int[] at = new int[2];
            content.getLocationInWindow(at);
            int floor = at[1] + content.getHeight() - content.getPaddingBottom();
            int top = 0;
            for (View bar : bars) {
                if (bar == null || !bar.isShown()) continue;
                if (bar.getHeight() <= 0) {
                    top = Math.max(top, fallback - Layout.barGap(a));
                    continue;
                }
                bar.getLocationInWindow(at);
                int edge = at[1] - Math.round(bar.getTranslationY()) + (bar == nav ? bar.getPaddingTop() : 0);
                top = Math.max(top, floor - edge);
            }
            return top > 0 ? top + Layout.barGap(a) : Ui.dp(a, 24);
        } catch (Throwable t) {
            return fallback;
        }
    }

    static String report(Activity a) {
        StringBuilder sb = new StringBuilder();
        sb.append("Android ").append(Build.VERSION.RELEASE).append(" (API ").append(Build.VERSION.SDK_INT).append(")\n");
        sb.append(Build.MANUFACTURER).append(' ').append(Build.MODEL).append('\n');
        int mode = -1;
        try {
            mode = Settings.Secure.getInt(a.getContentResolver(), "navigation_mode", -1);
        } catch (Throwable ignored) {
        }
        sb.append("navigation: ").append(mode == 0 ? "3 buttons" : mode == 1 ? "2 buttons" : mode == 2 ? "gestures" : "unknown").append('\n');
        View decor = a.getWindow().getDecorView();
        WindowInsetsCompat wi = ViewCompat.getRootWindowInsets(decor);
        if (wi != null) {
            Insets sys = wi.getInsets(WindowInsetsCompat.Type.systemBars());
            Insets gest = wi.getInsets(WindowInsetsCompat.Type.systemGestures());
            Insets ime = wi.getInsets(WindowInsetsCompat.Type.ime());
            sb.append("system bars: top ").append(sys.top).append(" bottom ").append(sys.bottom)
                    .append(" left ").append(sys.left).append(" right ").append(sys.right).append('\n');
            sb.append("gesture edges: left ").append(gest.left).append(" right ").append(gest.right).append('\n');
            sb.append("keyboard: ").append(ime.bottom).append('\n');
        } else {
            sb.append("insets: not available yet\n");
        }
        sb.append("density ").append(a.getResources().getDisplayMetrics().density)
                .append(", font scale ").append(a.getResources().getConfiguration().fontScale).append('\n');
        sb.append("motion tier ").append(Fx.tier(a)).append(", glass ").append(Blur.enabled(a)).append('\n');
        sb.append(Blur.diag(a));
        return sb.toString();
    }

    static void showReport(final Activity a) {
        final String text = report(a);
        new Dlg(a).setTitle(R.string.edges_title).setMessage(text)
                .setPositiveButton(R.string.edges_copy, (d, w) -> {
                    android.content.ClipboardManager cm = (android.content.ClipboardManager) a.getSystemService(Context.CLIPBOARD_SERVICE);
                    if (cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText("edges", text));
                })
                .setNegativeButton(android.R.string.cancel, null).show();
    }
}
