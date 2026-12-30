package com.fileman.app;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

final class Trash {
    static final String DIR = ".fm_trash";
    static final long KEEP = 7L * 24 * 60 * 60 * 1000;
    private static final String FROM = "from";
    private static final String ITEM = "item";

    static final class Entry {
        final File box;
        final File item;
        final File from;
        final long time;

        Entry(File box, File item, File from, long time) {
            this.box = box;
            this.item = item;
            this.from = from;
            this.time = time;
        }
    }

    private Trash() {
    }

    static boolean put(File volume, File f, long now) {
        return move(volume, f, now) != null;
    }

    static Entry move(File volume, File f, long now) {
        if (volume == null || f == null || !f.exists()) return null;
        String v = volume.getAbsolutePath() + File.separator;
        String p = f.getAbsolutePath();
        File trash = new File(volume, DIR);
        String t = trash.getAbsolutePath();
        if (!p.startsWith(v) || p.equals(t) || p.startsWith(t + File.separator) || p.contains(File.separator + ".." + File.separator)) return null;
        if (!trash.isDirectory() && !trash.mkdirs()) return null;
        try {
            new File(trash, ".nomedia").createNewFile();
        } catch (IOException ignored) {
        }
        File box = null;
        for (int i = 0; i < 100000 && box == null; i++) {
            File candidate = new File(trash, now + "-" + i);
            if (candidate.mkdir()) box = candidate;
            else if (!candidate.exists()) return null;
        }
        if (box == null) return null;
        File holder = new File(box, ITEM);
        try (OutputStream out = new FileOutputStream(new File(box, FROM))) {
            out.write(p.getBytes("UTF-8"));
        } catch (IOException e) {
            erase(box);
            return null;
        }
        if (!holder.mkdir() || !f.renameTo(new File(holder, f.getName()))) {
            erase(box);
            return null;
        }
        return read(volume, box);
    }

    static List<Entry> list(File volume) {
        List<Entry> out = new ArrayList<>();
        File[] boxes = new File(volume, DIR).listFiles();
        if (boxes == null) return out;
        for (File box : boxes) {
            Entry e = read(volume, box);
            if (e != null) out.add(e);
        }
        Collections.sort(out, (a, b) -> Long.compare(b.time, a.time));
        return out;
    }

    private static Entry read(File volume, File box) {
        if (!box.isDirectory()) return null;
        File[] held = new File(box, ITEM).listFiles();
        if (held == null || held.length != 1) return null;
        try (InputStream in = new FileInputStream(new File(box, FROM))) {
            byte[] buf = new byte[8192];
            int n = 0, r;
            while (n < buf.length && (r = in.read(buf, n, buf.length - n)) > 0) n += r;
            String from = new String(buf, 0, n, "UTF-8");
            if (!from.startsWith(volume.getAbsolutePath() + File.separator)) return null;
            long time = Long.parseLong(box.getName().substring(0, box.getName().indexOf('-')));
            return new Entry(box, held[0], new File(from), time);
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    static File restore(Entry e) {
        File parent = e.from.getParentFile();
        if (parent == null || (!parent.isDirectory() && !parent.mkdirs())) return null;
        File to = free(e.from);
        if (!e.item.renameTo(to)) return null;
        erase(e.box);
        return to;
    }

    static File free(File wanted) {
        if (!wanted.exists()) return wanted;
        String n = wanted.getName();
        int dot = n.lastIndexOf('.');
        String base = dot > 0 ? n.substring(0, dot) : n;
        String ext = dot > 0 ? n.substring(dot) : "";
        for (int i = 2; ; i++) {
            File f = new File(wanted.getParentFile(), base + " (" + i + ")" + ext);
            if (!f.exists()) return f;
        }
    }

    static int purge(File volume, long now) {
        int n = 0;
        for (Entry e : list(volume)) {
            if (now - e.time > KEEP && erase(e.box)) n++;
        }
        return n;
    }

    static boolean erase(File f) {
        if (f.isDirectory() && !link(f)) {
            File[] kids = f.listFiles();
            if (kids != null) for (File k : kids) erase(k);
        }
        return f.delete();
    }

    static long size(File f) {
        if (!f.isDirectory()) return f.length();
        if (link(f)) return 0;
        long n = 0;
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) n += size(k);
        return n;
    }

    private static boolean link(File f) {
        try {
            File parent = f.getParentFile();
            File here = parent == null ? f : new File(parent.getCanonicalFile(), f.getName());
            return !here.getCanonicalFile().equals(here.getAbsoluteFile());
        } catch (IOException e) {
            return true;
        }
    }
}
