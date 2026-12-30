package com.fileman.app;

import android.content.Context;
import android.os.Environment;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

final class Bin {
    private Bin() {
    }

    static List<File> volumes(Context c) {
        List<File> out = new ArrayList<>();
        out.add(Environment.getExternalStorageDirectory());
        out.addAll(Volumes.roots(c));
        return out;
    }

    static boolean put(Context c, File f) {
        return move(c, f) != null;
    }

    static Trash.Entry move(Context c, File f) {
        String p = f.getAbsolutePath();
        for (File v : volumes(c)) {
            if (p.startsWith(v.getAbsolutePath() + File.separator)) return Trash.move(v, f, System.currentTimeMillis());
        }
        return null;
    }

    static List<Trash.Entry> list(Context c) {
        List<Trash.Entry> out = new ArrayList<>();
        for (File v : volumes(c)) out.addAll(Trash.list(v));
        Collections.sort(out, (a, b) -> Long.compare(b.time, a.time));
        return out;
    }

    static void purge(Context c) {
        long now = System.currentTimeMillis();
        for (File v : volumes(c)) Trash.purge(v, now);
    }
}
