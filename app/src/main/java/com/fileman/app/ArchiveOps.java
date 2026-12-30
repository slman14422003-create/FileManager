package com.fileman.app;

import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

final class ArchiveOps {
    private ArchiveOps() {
    }

    interface Host {
        boolean cancelled();

        void name(String name);

        void percent(int pct);
    }

    static void compress(List<File> files, File out, boolean fast, final Host host) throws IOException {
        long sum = 1;
        for (File f : files) sum += FileOps.treeBytes(f, out, new int[]{FileOps.WALK_BUDGET});
        final long total = sum;
        final long[] done = {0};
        final int[] last = {-1};
        final ZipWriter.Sink sink = new ZipWriter.Sink() {
            @Override
            public void bytes(long n) {
                done[0] += n;
                int pct = (int) Math.min(99, done[0] * 100 / total);
                if (pct != last[0]) {
                    last[0] = pct;
                    host.percent(pct);
                }
            }

            @Override
            public boolean cancelled() {
                return host.cancelled();
            }
        };
        if (!out.createNewFile()) throw new FileOps.Failed(FileOps.Failed.EXISTS, out.getName());
        boolean ok = false;
        ZipWriter zw = null;
        try {
            zw = new ZipWriter(out, sink);
            zw.setLevel(fast ? 1 : java.util.zip.Deflater.DEFAULT_COMPRESSION);
            for (File f : files) addToZip(zw, f, f.getName(), out, host);
            zw.close();
            ok = true;
        } catch (ZipWriter.Cancelled c) {
            throw new FileOps.Cancelled();
        } finally {
            if (!ok) {
                if (zw != null) {
                    try {
                        zw.close();
                    } catch (IOException ignored) {
                    }
                }
                out.delete();
            }
        }
    }

    private static void addToZip(ZipWriter zw, File f, String entry, File outFile, Host host) throws IOException {
        if (host.cancelled()) throw new FileOps.Cancelled();
        if (f.equals(outFile)) return;
        if (FileOps.isLink(f)) return;
        if (f.isDirectory()) {
            zw.addDirectory(entry, f.lastModified());
            File[] kids = f.listFiles();
            if (kids != null) for (File k : kids) addToZip(zw, k, entry + "/" + k.getName(), outFile, host);
        } else if (f.canRead()) {
            host.name(f.getName());
            zw.addFile(entry, f);
        }
    }

    static int extract(File zip, final File dest, final Host host) throws IOException {
        if (!dest.exists() && !dest.mkdirs()) throw new FileOps.Failed(FileOps.Failed.MKDIR, dest.getName());
        final String root = dest.getCanonicalPath() + File.separator;
        final int[] count = {0};
        final long[] written = {0};
        final int[] lastPct = {-1};
        try (Arc arc = Arc.open(zip)) {
            long total = 0;
            for (Arc.Item it : arc.items) if (!it.dir && it.size > 0) total += it.size;
            final long fTotal = total;
            final long room = Math.max(0L, dest.getUsableSpace() - 64L * 1024 * 1024);
            if (total > room) throw new FileOps.Failed(FileOps.Failed.NO_SPACE, null, total, room);
            try {
                if (arc.isZip() && arc.items.size() > 1) {
                    count[0] = fastZip(arc, dest, room, fTotal, host);
                } else arc.walk(it -> true, (it, in) -> {
                    if (host.cancelled()) throw new FileOps.Cancelled();
                    if (count[0] > Arc.MAX_ENTRIES) throw new FileOps.Failed(FileOps.Failed.UNSAFE, it.name);
                    File out = new File(dest, it.name);
                    if (!out.getCanonicalPath().startsWith(root)) throw new FileOps.Failed(FileOps.Failed.UNSAFE, it.name);
                    File p = out.getParentFile();
                    if (p != null) p.mkdirs();
                    host.name(it.name);
                    final long base = written[0];
                    File made = FileOps.reserve(p == null ? dest : p, out.getName());
                    long t;
                    try {
                        t = Arc.copy(in, made, Math.max(0, room - base), new ZipWriter.Sink() {
                            long mine;

                            @Override
                            public void bytes(long n) {
                                mine += n;
                                if (fTotal > 0) {
                                    int pct = (int) Math.min(99, (base + mine) * 100 / fTotal);
                                    if (pct != lastPct[0]) {
                                        lastPct[0] = pct;
                                        host.percent(pct);
                                    }
                                }
                            }

                            @Override
                            public boolean cancelled() {
                                return host.cancelled();
                            }
                        });
                    } catch (IOException | RuntimeException e) {
                        made.delete();
                        throw e;
                    }
                    written[0] = base + t;
                    if (it.time > 0)
                        made.setLastModified(it.time);
                    count[0]++;
                });
            } catch (Arc.Unsupported u) {
                throw new FileOps.Failed(u.encrypted ? FileOps.Failed.ENCRYPTED : FileOps.Failed.UNSUPPORTED, zip.getName());
            } catch (ZipWriter.Cancelled c) {
                throw new FileOps.Cancelled();
            }
            for (Arc.Item di : arc.items) {
                if (!di.dir) continue;
                File d = new File(dest, di.name);
                if (d.getCanonicalPath().startsWith(root))
                    d.mkdirs();
            }
        }
        return count[0];
    }

    private static int fastZip(Arc arc, File dest, long room, final long total, final Host host) throws IOException {
        if (arc.items.size() > Arc.MAX_ENTRIES) throw new FileOps.Failed(FileOps.Failed.UNSAFE, arc.file.getName());
        final AtomicLong written = new AtomicLong();
        final int[] last = {-1};
        return FastExtract.zip(arc, dest, room, new FastExtract.Host() {
            @Override
            public boolean cancelled() {
                return host.cancelled();
            }

            @Override
            public void name(String name) {
                host.name(name);
            }

            @Override
            public void bytes(long n) {
                long d = written.addAndGet(n);
                if (total > 0) {
                    int pct = (int) Math.min(99, d * 100 / total);
                    if (pct != last[0]) {
                        last[0] = pct;
                        host.percent(pct);
                    }
                }
            }
        });
    }
}
