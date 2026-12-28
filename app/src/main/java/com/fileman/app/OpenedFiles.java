package com.fileman.app;

import android.app.Activity;
import android.content.Context;
import android.text.TextUtils;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

final class OpenedFiles {
    private static final String KEY = "opened_files";
    private static final String PINS = "pinned_files";
    private static final int MAX = 15;

    private OpenedFiles() {
    }

    static void add(Context c, String path) {
        if (path == null || path.contains("\n")) return;
        File f = new File(path);
        if (!f.isFile()) return;
        try {
            String full = f.getCanonicalPath();
            String own = new File(c.getApplicationInfo().dataDir).getCanonicalPath() + File.separator;
            if (full.startsWith(own) || full.startsWith(c.getCacheDir().getCanonicalPath() + File.separator)) return;
        } catch (Exception e) {
            return;
        }
        List<String> all = read(c, KEY);
        all.remove(path);
        all.add(0, path);
        while (all.size() > MAX) all.remove(all.size() - 1);
        write(c, KEY, all);
    }

    private static List<String> read(Context c, String key) {
        List<String> out = new ArrayList<>();
        for (String p : Store.strPref(c, key, "").split("\n")) if (!p.isEmpty()) out.add(p);
        return out;
    }

    private static void write(Context c, String key, List<String> paths) {
        Store.setStrPref(c, key, TextUtils.join("\n", paths));
    }

    static List<File> list(Context c) {
        List<String> all = read(c, PINS);
        for (String p : read(c, KEY)) if (!all.contains(p)) all.add(p);
        List<File> out = new ArrayList<>();
        for (String p : all) {
            File f = new File(p);
            if (f.isFile()) out.add(f);
        }
        return out;
    }

    static void clear(Context c) {
        write(c, KEY, new ArrayList<>());
    }

    private static void togglePin(Context c, String path) {
        List<String> pins = read(c, PINS);
        if (!pins.remove(path)) pins.add(0, path);
        write(c, PINS, pins);
    }

    static void show(Activity a, Runnable onChange) {
        List<String> pins = read(a, PINS);
        ActionSheet.Builder b = ActionSheet.with(a).title(a.getString(R.string.opened_title));
        for (final File f : list(a)) {
            String ext = Cats.extOf(f.getName());
            boolean pinned = pins.contains(f.getPath());
            b.row(new ActionSheet.Row(Cats.iconForExt(ext, Cats.typeOfExt(ext)), f.getName())
                    .onClick(() -> Opener.open(a, f))
                    .action(R.drawable.ic_pin, pinned, a.getString(pinned ? R.string.opened_unpin : R.string.opened_pin), () -> {
                        togglePin(a, f.getPath());
                        if (onChange != null) onChange.run();
                        show(a, onChange);
                    }));
        }
        b.section((CharSequence) null);
        b.row(R.drawable.ic_delete, a.getString(R.string.opened_clear), () -> {
            clear(a);
            if (onChange != null) onChange.run();
        });
        b.show();
    }
}
