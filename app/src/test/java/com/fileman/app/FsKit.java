package com.fileman.app;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

final class FsKit {
    private FsKit() {
    }

    static File write(File dir, String name, String text) throws IOException {
        return write(dir, name, text.getBytes(StandardCharsets.UTF_8));
    }

    static File write(File dir, String name, byte[] data) throws IOException {
        File f = new File(dir, name);
        File p = f.getParentFile();
        if (!p.isDirectory() && !p.mkdirs()) throw new IOException("mkdirs " + p);
        try (FileOutputStream o = new FileOutputStream(f)) {
            o.write(data);
        }
        return f;
    }

    static String read(File f) throws IOException {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        try (InputStream in = new FileInputStream(f)) {
            byte[] b = new byte[8192];
            int n;
            while ((n = in.read(b)) != -1) bo.write(b, 0, n);
        }
        return new String(bo.toByteArray(), StandardCharsets.UTF_8);
    }

    static File zip(File out, String... pairs) throws IOException {
        try (ZipOutputStream z = new ZipOutputStream(new FileOutputStream(out))) {
            for (int i = 0; i < pairs.length; i += 2) {
                z.putNextEntry(new ZipEntry(pairs[i]));
                if (!pairs[i].endsWith("/")) z.write(pairs[i + 1].getBytes(StandardCharsets.UTF_8));
                z.closeEntry();
            }
        }
        return out;
    }

    static byte[] bytes(int n, int seed) {
        byte[] b = new byte[n];
        long x = seed * 2654435761L + 1;
        for (int i = 0; i < n; i++) {
            x = x * 6364136223846793005L + 1442695040888963407L;
            b[i] = (byte) (x >>> 33);
        }
        return b;
    }

    static String[] names(File dir) {
        String[] l = dir.list();
        if (l == null) return new String[0];
        java.util.Arrays.sort(l);
        return l;
    }

    static boolean symlink(File link, File target) {
        try {
            java.nio.file.Files.createSymbolicLink(link.toPath(), target.toPath());
            return true;
        } catch (Exception | LinkageError e) {
            return false;
        }
    }
}
