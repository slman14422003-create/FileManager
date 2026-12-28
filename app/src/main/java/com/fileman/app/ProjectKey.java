package com.fileman.app;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class ProjectKey {
    private static final Pattern GITHUB = Pattern.compile("^.+?-create-(.+)-[0-9a-f]{7,40}$");
    private static final Pattern EXT = Pattern.compile("\\.(tar\\.(gz|xz|bz2)|zip|rar|7z|tar|gz|xz|bz2|tgz|apk)$");
    private static final Pattern COPY = Pattern.compile("\\(\\s*\\d+\\s*\\)|\\s-\\scopy|نسخة");
    private static final Pattern VERSION = Pattern.compile("v?\\d+([.]\\d+)*[a-z]?");
    private static final Pattern HASH = Pattern.compile("(?=.*\\d)[0-9a-f]{6,40}");
    private static final Set<String> NOISE = new HashSet<>(Arrays.asList("fixed", "fix", "main", "master", "final",
            "new", "updated", "update", "updates", "audited", "release", "debug", "signed", "unsigned", "copy", "latest"));

    private ProjectKey() {
    }

    static String of(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        n = EXT.matcher(n).replaceFirst("");
        n = COPY.matcher(n).replaceAll(" ").trim();
        Matcher m = GITHUB.matcher(n);
        if (m.matches()) n = m.group(1);
        StringBuilder key = new StringBuilder();
        for (String t : n.split("[\\s_\\-]+")) {
            if (t.isEmpty() || NOISE.contains(t) || VERSION.matcher(t).matches() || HASH.matcher(t).matches()) continue;
            key.append(t.replace(".", ""));
        }
        String k = key.toString();
        if (k.length() < 3 || SmartPlan.isGeneric(k)) return null;
        return k;
    }
}
