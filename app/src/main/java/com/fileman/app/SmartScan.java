package com.fileman.app;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Build;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

final class SmartScan {
    private SmartScan() {
    }

    static final int K_DUP = 0, K_APK = 1, K_STALE = 2, K_JUNK = 3, K_EMPTY = 4, K_SIM = 5, K_ZIP = 6;
    static final long DAY = 24L * 60 * 60 * 1000;
    static final long MIN_DUP = 16 * 1024;
    static final long BIG = 50L * 1024 * 1024;
    static final long STALE = 180L * DAY;
    private static final int BUDGET = 250000;
    private static final int MAX_ITEMS = 3000;

    private static final Set<String> KEEP_DIRS = new HashSet<>(Arrays.asList("camera", "download", "documents",
            "pictures", "music", "movies", "dcim", "screenshots", "recordings", "alarms", "notifications",
            "ringtones", "podcasts", "audiobooks", "android"));
    private static final Set<String> MARKERS = new HashSet<>(Arrays.asList(".git", "build.gradle", "build.gradle.kts",
            "settings.gradle", "package.json", "pom.xml", "pubspec.yaml", "AndroidManifest.xml"));
    private static final String[] CHAT = {"whatsapp", "telegram", "messenger", "viber", "signal"};

    static final class Item {
        final File f;
        final int kind;
        final long size;
        final String note;
        boolean checked;

        Item(File f, int kind, long size, String note, boolean checked) {
            this.f = f;
            this.kind = kind;
            this.size = size;
            this.note = note;
            this.checked = checked;
        }
    }

    static final class Result {
        final List<Item> items = new ArrayList<>();
        boolean partial;
    }

    private static final class Ctx {
        final BooleanSupplier stop;
        final PackageManager pm;
        final long now = System.currentTimeMillis();
        final Map<Long, List<File>> sizes = new HashMap<>();
        final Map<File, List<File>> photos = new HashMap<>();
        final List<File> zips = new ArrayList<>();
        final List<Item> out = new ArrayList<>();
        int budget = BUDGET;
        int apks;
        int images;

        Ctx(Context c, BooleanSupplier stop) {
            this.stop = stop;
            this.pm = c.getPackageManager();
        }
    }

    static Result scan(Context c, File root, BooleanSupplier stop) {
        Ctx x = new Ctx(c, stop);
        walk(x, root, 0, false, false);
        Result r = new Result();
        r.partial = x.budget <= 0;
        r.items.addAll(x.out);
        resolveDupes(x, r);
        resolveZips(x, r);
        resolveSimilar(x, r);
        Collections.sort(r.items, (a, b) -> a.kind != b.kind ? Integer.compare(a.kind, b.kind) : Long.compare(b.size, a.size));
        if (r.items.size() > MAX_ITEMS) r.items.subList(MAX_ITEMS, r.items.size()).clear();
        return r;
    }

    private static boolean isChat(String path) {
        String p = path.toLowerCase(Locale.ROOT);
        for (String k : CHAT) if (p.contains("/" + k) || p.contains("." + k) || p.contains("com." + k)) return true;
        return false;
    }

    private static void walk(Ctx x, File dir, int depth, boolean android, boolean project) {
        if (x.stop.getAsBoolean() || x.budget <= 0 || depth > 20) return;
        File[] arr = dir.listFiles();
        if (arr == null) return;
        if (!project && depth > 0) {
            for (File f : arr) {
                if (MARKERS.contains(f.getName())) {
                    project = true;
                    break;
                }
            }
        }
        for (File f : arr) {
            if (x.stop.getAsBoolean() || x.budget <= 0) return;
            String n = f.getName();
            if (n.startsWith(".")) {
                if (!android && n.equals(".thumbnails") && f.isDirectory()) thumbs(x, f);
                continue;
            }
            if (depth == 0 && n.equals("Android")) {
                File m = new File(f, "media");
                if (m.isDirectory()) walk(x, m, 1, true, false);
                continue;
            }
            x.budget--;
            if (f.isDirectory()) {
                if (Cats.isLink(f)) continue;
                walk(x, f, depth + 1, android, project);
                if (!android && depth >= 1 && !KEEP_DIRS.contains(n.toLowerCase(Locale.ROOT))) {
                    String[] kids = f.list();
                    if (kids != null && kids.length == 0) x.out.add(new Item(f, K_EMPTY, 0, "", true));
                }
            } else {
                visit(x, f, android, project);
            }
        }
    }

    private static void thumbs(Ctx x, File dir) {
        File[] arr = dir.listFiles();
        if (arr == null) return;
        for (File f : arr) {
            if (x.stop.getAsBoolean()) return;
            if (f.isFile() && f.length() > 0) x.out.add(new Item(f, K_JUNK, f.length(), "", true));
        }
    }

    private static boolean isTemp(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        if (n.equals("thumbs.db") || n.equals("desktop.ini") || n.startsWith("~$")) return true;
        String ext = Cats.extOf(n);
        return ext.equals("tmp") || ext.equals("temp") || ext.equals("bak") || ext.equals("chk") || ext.equals("dmp");
    }

    private static void visit(Ctx x, File f, boolean android, boolean project) {
        long len = f.length();
        String name = f.getName();
        String path = f.getAbsolutePath();
        if (!android) {
            if (len == 0) {
                x.out.add(new Item(f, K_JUNK, 0, "", true));
                return;
            }
            if (isTemp(name)) {
                x.out.add(new Item(f, K_JUNK, len, "", true));
                return;
            }
        }
        String ext = Cats.extOf(name);
        if (!android && ext.equals("apk") && x.apks < 300) {
            x.apks++;
            String note = installedNote(x.pm, f);
            if (note != null) {
                x.out.add(new Item(f, K_APK, len, note, true));
                return;
            }
        }
        if (!project && len >= MIN_DUP && (!android || isChat(path))) {
            List<File> l = x.sizes.get(len);
            if (l == null) {
                l = new ArrayList<>(2);
                x.sizes.put(len, l);
            }
            l.add(f);
        }
        if (!android && !project && ext.equals("zip") && x.zips.size() < 200) x.zips.add(f);
        if (!android && !project && len >= MIN_DUP && x.images < 3000
                && (ext.equals("jpg") || ext.equals("jpeg") || ext.equals("png") || ext.equals("webp") || ext.equals("heic"))) {
            x.images++;
            File parent = f.getParentFile();
            List<File> l = x.photos.get(parent);
            if (l == null) {
                l = new ArrayList<>();
                x.photos.put(parent, l);
            }
            l.add(f);
        }
        if (!android && len >= BIG && x.now - lastUsed(f, x.now) >= STALE) {
            x.out.add(new Item(f, K_STALE, len, Fmt.ago(lastUsed(f, x.now)), false));
        }
    }

    private static long lastUsed(File f, long now) {
        long t = f.lastModified();
        try {
            long a = android.system.Os.stat(f.getPath()).st_atime * 1000L;
            if (a > t && a <= now) t = a;
        } catch (Throwable ignored) {
        }
        return t;
    }

    private static long code(PackageInfo p) {
        return Build.VERSION.SDK_INT >= 28 ? p.getLongVersionCode() : p.versionCode;
    }

    private static String installedNote(PackageManager pm, File f) {
        try {
            PackageInfo arch = pm.getPackageArchiveInfo(f.getPath(), 0);
            if (arch == null || arch.packageName == null) return null;
            PackageInfo inst = pm.getPackageInfo(arch.packageName, 0);
            if (code(inst) >= code(arch)) return arch.packageName;
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static void resolveDupes(Ctx x, Result r) {
        for (Map.Entry<Long, List<File>> e : x.sizes.entrySet()) {
            if (x.stop.getAsBoolean()) return;
            List<File> same = e.getValue();
            if (same.size() < 2) continue;
            Map<String, List<File>> byPartial = new HashMap<>();
            for (File f : same) {
                String h = partial(f, e.getKey(), x.stop);
                if (h != null) add(byPartial, h, f);
            }
            for (List<File> pl : byPartial.values()) {
                if (pl.size() < 2) continue;
                Map<String, List<File>> full = new HashMap<>();
                for (File f : pl) {
                    String h = full(f, x.stop);
                    if (h != null) add(full, h, f);
                }
                for (List<File> g : full.values()) {
                    if (g.size() < 2) continue;
                    final Map<File, Long> mods = new HashMap<>();
                    for (File gf : g) mods.put(gf, gf.lastModified());
                    Collections.sort(g, (a, b) -> {
                        int ra = rank(a), rb = rank(b);
                        if (ra != rb) return Integer.compare(ra, rb);
                        boolean ca = copyName(a.getName()), cb = copyName(b.getName());
                        if (ca != cb) return ca ? 1 : -1;
                        return Long.compare(mods.get(a), mods.get(b));
                    });
                    File keep = g.get(0);
                    for (int i = 1; i < g.size(); i++) {
                        File d = g.get(i);
                        boolean safe = rank(d) >= 2 || (d.getParent() != null && d.getParent().equals(keep.getParent()));
                        r.items.add(new Item(d, K_DUP, e.getKey(), keep.getName(), safe));
                    }
                }
            }
        }
    }

    private static int rank(File f) {
        String p = f.getAbsolutePath();
        if (p.contains("/DCIM/")) return 0;
        if (isChat(p)) return 2;
        if (p.contains("/Download/")) return 3;
        return 1;
    }

    private static boolean copyName(String n) {
        return n.matches("(?i).*(\\(\\d+\\)|[ _-]copy|نسخة)[^.]*(\\.[^.]+)?$");
    }

    private static void resolveZips(Ctx x, Result r) {
        for (File zip : x.zips) {
            if (x.stop.getAsBoolean()) return;
            String name = zip.getName();
            File folder = new File(zip.getParentFile(), name.substring(0, name.length() - 4));
            if (folder.isDirectory() && extracted(zip, folder)) {
                r.items.add(new Item(zip, K_ZIP, zip.length(), folder.getName(), false));
            }
        }
    }

    private static boolean extracted(File zip, File folder) {
        try (ZipFile z = new ZipFile(zip)) {
            Enumeration<? extends ZipEntry> en = z.entries();
            int seen = 0;
            while (en.hasMoreElements()) {
                ZipEntry e = en.nextElement();
                if (e.isDirectory()) continue;
                if (++seen > 3000) return false;
                String n = e.getName();
                File out = new File(folder, n);
                if (!out.isFile() && n.startsWith(folder.getName() + "/")) out = new File(folder.getParentFile(), n);
                if (!out.isFile() || out.length() != e.getSize()) return false;
            }
            return seen > 0;
        } catch (Exception e) {
            return false;
        }
    }

    private static void resolveSimilar(Ctx x, Result r) {
        Set<File> taken = new HashSet<>();
        for (Item it : r.items) taken.add(it.f);
        for (List<File> list : x.photos.values()) {
            if (list.size() < 2) continue;
            final Map<File, Long> mods = new HashMap<>();
            for (File f : list) mods.put(f, f.lastModified());
            Collections.sort(list, (a, b) -> Long.compare(mods.get(a), mods.get(b)));
            List<File> burst = new ArrayList<>();
            long last = 0;
            for (File f : list) {
                if (x.stop.getAsBoolean()) return;
                long t = mods.get(f);
                if (t - last > 2 * 60 * 1000L) {
                    similar(x, r, burst, taken);
                    burst.clear();
                }
                last = t;
                burst.add(f);
            }
            similar(x, r, burst, taken);
        }
    }

    private static void similar(Ctx x, Result r, List<File> burst, Set<File> taken) {
        if (burst.size() < 2) return;
        List<File> kept = new ArrayList<>();
        List<Long> hashes = new ArrayList<>();
        List<File> sorted = new ArrayList<>(burst);
        Collections.sort(sorted, (a, b) -> Long.compare(b.length(), a.length()));
        for (File f : sorted) {
            if (x.stop.getAsBoolean()) return;
            if (taken.contains(f)) continue;
            Long h = look(f);
            if (h == null) continue;
            int match = -1;
            for (int i = 0; i < hashes.size(); i++) {
                if (Long.bitCount(hashes.get(i) ^ h) <= 5) {
                    match = i;
                    break;
                }
            }
            if (match < 0) {
                kept.add(f);
                hashes.add(h);
            } else {
                r.items.add(new Item(f, K_SIM, f.length(), kept.get(match).getName(), false));
            }
        }
    }

    private static Long look(File f) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(f.getPath(), o);
            if (o.outWidth <= 0 || o.outHeight <= 0) return null;
            o.inJustDecodeBounds = false;
            o.inSampleSize = 1;
            while (Math.min(o.outWidth, o.outHeight) / (o.inSampleSize * 2) >= 32) o.inSampleSize *= 2;
            Bitmap full = BitmapFactory.decodeFile(f.getPath(), o);
            if (full == null) return null;
            Bitmap s = Bitmap.createScaledBitmap(full, 9, 8, true);
            long h = 0;
            for (int y = 0; y < 8; y++) {
                for (int i = 0; i < 8; i++) h = h << 1 | (luma(s.getPixel(i, y)) > luma(s.getPixel(i + 1, y)) ? 1 : 0);
            }
            if (s != full) s.recycle();
            full.recycle();
            return Long.bitCount(h) < 4 ? null : h;
        } catch (Throwable t) {
            return null;
        }
    }

    private static int luma(int p) {
        return (p >> 16 & 0xFF) * 3 + (p >> 8 & 0xFF) * 6 + (p & 0xFF);
    }

    private static void add(Map<String, List<File>> m, String k, File f) {
        List<File> l = m.get(k);
        if (l == null) {
            l = new ArrayList<>(2);
            m.put(k, l);
        }
        l.add(f);
    }

    private static String hex(byte[] d) {
        StringBuilder sb = new StringBuilder(d.length * 2);
        for (byte b : d) sb.append(String.format(Locale.US, "%02x", b));
        return sb.toString();
    }

    static String partial(File f, long size, BooleanSupplier stop) {
        try (RandomAccessFile raf = new RandomAccessFile(f, "r")) {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            int chunk = (int) Math.min(65536, size);
            byte[] buf = new byte[chunk];
            raf.readFully(buf);
            md.update(buf);
            if (size > chunk) {
                raf.seek(size - chunk);
                raf.readFully(buf);
                md.update(buf);
            }
            return hex(md.digest());
        } catch (Exception e) {
            return null;
        }
    }

    static String full(File f, BooleanSupplier stop) {
        try (InputStream in = new FileInputStream(f)) {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] buf = new byte[1 << 17];
            int r;
            while ((r = in.read(buf)) > 0) {
                if (stop.getAsBoolean()) return null;
                md.update(buf, 0, r);
            }
            return hex(md.digest());
        } catch (Exception e) {
            return null;
        }
    }
}
