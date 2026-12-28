package com.fileman.app;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Environment;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

final class Versions {
    static final int ARCHIVE = 0, APK = 1, FOLDER = 2;
    private static final long DAY = 24L * 60 * 60 * 1000;
    private static final long KEEP_OLD = 14 * DAY;
    private static final int SIGNATURE = 400;
    private static final int MAX_FOUND = 1500;
    private static final String PREF_AUTO = "ver_auto";
    private static final String PREF_MOVED = "ver_moved";
    private static final Set<String> ARCHIVES = new HashSet<>(Arrays.asList("zip", "rar", "7z", "tar", "gz", "xz", "bz2", "tgz"));
    private static final Set<String> MARKERS = new HashSet<>(Arrays.asList(".git", "build.gradle", "build.gradle.kts",
            "settings.gradle", "package.json", "pom.xml", "pubspec.yaml", "AndroidManifest.xml"));
    private static final Set<String> SKIP = new HashSet<>(Arrays.asList("Android", "DCIM", "LOST.DIR"));

    private static final Set<String> CATEGORY = new HashSet<>(Arrays.asList(
            "Images", "Videos", "Audio", "Archives", "Apps", "Documents", "Contacts", "WhatsApp", "Telegram", "Screenshots"));

    private static final Set<String> DOCS = new HashSet<>(Arrays.asList(
            "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "apks", "xapk", "apkm", "aab", "jar"));
    private static final Pattern VERSIONED = Pattern.compile(
            "(?i)(\\(\\d+\\)|[ _.-]v\\d+|\\d+\\.\\d+\\.\\d+|[ _-](final|copy|new|old|updated|fixed)|نسخة|معدل)[^/]*\\.[a-z0-9]+$");

    static final class Item {
        final File file;
        final int kind;
        String key;
        long size;
        long time;
        long code;
        String version = "";
        String label = "";
        long installed = -1;
        String installedVersion = "";
        boolean sure;
        private Set<String> entries;

        Item(File file, int kind) {
            this.file = file;
            this.kind = kind;
        }
    }

    static final class Group {
        final String name;
        final List<Item> older = new ArrayList<>();

        Group(String name) {
            this.name = name;
        }
    }

    private Versions() {
    }

    static String oldDirName(Context c) {
        return c.getString(R.string.ver_folder);
    }

    static boolean auto(Context c) {
        return "on".equals(Store.strPref(c, PREF_AUTO, "off"));
    }

    static void setAuto(Context c, boolean on) {
        Store.setStrPref(c, PREF_AUTO, on ? "on" : "off");
    }

    static List<Group> scan(Context c, File root, BooleanSupplier stop) {
        return scan(c, root, stop, n -> {
        });
    }

    static List<Group> scan(Context c, File root, BooleanSupplier stop, IntConsumer progress) {
        List<Item> found = new ArrayList<>();
        walk(c, root, 0, found, stop);
        Map<String, List<Item>> byKey = new LinkedHashMap<>();
        int done = 0;
        for (Item it : found) {
            if (stop.getAsBoolean()) break;
            if (++done % 25 == 0) progress.accept(done);
            describe(c, it);
            if (it.key == null) continue;
            String k = it.kind + ":" + it.key;
            List<Item> l = byKey.get(k);
            if (l == null) {
                l = new ArrayList<>();
                byKey.put(k, l);
            }
            l.add(it);
        }
        List<Group> out = new ArrayList<>();
        for (List<Item> l : byKey.values()) {
            if (stop.getAsBoolean()) continue;
            Item first = l.get(0);
            boolean installed = first.kind == APK && first.installed >= 0;
            if (l.size() < 2 && !(installed && first.installed > first.code)) continue;
            for (Item it : l) if (it.kind == FOLDER) measure(it, it.file, 0, new int[]{1500}, stop);
            Collections.sort(l, (a, b) -> a.code != b.code ? Long.compare(b.code, a.code) : Long.compare(b.time, a.time));
            if (DOCS.contains(Cats.extOf(first.file.getName())) && !marked(l)) continue;
            Item newest = l.get(0);
            boolean onPhone = installed && newest.installed > newest.code;
            Group g = new Group(onPhone
                    ? c.getString(R.string.ver_installed, newest.label + " " + newest.installedVersion)
                    : newest.file.getName());
            if (newest.kind != APK) newest.entries = entries(newest, stop);
            for (int i = onPhone ? 0 : 1; i < l.size(); i++) {
                Item it = l.get(i);
                if (it.kind == APK) {
                    it.sure = it.code > 0;
                } else {
                    it.entries = entries(it, stop);
                    double same = similarity(newest.entries, it.entries);
                    if (same >= 0 && same < 0.4) continue;
                    it.sure = it.kind == ARCHIVE && same >= 0.4;
                }
                g.older.add(it);
            }
            if (!g.older.isEmpty()) out.add(g);
        }
        Collections.sort(out, (a, b) -> Long.compare(bytes(b), bytes(a)));
        return out;
    }

    static long bytes(Group g) {
        long n = 0;
        for (Item it : g.older) n += it.size;
        return n;
    }

    private static void walk(Context c, File dir, int depth, List<Item> out, BooleanSupplier stop) {
        if (stop.getAsBoolean() || depth > 4 || out.size() >= MAX_FOUND) return;
        File[] kids = dir.listFiles();
        if (kids == null) return;
        String parent = dir.getName();
        boolean shelf = parent.equals(Environment.DIRECTORY_DOWNLOADS) || parent.equals(Environment.DIRECTORY_DOCUMENTS);
        String old = oldDirName(c);
        for (File f : kids) {
            if (stop.getAsBoolean() || out.size() >= MAX_FOUND) return;
            String n = f.getName();
            if (n.startsWith(".")) continue;
            if (f.isDirectory()) {
                if (Cats.isLink(f) || n.equals(old) || n.equals("node_modules") || n.equals("build") || (depth == 0 && SKIP.contains(n))) continue;
                boolean standard = n.equals(Environment.DIRECTORY_DOWNLOADS) || n.equals(Environment.DIRECTORY_DOCUMENTS);
                if (!standard && (project(f) || wrapper(f))) {
                    out.add(new Item(f, FOLDER));
                    continue;
                }
                if (!standard && shelf && !CATEGORY.contains(n) && !SmartIndex.topics().contains(n) && ProjectKey.of(n) != null) {
                    out.add(new Item(f, FOLDER));
                }
                walk(c, f, depth + 1, out, stop);
            } else {
                String ext = Cats.extOf(n);
                if (ext.equals("apk")) out.add(new Item(f, APK));
                else if (ARCHIVES.contains(ext) || (shelf && DOCS.contains(ext))) {
                    out.add(new Item(f, ARCHIVE));
                }
            }
        }
    }

    private static boolean marked(List<Item> l) {
        for (Item it : l) if (VERSIONED.matcher(it.file.getName()).find()) return true;
        return false;
    }

    private static boolean wrapper(File d) {
        File[] kids = d.listFiles();
        return kids != null && kids.length == 1 && kids[0].isDirectory() && project(kids[0]);
    }

    private static boolean project(File d) {
        for (String m : MARKERS) if (new File(d, m).exists()) return true;
        return false;
    }

    private static void describe(Context c, Item it) {
        if (it.kind == FOLDER) {
            it.key = ProjectKey.of(it.file.getName());
            it.time = it.file.lastModified();
            return;
        }
        it.size = it.file.length();
        it.time = it.file.lastModified();
        if (it.kind == APK) {
            try {
                PackageManager pm = c.getPackageManager();
                PackageInfo p = pm.getPackageArchiveInfo(it.file.getPath(), 0);
                if (p != null && p.packageName != null) {
                    it.key = p.packageName;
                    it.code = Build.VERSION.SDK_INT >= 28 ? p.getLongVersionCode() : p.versionCode;
                    it.version = p.versionName == null ? "" : p.versionName;
                    installed(pm, it, p);
                    return;
                }
            } catch (Throwable ignored) {
            }
        }
        it.key = ProjectKey.of(it.file.getName());
        String ext = Cats.extOf(it.file.getName());
        if (it.key != null && DOCS.contains(ext)) it.key += "." + ext;
    }

    private static void installed(PackageManager pm, Item it, PackageInfo archive) {
        try {
            PackageInfo p = pm.getPackageInfo(archive.packageName, 0);
            it.installed = Build.VERSION.SDK_INT >= 28 ? p.getLongVersionCode() : p.versionCode;
            it.installedVersion = p.versionName == null ? "" : p.versionName;
            it.label = String.valueOf(pm.getApplicationLabel(p.applicationInfo));
        } catch (Exception ignored) {
        }
    }

    private static void measure(Item it, File dir, int depth, int[] budget, BooleanSupplier stop) {
        if (stop.getAsBoolean() || depth > 12 || budget[0] <= 0) return;
        File[] kids = dir.listFiles();
        if (kids == null) return;
        for (File f : kids) {
            if (budget[0]-- <= 0) return;
            if (f.isDirectory()) {
                if (!Cats.isLink(f)) measure(it, f, depth + 1, budget, stop);
            } else {
                it.size += f.length();
                it.time = Math.max(it.time, f.lastModified());
            }
        }
    }

    private static Set<String> entries(Item it, BooleanSupplier stop) {
        Set<String> out = new HashSet<>();
        if (it.kind == FOLDER) {
            File base = it.file;
            File[] kids = base.listFiles();
            if (kids != null && kids.length == 1 && kids[0].isDirectory()) base = kids[0];
            list(base, "", out, stop);
        } else if (Cats.extOf(it.file.getName()).equals("zip")) {
            try (ZipFile z = new ZipFile(it.file)) {
                Enumeration<? extends ZipEntry> en = z.entries();
                List<String> names = new ArrayList<>();
                String top = null;
                boolean single = true;
                while (en.hasMoreElements() && names.size() < SIGNATURE * 4 && !stop.getAsBoolean()) {
                    ZipEntry e = en.nextElement();
                    if (e.isDirectory()) continue;
                    String n = e.getName();
                    int slash = n.indexOf('/');
                    String head = slash < 0 ? "" : n.substring(0, slash);
                    if (top == null) top = head;
                    else if (!top.equals(head)) single = false;
                    names.add(n);
                }
                for (String n : names) out.add(single && top != null && !top.isEmpty() ? n.substring(top.length() + 1) : n);
            } catch (Exception ignored) {
            }
        }
        return out;
    }

    private static void list(File dir, String prefix, Set<String> out, BooleanSupplier stop) {
        if (stop.getAsBoolean() || out.size() >= SIGNATURE * 4) return;
        File[] kids = dir.listFiles();
        if (kids == null) return;
        for (File f : kids) {
            String n = f.getName();
            if (n.equals("build") || n.equals(".git") || n.equals(".gradle") || n.equals("node_modules")) continue;
            if (f.isDirectory()) {
                if (!Cats.isLink(f)) list(f, prefix + n + "/", out, stop);
            } else {
                out.add(prefix + n);
            }
        }
    }

    private static double similarity(Set<String> a, Set<String> b) {
        if (a == null || b == null || a.isEmpty() || b.isEmpty()) return -1;
        int both = 0;
        for (String s : a) if (b.contains(s)) both++;
        return both / (double) (a.size() + b.size() - both);
    }

    static int tidyDownloads(Context c) {
        purge(c);
        if (!auto(c)) return 0;
        File downloads = SmartPlan.downloads();
        File old = new File(downloads, oldDirName(c));
        String prefix = downloads.getAbsolutePath() + File.separator;
        long now = System.currentTimeMillis();
        StringBuilder record = new StringBuilder(Store.strPref(c, PREF_MOVED, ""));
        List<String> touched = new ArrayList<>();
        int moved = 0;
        for (Group g : scan(c, downloads, () -> false)) {
            for (Item it : g.older) {
                if (!it.sure || it.kind == FOLDER || !it.file.getAbsolutePath().startsWith(prefix)) continue;
                if (now - it.time < 10 * 60 * 1000L) continue;
                if (!old.isDirectory() && !old.mkdirs()) return moved;
                File to = SmartPlan.unique(new File(old, it.file.getName()), new HashSet<String>());
                if (it.file.renameTo(to)) {
                    record.append(now).append('\t').append(to.getAbsolutePath()).append('\n');
                    touched.add(it.file.getAbsolutePath());
                    touched.add(to.getAbsolutePath());
                    moved++;
                }
            }
        }
        if (moved > 0) {
            Store.setStrPref(c, PREF_MOVED, record.toString());
            SmartPlan.scan(c, touched);
            Flash.later(c, c.getString(R.string.ver_moved, moved));
        }
        return moved;
    }

    private static void purge(Context c) {
        String record = Store.strPref(c, PREF_MOVED, "");
        if (record.isEmpty()) return;
        StringBuilder keep = new StringBuilder();
        List<String> gone = new ArrayList<>();
        long now = System.currentTimeMillis();
        for (String line : record.split("\n")) {
            String[] p = line.split("\t");
            if (p.length != 2) continue;
            File f = new File(p[1]);
            if (!f.isFile()) continue;
            long at;
            try {
                at = Long.parseLong(p[0]);
            } catch (NumberFormatException e) {
                continue;
            }
            if (auto(c) && now - at > KEEP_OLD && f.delete()) gone.add(p[1]);
            else keep.append(line).append('\n');
        }
        Store.setStrPref(c, PREF_MOVED, keep.toString());
        SmartPlan.scan(c, gone);
    }
}
