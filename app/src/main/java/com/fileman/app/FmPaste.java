package com.fileman.app;

import android.view.View;
import android.widget.TextView;
import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

final class FmPaste {
    private final FileManagerActivity a;

    FmPaste(FileManagerActivity a) {
        this.a = a;
    }

    private final List<File> clip = new ArrayList<>();
    private boolean clipCut = false;
    private TextView pasteText;
    private View pasteBar;

    void init() {
        pasteText = a.findViewById(R.id.pasteText);
        pasteBar = a.findViewById(R.id.pasteBar);
        a.findViewById(R.id.pasteGo).setOnClickListener(v -> paste());
        a.findViewById(R.id.pasteCancel).setOnClickListener(v -> {
            clip.clear();
            updatePasteBar();
        });
    }

    void toClipboard(boolean cut) {
        List<File> files = a.selection.selectedFiles();
        if (files.isEmpty()) return;
        clip.clear();
        clip.addAll(files);
        clipCut = cut;
        a.selected.clear();
        a.updateChrome();
        a.toast(R.string.fm_clip_hint);
    }

    void updatePasteBar() {
        boolean show = !clip.isEmpty() && a.selected.isEmpty();
        pasteBar.setVisibility(show ? View.VISIBLE : View.GONE);
        if (show) {
            pasteText.setText(a.getResources().getQuantityString(clipCut ? R.plurals.fm_clip_cut_n : R.plurals.fm_clip_copy_n, clip.size(), clip.size()));
            a.findViewById(R.id.pasteGo).setEnabled(a.mode == FileManagerActivity.M_DIR);
        }
    }

    void paste() {
        if (clip.isEmpty() || a.mode != FileManagerActivity.M_DIR) return;
        final File dest = a.cur;
        if (!dest.canWrite()) {
            a.toast(R.string.fm_usb_ro);
            return;
        }
        final boolean cut = clipCut;
        final List<File> src = new ArrayList<>(clip);
        clip.clear();
        updatePasteBar();
        final String[] firstTarget = new String[1];
        a.tasks.runTask(a.getString(cut ? R.string.fm_moving : R.string.fm_copying), () -> {
            final FileOps.Listener marks = new FileOps.Listener() {
                @Override
                public void target(File target) {
                    a.touched.add(target.getAbsolutePath());
                    if (firstTarget[0] == null) firstTarget[0] = target.getAbsolutePath();
                }

                @Override
                public void moved(File f, File target) {
                    moveMarks(f, target);
                    Habits.learn(a, f, target);
                    a.touched.add(f.getAbsolutePath());
                    a.rescan(new String[]{f.getAbsolutePath(), target.getAbsolutePath()});
                }

                @Override
                public void copied(File target) {
                    a.rescan(new String[]{target.getAbsolutePath()});
                }
            };
            int ok;
            try {
                ok = FileOps.paste(src, dest, cut, a.tasks.fileHost(), marks);
            } catch (java.io.IOException | RuntimeException e) {
                a.post(() -> restoreClip(src, cut));
                throw e;
            }
            if (firstTarget[0] != null) a.rows.flagNew(firstTarget[0]);
            return a.getString(R.string.fm_done_n, ok);
        });
    }

    private void restoreClip(List<File> src, boolean cut) {
        if (!clip.isEmpty()) return;
        for (File f : src) if (f.exists()) clip.add(f);
        clipCut = cut;
        updatePasteBar();
    }

    void moveMarks(File from, File to) {
        String oldPath = from.getAbsolutePath();
        String b = to.getAbsolutePath();
        Set<String> fv = a.favs();
        Set<String> nf = new java.util.LinkedHashSet<>();
        boolean fc = false;
        for (String x : fv) {
            if (x.equals(oldPath) || x.startsWith(oldPath + "/")) {
                nf.add(b + x.substring(oldPath.length()));
                fc = true;
            } else nf.add(x);
        }
        if (fc) {
            Store.setFavorites(a, nf);
            a.favCache = null;
        }
        Set<String> pv = Store.pins(a);
        Set<String> np = new java.util.LinkedHashSet<>();
        boolean pc = false;
        for (String x : pv) {
            if (x.equals(oldPath) || x.startsWith(oldPath + "/")) {
                np.add(b + x.substring(oldPath.length()));
                pc = true;
            } else np.add(x);
        }
        if (pc) {
            Store.setPins(a, np);
            a.pinCache = null;
        }
    }
}
