package com.fileman.app;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

final class FileOps {
    static final long BIG_FILE = 8L << 20;
    static final int WALK_BUDGET = 200000;
    private static final int MAX_DEPTH = 200;
    private static final long CHUNK = 8L << 20;

    private FileOps() {
    }

    static final class Cancelled extends IOException {
        Cancelled() {
            super("cancelled");
        }
    }

    static final class Failed extends IOException {
        static final int MKDIR = 1, INTO_SELF = 2, UNSAFE = 3, NO_SPACE = 4, ENCRYPTED = 5, UNSUPPORTED = 6, EXISTS = 7, VERIFY = 8;
        final int code;
        final String name;
        final long need;
        final long have;

        Failed(int code, String name) {
            this(code, name, 0, 0);
        }

        Failed(int code, String name, long need, long have) {
            super("failed " + code + (name == null ? "" : " " + name));
            this.code = code;
            this.name = name;
            this.need = need;
            this.have = have;
        }
    }

    interface Host {
        boolean cancelled();

        void begin(long total);

        void name(String name);

        void bytes(long n);

        default boolean rename(File from, File to) {
            return from.renameTo(to);
        }

        default void erase(File f) {
            deleteTree(f);
        }
    }

    interface Listener {
        void target(File target);

        void moved(File from, File to);

        void copied(File to);
    }

    static boolean isLink(File f) {
        try {
            return Files.isSymbolicLink(f.toPath());
        } catch (Throwable t) {
            return false;
        }
    }

    static boolean present(File f) {
        return f.exists() || isLink(f);
    }

    static File unique(File dir, String name) {
        File f = new File(dir, name);
        if (!present(f)) return f;
        String base = name;
        String ext = "";
        int i = name.lastIndexOf('.');
        if (i > 0) {
            base = name.substring(0, i);
            ext = name.substring(i);
        }
        int n = 1;
        while (true) {
            File c = new File(dir, base + " (" + n + ")" + ext);
            if (!present(c)) return c;
            n++;
        }
    }

    static File reserve(File dir, String name) throws IOException {
        String base = name;
        String ext = "";
        int i = name.lastIndexOf('.');
        if (i > 0) {
            base = name.substring(0, i);
            ext = name.substring(i);
        }
        for (int n = 0; n < 100000; n++) {
            File c = new File(dir, n == 0 ? name : base + " (" + n + ")" + ext);
            if (c.createNewFile()) return c;
        }
        throw new Failed(Failed.EXISTS, name);
    }

    static String stripExt(String n) {
        int i = n.lastIndexOf('.');
        return i > 0 ? n.substring(0, i) : n;
    }

    static String archiveBase(String n) {
        String l = n.toLowerCase(Locale.ROOT);
        for (String d : new String[]{".tar.gz", ".tar.bz2", ".tar.xz"}) {
            if (l.endsWith(d) && n.length() > d.length()) return n.substring(0, n.length() - d.length());
        }
        for (String d : new String[]{".tgz", ".tbz2", ".txz"}) {
            if (l.endsWith(d) && n.length() > d.length()) return n.substring(0, n.length() - d.length());
        }
        return stripExt(n);
    }

    static String canon(File f) {
        try {
            return f.getCanonicalPath();
        } catch (IOException e) {
            return f.getAbsolutePath();
        }
    }

    static boolean isInside(File child, File parent) {
        String c = canon(child);
        String p = canon(parent);
        return c.equals(p) || c.startsWith(p.endsWith(File.separator) ? p : p + File.separator);
    }

    static long treeBytes(File f, File skip, int[] budget) {
        if (f.equals(skip) || budget[0]-- <= 0) return 0;
        if (!f.isDirectory()) return f.length();
        if (isLink(f)) return 0;
        long t = 0;
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) t += treeBytes(k, skip, budget);
        return t;
    }

    static boolean deleteTree(File f) {
        if (!isLink(f) && f.isDirectory()) {
            File[] kids = f.listFiles();
            if (kids != null) for (File k : kids) deleteTree(k);
        }
        return f.delete();
    }

    static boolean sameTree(File a, File b) {
        return sameTree(a, b, 0);
    }

    private static boolean sameTree(File a, File b, int depth) {
        if (depth > MAX_DEPTH) return false;
        if (a.isDirectory()) {
            if (!b.isDirectory()) return false;
            File[] kids = a.listFiles();
            if (kids != null) for (File k : kids) if (!sameTree(k, new File(b, k.getName()), depth + 1)) return false;
            return true;
        }
        return b.isFile() && a.length() == b.length();
    }

    static void copyNew(File src, File dst, Host host) throws IOException {
        if (present(dst)) throw new Failed(Failed.EXISTS, dst.getName());
        try {
            copyTree(src, dst, host);
        } catch (IOException | RuntimeException e) {
            host.erase(dst);
            throw e;
        }
    }

    private static void copyTree(File src, File dst, Host host) throws IOException {
        final List<File[]> jobs = new ArrayList<>();
        plan(src, dst, jobs, 0, host);
        if (jobs.isEmpty()) return;
        final List<File[]> small = new ArrayList<>();
        final List<File[]> big = new ArrayList<>();
        for (File[] j : jobs) (j[0].length() >= BIG_FILE ? big : small).add(j);
        for (File[] j : big) copyFile(j[0], j[1], host);
        if (small.size() < 4) {
            for (File[] j : small) copyFile(j[0], j[1], host);
            return;
        }
        final AtomicInteger next = new AtomicInteger();
        final AtomicReference<Throwable> fail = new AtomicReference<>();
        final int n = Math.min(4, Math.max(2, Runtime.getRuntime().availableProcessors() / 2));
        final CountDownLatch done = new CountDownLatch(n);
        for (int k = 0; k < n; k++) {
            Thread w = new Thread(() -> {
                try {
                    int i;
                    while (fail.get() == null && (i = next.getAndIncrement()) < small.size()) {
                        File[] j = small.get(i);
                        copyFile(j[0], j[1], host);
                    }
                } catch (Throwable ex) {
                    fail.compareAndSet(null, ex);
                } finally {
                    done.countDown();
                }
            }, "copy-" + k);
            w.start();
        }
        try {
            done.await();
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            fail.compareAndSet(null, ie);
        }
        Throwable f = fail.get();
        if (f instanceof IOException) throw (IOException) f;
        if (f instanceof RuntimeException) throw (RuntimeException) f;
        if (f != null) throw new IOException(String.valueOf(f.getMessage()));
    }

    private static void plan(File src, File dst, List<File[]> jobs, int depth, Host host) throws IOException {
        if (host.cancelled()) throw new Cancelled();
        if (depth > MAX_DEPTH) throw new IOException(src.getName());
        if (src.isDirectory()) {
            if (!dst.exists() && !dst.mkdirs()) throw new Failed(Failed.MKDIR, dst.getName());
            File[] kids = src.listFiles();
            if (kids != null) for (File k : kids) plan(k, new File(dst, k.getName()), jobs, depth + 1, host);
        } else {
            jobs.add(new File[]{src, dst});
        }
    }

    private static void copyFile(File src, File dst, Host host) throws IOException {
        if (host.cancelled()) throw new Cancelled();
        host.name(src.getName());
        if (!dst.createNewFile()) throw new Failed(Failed.EXISTS, dst.getName());
        try (FileChannel in = new FileInputStream(src).getChannel();
             FileChannel out = new FileOutputStream(dst).getChannel()) {
            long size = in.size();
            long pos = 0;
            while (pos < size) {
                if (host.cancelled()) throw new Cancelled();
                long want = Math.min(CHUNK, size - pos);
                long w = in.transferTo(pos, want, out);
                if (w <= 0) {
                    if (pos >= in.size()) break;
                    w = pump(in, out, pos, want);
                    if (w <= 0) throw new IOException(src.getName());
                }
                pos += w;
                host.bytes(w);
            }
            if (pos != Math.min(size, in.size()) || out.size() != pos) throw new Failed(Failed.VERIFY, src.getName());
        }
        dst.setLastModified(src.lastModified());
    }

    private static long pump(FileChannel in, FileChannel out, long pos, long want) throws IOException {
        ByteBuffer buf = ByteBuffer.allocate((int) Math.min(want, 1 << 16));
        int r = in.read(buf, pos);
        if (r <= 0) return 0;
        buf.flip();
        while (buf.hasRemaining()) out.write(buf);
        return r;
    }

    static int paste(List<File> src, File dest, boolean cut, Host host, Listener cb) throws IOException {
        long sum = 0;
        if (!cut) for (File f : src) sum += treeBytes(f, null, new int[]{WALK_BUDGET});
        host.begin(sum);
        int ok = 0;
        for (File f : src) {
            if (host.cancelled()) throw new Cancelled();
            if (!f.exists()) continue;
            if (f.isDirectory() && isInside(dest, f)) throw new Failed(Failed.INTO_SELF, f.getName());
            if (cut && dest.equals(f.getParentFile())) continue;
            File target = unique(dest, f.getName());
            cb.target(target);
            if (cut) {
                if (!host.rename(f, target)) {
                    host.begin(treeBytes(f, null, new int[]{WALK_BUDGET}));
                    copyNew(f, target, host);
                    if (!sameTree(f, target)) {
                        host.erase(target);
                        throw new Failed(Failed.VERIFY, f.getName());
                    }
                    host.erase(f);
                }
                cb.moved(f, target);
            } else {
                copyNew(f, target, host);
                cb.copied(target);
            }
            ok++;
        }
        return ok;
    }

    static File importStream(InputStream in, File dest, String name, Host host) throws IOException {
        File t = reserve(dest, name);
        boolean ok = false;
        try {
            host.name(t.getName());
            try (OutputStream out = new FileOutputStream(t)) {
                byte[] buf = new byte[64 * 1024];
                int r;
                while ((r = in.read(buf)) != -1) {
                    if (host.cancelled()) throw new Cancelled();
                    out.write(buf, 0, r);
                }
            }
            ok = true;
        } finally {
            if (!ok) t.delete();
        }
        return t;
    }
}
