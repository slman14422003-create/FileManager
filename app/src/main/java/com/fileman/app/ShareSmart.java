package com.fileman.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Environment;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

final class ShareSmart {
    private ShareSmart() {
    }

    static final class Pick {
        String key;
        int label;
        int icon;
        List<String> paths = new ArrayList<>();
        long size;
    }

    private static final String PREFS = "sharesmart";
    private static final long RECENT = 3L * 24 * 60 * 60 * 1000;
    private static final int CAP = 300;

    private static SharedPreferences p(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static void record(Context c, boolean sent, long bytes, long ms, int files) {
        if (bytes <= 0 || files <= 0) return;
        SharedPreferences sp = p(c);
        double speed = ms >= 1000 && bytes >= 256 * 1024 ? bytes * 1000.0 / ms : 0;
        double old = Double.longBitsToDouble(sp.getLong("speed", 0));
        double now = speed <= 0 ? old : old <= 0 ? speed : old * 0.65 + speed * 0.35;
        SharedPreferences.Editor e = sp.edit()
                .putLong("speed", Double.doubleToLongBits(now))
                .putInt("n", sp.getInt("n", 0) + 1)
                .putLong("b", sp.getLong("b", 0) + bytes)
                .putLong("lastAt", System.currentTimeMillis())
                .putLong("lastBytes", bytes)
                .putInt("lastFiles", files)
                .putBoolean("lastSent", sent);
        e.apply();
        Assistant.log(c, "share", files, sent ? "send" : "receive");
    }

    static long speed(Context c) {
        return (long) Double.longBitsToDouble(p(c).getLong("speed", 0));
    }

    static int count(Context c) {
        return p(c).getInt("n", 0);
    }

    static long totalBytes(Context c) {
        return p(c).getLong("b", 0);
    }

    static long lastAt(Context c) {
        return p(c).getLong("lastAt", 0);
    }

    static String eta(Context c, long bytes) {
        long sp = speed(c);
        if (sp <= 0 || bytes <= 0) return null;
        long s = Math.max(1, bytes / sp);
        if (s >= 3600) return String.format(Locale.US, "%d:%02d:%02d", s / 3600, (s / 60) % 60, s % 60);
        return String.format(Locale.US, "%d:%02d", s / 60, s % 60);
    }

    private static void scan(File dir, long since, boolean photosVideos, Pick out) {
        File[] fs = dir.listFiles();
        if (fs == null) return;
        for (File f : fs) {
            if (out.paths.size() >= CAP) return;
            if (!f.isFile() || f.isHidden() || f.length() <= 0) continue;
            if (f.lastModified() < since) continue;
            String n = f.getName().toLowerCase(Locale.ROOT);
            if (n.endsWith(".tmp") || n.endsWith(".part") || n.endsWith(".crdownload") || n.endsWith(".pending")
                    || n.startsWith(".trashed") || n.startsWith(".pending")) continue;
            if (photosVideos) {
                int t = Cats.typeOfExt(Cats.extOf(f.getName()));
                if (t != Cats.T_IMG && t != Cats.T_VID) continue;
            }
            out.paths.add(f.getAbsolutePath());
            out.size += f.length();
        }
    }

    static List<Pick> picks() {
        List<Pick> r = new ArrayList<>();
        long since = System.currentTimeMillis() - RECENT;
        File root = Environment.getExternalStorageDirectory();
        Pick cam = new Pick();
        cam.key = "sm_cam";
        cam.label = R.string.sm_cam;
        cam.icon = R.drawable.ic_image;
        scan(new File(root, "DCIM/Camera"), since, true, cam);
        Pick shot = new Pick();
        shot.key = "sm_shot";
        shot.label = R.string.sm_shot;
        shot.icon = R.drawable.ic_image;
        scan(new File(root, "Pictures/Screenshots"), since, true, shot);
        scan(new File(root, "DCIM/Screenshots"), since, true, shot);
        Pick dl = new Pick();
        dl.key = "sm_dl";
        dl.label = R.string.sm_dl;
        dl.icon = R.drawable.ic_download;
        scan(new File(root, "Download"), since, false, dl);
        if (!cam.paths.isEmpty()) r.add(cam);
        if (!shot.paths.isEmpty()) r.add(shot);
        if (!dl.paths.isEmpty()) r.add(dl);
        return r;
    }
}
