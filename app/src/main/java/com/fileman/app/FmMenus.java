package com.fileman.app;

import android.content.Intent;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import java.io.File;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.List;

final class FmMenus {
    private final FileManagerActivity a;

    FmMenus(FileManagerActivity a) {
        this.a = a;
    }

    void overflowMenu(View anchor) {
        GlassMenu.with(a)
                .row(R.drawable.ic_refresh, a.getString(R.string.refresh), a::refresh)
                .row(R.drawable.ic_add, a.getString(R.string.fm_new), this::newMenu)
                .row(R.drawable.ic_check_circle, a.getString(R.string.fm_select_all), a.selection::selectAll)
                .row(R.drawable.ic_chart, a.getString(R.string.home_analysis),
                        () -> a.startActivity(new Intent(a, StorageActivity.class)))
                .show(anchor);
    }
    void sortMenu() {
        int[] names = {R.string.fm_sort_name, R.string.fm_sort_date, R.string.fm_sort_size, R.string.fm_sort_type};
        int[] icons = {R.drawable.ic_sort, R.drawable.ic_clock, R.drawable.ic_chart, R.drawable.ic_file};
        ActionSheet.Builder b = ActionSheet.with(a).title(a.getString(R.string.fm_sort))
                .section(R.string.as_sort_by);
        for (int i = 0; i < names.length; i++) {
            final int which = i;
            b.row(new ActionSheet.Row(icons[i], a.getString(names[i])).checked(i == a.sortMode).onClick(() -> {
                a.sortMode = which;
                a.applySort();
            }));
        }
        b.section(R.string.as_order);
        b.segment(new CharSequence[]{a.getString(R.string.as_asc), a.getString(R.string.as_desc)}, a.sortDesc ? 1 : 0, i -> {
            a.sortDesc = i == 1;
            a.applySort();
        });
        b.section(R.string.as_view);
        b.row(new ActionSheet.Row(R.drawable.ic_eye, a.getString(R.string.fm_show_hidden)).toggle(a.showHidden, on -> {
            a.showHidden = on;
            a.saveSort();
        }));
        b.show();
    }
    void newMenu() {
        ActionSheet.with(a).title(a.getString(R.string.fm_new))
                .row(R.drawable.ic_folder, a.getString(R.string.fm_new_folder), () -> {
                    if (a.mode != FileManagerActivity.M_DIR) a.toast(R.string.fm_open_folder_first);
                    else newItemDialog(true);
                })
                .row(R.drawable.ic_file_text, a.getString(R.string.fm_new_file), () -> {
                    if (a.mode != FileManagerActivity.M_DIR) a.toast(R.string.fm_open_folder_first);
                    else newItemDialog(false);
                })
                .row(R.drawable.ic_download, a.getString(R.string.fm_import_files), () -> {
                    if (a.mode != FileManagerActivity.M_DIR) a.toast(R.string.fm_open_folder_first);
                    else a.importLauncher.launch("*/*");
                })
                .show();
    }
    void newItemDialog(final boolean folder) {
        LinearLayout box = Ui.box(a);
        final EditText name = Ui.edit(a, a.getString(R.string.fm_name_hint), null);
        box.addView(name);
        new Dlg(a)
                .setTitle(folder ? R.string.fm_new_folder : R.string.fm_new_file)
                .setView(box)
                .validate(() -> {
                    String n = name.getText().toString().trim();
                    if (!FileManagerActivity.validName(n)) return R.string.fm_bad_name;
                    return new File(a.cur, n).exists() ? R.string.fm_exists : 0;
                })
                .setPositiveButton(R.string.create, (d, w) -> {
                    String n = name.getText().toString().trim();
                    if (!FileManagerActivity.validName(n)) {
                        a.toast(R.string.fm_bad_name);
                        return;
                    }
                    File t = new File(a.cur, n);
                    if (t.exists()) {
                        a.toast(R.string.fm_exists);
                        return;
                    }
                    final File dir = a.cur;
                    a.io.execute(() -> {
                        boolean made;
                        try {
                            made = folder ? t.mkdirs() : t.createNewFile();
                        } catch (IOException ex) {
                            made = false;
                        }
                        final boolean ok = made;
                        final FileManagerActivity.Entry ne = ok ? new FileManagerActivity.Entry(t) : null;
                        if (ok) a.rescan(new String[]{t.getAbsolutePath()});
                        a.post(() -> {
                            if (!ok) {
                                a.toast(R.string.fm_create_failed);
                                return;
                            }
                            if (a.mode == FileManagerActivity.M_DIR && dir != null && dir.equals(a.cur)) {
                                a.rows.flagNew(t.getAbsolutePath());
                                Map<String, FileManagerActivity.Entry> upd = new LinkedHashMap<>();
                                upd.put(t.getAbsolutePath(), ne);
                                a.applyDelta(upd);
                            } else {
                                a.refresh(true);
                            }
                            if (!folder && !a.isFinishing() && !a.isDestroyed()) Opener.open(a, t, true, true);
                        });
                    });
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }
    void moreMenu() {
        if (a.selection.selectedFiles().isEmpty()) return;
        SelectionSheet.show(a, new SelectionSheet.Host() {
            @Override
            public List<File> files() {
                return a.selection.selectedFiles();
            }

            @Override
            public void onShare() {
                a.share(a.selection.selectedFiles());
            }

            @Override
            public void onCopy() {
                a.paste.toClipboard(false);
            }

            @Override
            public void onMove() {
                a.paste.toClipboard(true);
            }

            @Override
            public void onDelete() {
                a.deletes.deleteSelected();
            }

            @Override
            public void onSelectAll() {
                a.selection.selectAll();
            }

            @Override
            public void onMore() {
                moreActions();
            }
        });
    }
    void moreActions() {
        final List<File> files = a.selection.selectedFiles();
        if (files.isEmpty()) return;
        final boolean single = files.size() == 1;
        final File one = files.get(0);
        final boolean isFile = single && !one.isDirectory();
        final boolean isZip = isFile && Arc.browsable(one.getName());
        final boolean anyFile = hasFile(files);
        final boolean allFav = a.favs().containsAll(FileManagerActivity.paths(files));
        final boolean allPinned = Store.pins(a).containsAll(FileManagerActivity.paths(files));

        ActionSheet.Builder b = ActionSheet.with(a)
                .title(single ? one.getName() : a.getString(R.string.fm_selected_n, files.size()));
        if (single) {
            b.subtitle(one.isDirectory() ? Fmt.date(one.lastModified())
                    : Fmt.size(one.length()) + "  \u00B7  " + Fmt.date(one.lastModified()));
        }

        if (isFile || single) {
            b.section(R.string.as_open_edit);
            if (isFile) b.row(R.drawable.ic_open, a.getString(R.string.fm_open_with), () -> a.openExternal(one, true));
            if (isFile && isOfficeEditable(one)) {
                b.row(R.drawable.ic_edit, a.getString(R.string.de_edit), () -> DocEditActivity.open(a, one));
            }
            if (single) b.row(R.drawable.ic_rename, a.getString(R.string.fm_rename), () -> a.renameDialog(one));
            if (isFile && PdfConvert.canConvert(Cats.extOf(one.getName()))) {
                b.row(R.drawable.ic_pdf_out, a.getString(R.string.pdf_convert), () -> PdfConvert.file(a, one, null));
            }
        }

        b.section(R.string.as_organize);
        b.row(R.drawable.ic_archive, a.getString(R.string.fm_compress), () -> a.archive.compress(files));
        if (isZip) {
            b.row(R.drawable.ic_extract, a.getString(R.string.fm_extract_here), () -> a.archive.extract(one, false));
            b.row(R.drawable.ic_extract_folder, a.getString(R.string.fm_extract_folder), () -> a.archive.extract(one, true));
        }
        b.row(R.drawable.ic_pin, a.getString(allPinned ? R.string.fm_unpin : R.string.fm_pin),
                () -> a.togglePin(files, allPinned));
        b.row(R.drawable.ic_star, a.getString(allFav ? R.string.fm_unfavorite : R.string.fm_favorite),
                () -> a.toggleFav(files, allFav));
        if (anyFile) b.row(R.drawable.ic_share, a.getString(R.string.share), () -> a.share(files));
        b.row(R.drawable.ic_info, a.getString(R.string.fm_details), () -> a.details.showDetails(files));
        if (single) b.row(R.drawable.ic_link, a.getString(R.string.fm_copy_path), () -> a.copyText(one.getAbsolutePath()));
        if (anyFile && Store.vaultBtn(a)) {
            b.row(R.drawable.ic_lock, a.getString(R.string.v_menu_protect), () -> VaultActivity.protect(a, files, () -> {
                a.selection.clearSelection();
                a.refresh();
            }));
        }

        b.section((CharSequence) null);
        b.row(new ActionSheet.Row(R.drawable.ic_shred, a.getString(R.string.sd_menu)).danger()
                .onClick(a.deletes::secureDeleteSelected));
        b.show();
    }
    static boolean isOfficeEditable(File f) {
        String e = Cats.extOf(f.getName());
        return e.equals("docx") || e.equals("xlsx");
    }
    static boolean hasFile(List<File> files) {
        for (File f : files) if (f.isFile()) return true;
        return false;
    }
}
