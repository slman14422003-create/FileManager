package com.fileman.app;

import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import java.io.File;
import java.util.List;
import java.util.Locale;

final class FmArchive {
    private final FileManagerActivity a;

    FmArchive(FileManagerActivity a) {
        this.a = a;
    }

    void compress(final List<File> files) {
        String def = files.size() == 1 ? FileOps.stripExt(files.get(0).getName()) : a.getString(R.string.fm_archive_name);
        LinearLayout box = Ui.box(a);
        final EditText name = Ui.edit(a, a.getString(R.string.fm_name_hint), def + ".zip");
        box.addView(name);
        final CheckBox fast = Ui.check(a, R.string.fm_zip_fast, false);
        box.addView(fast);
        new Dlg(a).setTitle(R.string.fm_compress).setView(box)
                .validate(() -> FileManagerActivity.validName(name.getText().toString().trim()) ? 0 : R.string.fm_bad_name)
                .setPositiveButton(R.string.create, (d, w) -> {
                    String n = name.getText().toString().trim();
                    if (!FileManagerActivity.validName(n)) {
                        a.toast(R.string.fm_bad_name);
                        return;
                    }
                    if (!n.toLowerCase(Locale.ROOT).endsWith(".zip")) n = n + ".zip";
                    File parent = files.get(0).getParentFile();
                    if (parent == null) parent = a.cur;
                    doCompress(files, FileOps.unique(parent, n), fast.isChecked());
                })
                .setNegativeButton(R.string.cancel, null).show();
    }

    private void doCompress(final List<File> files, final File out, final boolean fast) {
        a.selected.clear();
        a.tasks.runTask(a.getString(R.string.fm_compressing), () -> {
            ArchiveOps.compress(files, out, fast, a.tasks.archiveHost());
            return a.getString(R.string.fm_created_name, out.getName());
        });
    }

    void extract(final File zip, final boolean intoFolder) {
        Assistant.log(a, "extract", 1, zip.getName());
        a.selected.clear();
        File parent = SaveTarget.extractBase(a, zip);
        if (parent == null) parent = a.cur;
        final File dest = intoFolder ? FileOps.unique(parent, FileOps.archiveBase(zip.getName())) : parent;
        a.tasks.runTask(a.getString(R.string.fm_extracting), () -> {
            int n = ArchiveOps.extract(zip, dest, a.tasks.archiveHost());
            return a.getResources().getQuantityString(R.plurals.fm_extracted_n, n, n);
        });
    }
}
