package com.fileman.app;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

final class FmDelete {
    private final FileManagerActivity a;

    FmDelete(FileManagerActivity a) {
        this.a = a;
    }

    void deleteSelected() {
        final List<File> files = a.selection.selectedFiles();
        if (files.isEmpty()) return;
        String msg = files.size() == 1
                ? a.getString(R.string.delete_msg_local, files.get(0).getName())
                : a.getResources().getQuantityString(R.plurals.delete_msg_local_n, (int) (files.size()), files.size());
        new Dlg(a).setTitle(R.string.delete_title).setMessage(msg)
                .setPositiveButton(R.string.delete, (d, w) -> {
                    dropShown(files);
                    deleteToBin(files);
                })
                .setNeutralButton(R.string.bin_erase, (d, w) -> {
                    dropShown(files);
                    deleteFast(files);
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void dropShown(List<File> files) {
        a.selected.clear();
        Assistant.log(a, "delete", files.size(), "");
        final Set<String> gone = new java.util.HashSet<>(FileManagerActivity.paths(files));
        for (java.util.Iterator<FileManagerActivity.Entry> it = a.shown.iterator(); it.hasNext(); ) {
            if (gone.contains(it.next().f.getAbsolutePath())) it.remove();
        }
        a.rows.updateEmptyView();
        a.updateChrome();
    }

    private void deleteToBin(final List<File> files) {
        a.io.execute(() -> {
            final List<Trash.Entry> moved = new ArrayList<>();
            final List<File> stuck = new ArrayList<>();
            final List<String> removed = new ArrayList<>();
            for (File f : files) {
                Trash.Entry e = Bin.move(a, f);
                if (e == null) stuck.add(f);
                else {
                    moved.add(e);
                    removed.add(f.getAbsolutePath());
                }
            }
            a.rescan(removed.toArray(new String[0]));
            a.post(() -> {
                a.scheduleTip(4000);
                Fx.done(a.rv);
                if (!stuck.isEmpty()) {
                    a.refresh(true);
                    new Dlg(a).setTitle(R.string.delete_title)
                            .setMessage(a.getString(R.string.bin_stuck, stuck.size()))
                            .setPositiveButton(R.string.bin_erase, (d, w) -> {
                                dropShown(stuck);
                                deleteFast(stuck);
                            })
                            .setNegativeButton(R.string.cancel, null)
                            .show();
                }
                if (moved.isEmpty()) return;
                a.undoBar.show(a.getString(R.string.bin_moved, moved.size()), () -> undoBin(moved), () -> forgetMarks(removed));
            });
        });
    }

    private void undoBin(final List<Trash.Entry> moved) {
        a.io.execute(() -> {
            List<String> ps = new ArrayList<>();
            for (Trash.Entry e : moved) {
                File back = Trash.restore(e);
                if (back == null) continue;
                ps.add(back.getAbsolutePath());
                a.touched.add(back.getAbsolutePath());
            }
            a.rescan(ps.toArray(new String[0]));
            a.post(() -> {
                Fx.done(a.rv);
                a.settleList();
            });
        });
    }

    void secureDeleteSelected() {
        final List<File> files = a.selection.selectedFiles();
        if (files.isEmpty()) return;
        final Set<String> gone = new java.util.HashSet<>(FileManagerActivity.paths(files));
        SecureDeleteSheet.show(a, files, a.io, r -> {
            if (a.isFinishing() || a.isDestroyed()) return;
            a.selected.clear();
            Assistant.log(a, "secure_delete", files.size(), "");
            for (java.util.Iterator<FileManagerActivity.Entry> it = a.shown.iterator(); it.hasNext(); ) {
                FileManagerActivity.Entry e = it.next();
                if (gone.contains(e.f.getAbsolutePath()) && !Wipe.exists(e.f)) it.remove();
            }
            a.rows.updateEmptyView();
            a.updateChrome();
            List<String> erased = new ArrayList<>();
            for (File f : files) if (!Wipe.exists(f)) erased.add(f.getAbsolutePath());
            forgetMarks(erased);
            a.io.execute(() -> a.rescan(gone.toArray(new String[0])));
            a.refresh(true);
        });
    }

    private void deleteFast(final List<File> files) {
        a.io.execute(() -> {
            final Wipe.Stash st = Wipe.stash(a, files);
            Wipe.Result r = null;
            if (!st.direct.isEmpty()) r = Wipe.delete(new ArrayList<>(st.direct), new java.util.concurrent.atomic.AtomicBoolean(), null);
            List<String> removed = new ArrayList<>();
            for (File f : files) removed.add(f.getAbsolutePath());
            a.rescan(removed.toArray(new String[0]));
            final Wipe.Result res = r;
            a.post(() -> {
                a.scheduleTip(4000);
                Fx.done(a.rv);
                if (res != null && !res.failed.isEmpty()) {
                    a.info(a.getString(R.string.error), a.getResources().getQuantityString(R.plurals.fm_del_failed_n, (int) (res.failed.size()), res.failed.size())
                            + "\n" + android.text.TextUtils.join("\n", res.failed.subList(0, Math.min(8, res.failed.size()))));
                    a.refresh(true);
                }
                if (st.hidden.isEmpty()) return;
                a.undoBar.show(a.getResources().getQuantityString(R.plurals.fm_deleted_n, (int) (st.hidden.size()), st.hidden.size()), () -> undoDelete(st),
                        () -> commitDelete(st, removed));
            });
        });
    }

    private void undoDelete(final Wipe.Stash st) {
        a.io.execute(() -> {
            final List<File> back = TrashBin.restore(a, st);
            List<String> ps = new ArrayList<>();
            for (File f : back) {
                ps.add(f.getAbsolutePath());
                a.touched.add(f.getAbsolutePath());
            }
            a.rescan(ps.toArray(new String[0]));
            a.post(() -> {
                Fx.done(a.rv);
                a.settleList();
            });
        });
    }

    private void commitDelete(Wipe.Stash st, List<String> removed) {
        forgetMarks(removed);
        TrashBin.purge(a, st, null);
    }

    private static boolean under(String path, java.util.Collection<String> roots) {
        for (String r : roots) if (path.equals(r) || path.startsWith(r + "/")) return true;
        return false;
    }

    private void forgetMarks(List<String> removed) {
        Set<String> fv = a.favs();
        if (fv.removeIf(p -> under(p, removed))) Store.setFavorites(a, fv);
        Set<String> pv = Store.pins(a);
        if (pv.removeIf(p -> under(p, removed))) {
            Store.setPins(a, pv);
            a.pinCache = null;
        }
        a.favCache = null;
    }
}
