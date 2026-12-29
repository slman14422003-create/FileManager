package com.fileman.app;

import java.io.File;
import java.util.Enumeration;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

final class Rules {
    static final double SURE = 0.6;
    static final double RELATED = 0.4;
    private static final Pattern DIGITS = Pattern.compile("^[\\d\\s_\\-.()]+$");
    private static final Pattern GENERIC = Pattern.compile(
            "(?i)^(img|vid|pxl|dsc|dscn|dscf|mvimg|image|photo|picture|video|scan|scanned|download|document|doc|file|untitled|unnamed|"
                    + "whatsapp image|whatsapp video|whatsapp audio|whatsapp document|screenshot|screen shot|audio|recording|voice)"
                    + "[\\s_\\-.]*[\\d\\s_\\-.()atpm]*$");
    static final Pattern VERSIONED = Pattern.compile(
            "(?i)(\\(\\d+\\)|[ _.-]v\\d+|\\d+\\.\\d+\\.\\d+|[ _-](final|copy|new|old|updated|fixed)|نسخة|معدل)[^/]*\\.[a-z0-9]+$");
    private static final Pattern COPY = Pattern.compile("(?i).*(\\(\\d+\\)|[ _-]copy|نسخة)[^.]*(\\.[^.]+)?$");
    private static final String[] CHAT = {"whatsapp", "telegram", "messenger", "viber", "signal"};

    private Rules() {
    }

    static boolean isGeneric(String base) {
        return DIGITS.matcher(base).matches() || GENERIC.matcher(base).matches();
    }

    static boolean copyName(String name) {
        return COPY.matcher(name).matches();
    }

    static boolean isChat(String path) {
        String p = path.toLowerCase(java.util.Locale.ROOT);
        for (String k : CHAT) if (p.contains("/" + k) || p.contains("." + k) || p.contains("com." + k)) return true;
        return false;
    }

    static int rank(String path) {
        if (path.contains("/DCIM/")) return 0;
        if (isChat(path)) return 2;
        if (path.contains("/Download/")) return 3;
        return 1;
    }

    static boolean preselectCopy(File copy, File keep) {
        return rank(copy.getAbsolutePath()) >= 2
                || (copy.getParent() != null && copy.getParent().equals(keep.getParent()));
    }

    static int newestFirst(long codeA, long timeA, long codeB, long timeB) {
        return codeA != codeB ? Long.compare(codeB, codeA) : Long.compare(timeB, timeA);
    }

    static double similarity(Set<String> a, Set<String> b) {
        if (a == null || b == null || a.isEmpty() || b.isEmpty()) return -1;
        int both = 0;
        for (String s : a) if (b.contains(s)) both++;
        return both / (double) (a.size() + b.size() - both);
    }

    static boolean extracted(File zip, File folder) {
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
}
