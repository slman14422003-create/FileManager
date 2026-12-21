package com.fileman.app;

import android.app.Activity;
import android.content.Context;
import android.os.Build;
import android.provider.Settings;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;

import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

/**
 * One place for the system-bar edges, on every Android version this app supports (7 to 16). The rule is the same
 * everywhere: a window or overlay that reaches under a system bar pads itself by exactly what the system reports,
 * and one that does not reach it gets zero and is left alone. Nothing here assumes a navigation style.
 */
final class Edges {
    private Edges() {
    }

    /** Sheets and dialogs: lift their content above the navigation buttons when their window extends under them. */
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

    /** Full-screen viewers that hide the system bars: when the bars come back, the content steps clear of them. */
    static void immersiveContent(final Activity a) {
        if (a == null || a instanceof ImageViewActivity) return;   // the image viewer pads itself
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

    /** How far above the bottom a floating message must sit to clear the tab bar (or the plain bottom edge). */
    static int barClearance(Activity a) {
        int fallback = Ui.dp(a, 96);
        try {
            View content = a.findViewById(android.R.id.content);
            View bar = content == null ? null : content.findViewWithTag(Layout.NAV_TAG);
            if (bar == null) return Ui.dp(a, 24);
            if (bar.getHeight() <= 0) return fallback;
            int margin = bar.getLayoutParams() instanceof ViewGroup.MarginLayoutParams
                    ? ((ViewGroup.MarginLayoutParams) bar.getLayoutParams()).bottomMargin : 0;
            return bar.getHeight() + margin + Ui.dp(a, 12);
        } catch (Throwable t) {
            return fallback;
        }
    }

    /** Facts about this device's edges, to paste into a bug report. */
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
