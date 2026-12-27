package com.fileman.app;

import android.content.Context;
import android.os.SystemClock;

import java.text.DateFormatSymbols;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Formatting helpers (sizes, relative dates). */
public final class Fmt {
    private Fmt() {
    }

    public static String size(long b) {
        if (b < 1024) return b + " B";
        if (b < 1024 * 1024) return (b / 1024) + " KB";
        if (b < 1024L * 1024 * 1024) return String.format(Locale.US, "%.1f MB", b / 1048576.0);
        return String.format(Locale.US, "%.2f GB", b / 1073741824.0);
    }

    // ------------------------------------------------------------------ dates (follow the system 12/24-hour setting)

    private static volatile Context appCtx;
    private static volatile boolean h24 = true;
    private static volatile int gen;
    private static volatile long h24At;

    /** Called once from Application.onCreate. */
    static void init(Context c) {
        appCtx = c.getApplicationContext();
    }

    /** True when the phone is set to 24-hour time; re-read at most every 1.5 s so list rows stay cheap. */
    private static boolean is24() {
        long now = SystemClock.uptimeMillis();
        if (h24At != 0 && now - h24At < 1500) return h24;
        h24At = now;
        boolean v = true;
        try {
            Context c = appCtx;
            if (c != null) v = android.text.format.DateFormat.is24HourFormat(c);
        } catch (Throwable ignored) {
        }
        if (v != h24) {
            h24 = v;
            gen++;
        }
        return v;
    }

    /** Changes whenever the 12/24-hour setting or the app language changes: cached date strings older than this are stale. */
    static int dateGen() {
        is24();
        return gen * 2 + (Lang.isAr() ? 1 : 0);
    }

    private static final class Holder {
        String key;
        SimpleDateFormat f;
    }

    /** SimpleDateFormat is not thread-safe and dates are formatted on the UI thread and on workers, so one per thread. */
    private static final ThreadLocal<Holder> TL = new ThreadLocal<Holder>() {
        @Override
        protected Holder initialValue() {
            return new Holder();
        }
    };

    public static String date(long t) {
        if (t <= 0) return "";
        boolean is24 = is24();
        boolean ar = Lang.isAr();
        String key = (is24 ? "24" : "12") + (ar ? "a" : "e");
        Holder h = TL.get();
        if (h.f == null || !key.equals(h.key)) {
            SimpleDateFormat f = new SimpleDateFormat(is24 ? "yyyy/MM/dd HH:mm" : "yyyy/MM/dd hh:mm a", Locale.US);
            if (!is24 && ar) {
                DateFormatSymbols s = f.getDateFormatSymbols();
                s.setAmPmStrings(new String[]{"\u0635", "\u0645"});   // ص / م
                f.setDateFormatSymbols(s);
            }
            h.f = f;
            h.key = key;
        }
        return h.f.format(new Date(t));
    }

    private static String unit(long n, String one, String two, String few, String many) {
        if (n == 1) return one;
        if (n == 2) return two;
        if (n >= 3 && n <= 10) return n + " " + few;
        return n + " " + many;
    }

    private static String en(long n, String word) {
        return n + " " + word + (n == 1 ? "" : "s") + " ago";
    }

    /** Relative time ("منذ 3 ساعات" / "3 hours ago"). */
    public static String ago(long t) {
        if (t <= 0) return "";
        long s = Math.max(0, (System.currentTimeMillis() - t) / 1000);
        boolean ar = Lang.isAr();
        if (s < 45) return ar ? "الآن" : "just now";
        long m = s / 60;
        if (m < 60) {
            m = Math.max(1, m);
            return ar ? "منذ " + unit(m, "دقيقة", "دقيقتين", "دقائق", "دقيقة") : en(m, "minute");
        }
        long h = m / 60;
        if (h < 24) return ar ? "منذ " + unit(h, "ساعة", "ساعتين", "ساعات", "ساعة") : en(h, "hour");
        long d = h / 24;
        if (d < 30) return ar ? "منذ " + unit(d, "يوم", "يومين", "أيام", "يومًا") : en(d, "day");
        long mo = d / 30;
        if (mo < 12) return ar ? "منذ " + unit(mo, "شهر", "شهرين", "أشهر", "شهرًا") : en(mo, "month");
        long y = Math.max(1, d / 365);
        return ar ? "منذ " + unit(y, "سنة", "سنتين", "سنوات", "سنة") : en(y, "year");
    }
}
