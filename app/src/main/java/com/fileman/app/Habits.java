package com.fileman.app;

import android.content.Context;
import android.os.Environment;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

final class Habits {
    private static final String PREF = "habit_rules";
    private static final int MAX = 200;

    static final class Rule {
        final String match;
        final String dir;
        final int count;

        Rule(String match, String dir, int count) {
            this.match = match;
            this.dir = dir;
            this.count = count;
        }

        boolean byName() {
            return match.startsWith("n:");
        }

        String subject() {
            return match.substring(2);
        }
    }

    private Habits() {
    }

    static synchronized List<Rule> rules(Context c) {
        List<Rule> out = new ArrayList<>();
        for (String line : Store.strPref(c, PREF, "").split("\n")) {
            String[] p = line.split("\t");
            if (p.length != 3) continue;
            try {
                out.add(new Rule(p[0], p[1], Integer.parseInt(p[2])));
            } catch (NumberFormatException ignored) {
            }
        }
        return out;
    }

    private static void save(Context c, List<Rule> rules) {
        StringBuilder b = new StringBuilder();
        for (Rule r : rules) b.append(r.match).append('\t').append(r.dir).append('\t').append(r.count).append('\n');
        Store.setStrPref(c, PREF, b.toString());
    }

    static synchronized void learn(Context c, File from, File to) {
        if (!Assistant.enabled(c) || to.isDirectory()) return;
        File source = from.getParentFile(), dest = to.getParentFile();
        if (source == null || dest == null || source.equals(dest)) return;
        String downloads = SmartPlan.downloads().getAbsolutePath();
        String src = source.getAbsolutePath(), dir = dest.getAbsolutePath();
        String storage = Environment.getExternalStorageDirectory().getAbsolutePath();
        if (!(src.equals(downloads) || src.startsWith(downloads + "/")) || !dir.startsWith(storage)
                || dir.equals(downloads) || dir.indexOf('\t') >= 0 || dir.indexOf('\n') >= 0
                || dest.getName().startsWith(".")) return;
        List<Rule> all = rules(c);
        String key = ProjectKey.of(from.getName());
        if (key != null) bump(all, "n:" + key, dir);
        String ext = Cats.extOf(from.getName());
        if (!ext.isEmpty()) bump(all, "e:" + ext, dir);
        while (all.size() > MAX) all.remove(all.size() - 1);
        save(c, all);
    }

    private static void bump(List<Rule> all, String match, String dir) {
        int count = 0;
        for (int i = all.size() - 1; i >= 0; i--) {
            Rule r = all.get(i);
            if (r.match.equals(match) && r.dir.equals(dir)) {
                count = r.count;
                all.remove(i);
            }
        }
        all.add(0, new Rule(match, dir, count + 1));
    }

    static List<Rule> active(Context c) {
        List<Rule> all = rules(c), out = new ArrayList<>();
        for (Rule r : all) {
            if (r.byName()) {
                if (r.count >= 2) out.add(r);
                continue;
            }
            int total = 0;
            for (Rule o : all) if (o.match.equals(r.match)) total += o.count;
            if (r.count >= 3 && r.count * 10 >= total * 7) out.add(r);
        }
        return out;
    }

    static File destination(List<Rule> active, String name) {
        String key = ProjectKey.of(name);
        String byName = key == null ? null : "n:" + key;
        String byExt = "e:" + Cats.extOf(name);
        Rule best = null;
        for (Rule r : active) {
            boolean hit = r.match.equals(byName) || (best == null && r.match.equals(byExt));
            if (!hit || !new File(r.dir).isDirectory()) continue;
            if (best == null || (r.byName() && (!best.byName() || r.count > best.count))) best = r;
        }
        return best == null ? null : new File(best.dir);
    }

    static synchronized void forget(Context c, Rule rule) {
        List<Rule> all = rules(c);
        for (int i = all.size() - 1; i >= 0; i--) {
            Rule r = all.get(i);
            if (r.match.equals(rule.match) && r.dir.equals(rule.dir)) all.remove(i);
        }
        save(c, all);
    }
}
