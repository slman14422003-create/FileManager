package com.fileman.app;

import android.content.Intent;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;

public class SmartActivity extends BaseActivity {
    static final String EXTRA = "mode";
    static final String M_CLEAN = "clean", M_ORG = "organize", M_NAME = "rename", M_FIND = "find", M_GUARD = "guard", M_AUTO = "auto", M_VERSIONS = "versions", M_BIN = "bin";

    private final ExecutorService io = Bg.single("fm-bg");
    private final Handler ui = new Handler(Looper.getMainLooper());
    private volatile long gen = 0;
    private volatile boolean destroyed = false;

    private LinearLayout content;
    private View loading;
    private TextView titleView, subtitleView, status;
    private LinearLayout results;
    private EditText query;
    private Button action;
    private String mode = M_CLEAN;
    private boolean needPerm;

    private List<SmartScan.Item> items = new ArrayList<>();
    private List<SmartPlan.Move> moves = new ArrayList<>();
    private List<SmartGuard.Alert> alerts = new ArrayList<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_detail);
        useGroupedBackground();
        String m = getIntent().getStringExtra(EXTRA);
        if (m != null) mode = m;
        titleView = findViewById(R.id.title);
        subtitleView = findViewById(R.id.subtitle);
        loading = findViewById(R.id.loading);
        if (loading instanceof ProgressBar) Ui.tint(this, (ProgressBar) loading);
        findViewById(R.id.btnBack).setOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());
        findViewById(R.id.btnRefresh).setOnClickListener(v -> start());
        content = findViewById(R.id.content);
        Ui.autoGroup(this, content);
        start();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (needPerm && Perms.hasAllFiles(this)) start();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        destroyed = true;
        gen++;
        ui.removeCallbacksAndMessages(null);
        io.shutdownNow();
    }

    private boolean alive(long my) {
        return !destroyed && my == gen;
    }

    private void busy(boolean on) {
        loading.setVisibility(on ? View.VISIBLE : View.INVISIBLE);
    }

    private File root() {
        String r = getIntent().getStringExtra("root");
        if (r != null) {
            File f = new File(r);
            if (f.isDirectory()) return f;
        }
        return Environment.getExternalStorageDirectory();
    }

    private int titleRes() {
        switch (mode) {
            case M_BIN:
                return R.string.bin_title;
            case M_VERSIONS:
                return R.string.ver_title;
            case M_AUTO:
                return R.string.sm_auto;
            case M_ORG:
                return R.string.sm_org;
            case M_NAME:
                return R.string.sm_name;
            case M_FIND:
                return R.string.sm_find;
            case M_GUARD:
                return R.string.sm_guard;
            default:
                return R.string.sm_clean;
        }
    }

    private int subRes() {
        switch (mode) {
            case M_BIN:
                return R.string.bin_sub;
            case M_VERSIONS:
                return R.string.ver_sub;
            case M_AUTO:
                return R.string.sm_auto_sub;
            case M_ORG:
                return R.string.sm_org_sub;
            case M_NAME:
                return R.string.sm_name_sub;
            case M_FIND:
                return R.string.sm_find_sub;
            case M_GUARD:
                return R.string.sm_guard_sub;
            default:
                return R.string.sm_clean_sub;
        }
    }

    private void header() {
        titleView.setText(titleRes());
        subtitleView.setText(subRes());
        subtitleView.setVisibility(View.VISIBLE);
    }

    private void start() {
        gen++;
        header();
        content.removeAllViews();
        if (!Perms.hasAllFiles(this)) {
            needPerm = true;
            busy(false);
            content.addView(Ui.noteCard(this, getString(R.string.sm_need_files), R.color.warn));
            Button grant = Ui.block(this, Ui.button(this, R.string.fm_perm_grant, true));
            grant.setOnClickListener(v -> Perms.requestAllFiles(this));
            content.addView(grant);
            return;
        }
        needPerm = false;
        switch (mode) {
            case M_BIN:
                scanBin();
                break;
            case M_VERSIONS:
                scanVersions();
                break;
            case M_AUTO:
                scanAuto();
                break;
            case M_ORG:
            case M_NAME:
                scanMoves();
                break;
            case M_FIND:
                showFind();
                break;
            case M_GUARD:
                scanGuard();
                break;
            default:
                scanClean();
                break;
        }
    }

    private void scanning() {
        content.removeAllViews();
        busy(true);
        content.addView(Ui.body(this, getString(R.string.sm_scanning), 14, R.color.text_secondary));
    }

    private void confirmDelete(final List<File> files, final Runnable after) {
        if (files.isEmpty()) return;
        new Dlg(this)
                .setTitle(R.string.delete)
                .setMessage(getString(R.string.bin_confirm, files.size()))
                .setPositiveButton(R.string.delete, (d, w) -> deleteFiles(files, after))
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void deleteFiles(final List<File> picked, final Runnable after) {
        final List<File> files = new ArrayList<>(new java.util.LinkedHashSet<>(picked));
        busy(true);
        io.execute(() -> {
            int ok = 0;
            List<String> paths = new ArrayList<>();
            for (File f : files) {
                if (destroyed) break;
                if (!f.exists() || Cats.isLink(f)) continue;
                File parent = f.getParentFile();
                boolean cache = parent != null && parent.getName().equals(".thumbnails");
                if (cache ? f.delete() : Bin.put(this, f)) {
                    ok++;
                    paths.add(f.getAbsolutePath());
                }
            }
            SmartPlan.scan(this, paths);
            final int done = ok;
            ui.post(() -> {
                if (destroyed) return;
                busy(false);
                Dlg.result(this, done > 0, getString(R.string.delete), getString(R.string.sm_deleted, done, files.size()));
                after.run();
            });
        });
    }

    private View checkRow(String title, String sub, boolean checked, java.io.File f, java.util.function.Consumer<Boolean> change) {
        int icon = f == null ? R.drawable.ic_folder : f.isDirectory() ? R.drawable.ic_folder
                : Cats.iconForExt(Cats.extOf(f.getName()), Cats.typeOfExt(Cats.extOf(f.getName())));
        return Ui.pickRow(this, content, icon, title, sub, checked, change);
    }

    private void openFolder(File f) {
        File p = f.getParentFile();
        if (p == null) return;
        Intent i = new Intent(this, FileManagerActivity.class);
        i.putExtra("path", p.getAbsolutePath());
        startActivity(i);
    }

    private void scanClean() {
        scanning();
        final long my = ++gen;
        io.execute(() -> {
            SmartScan.Result r = SmartScan.scan(this, root(), () -> !alive(my));
            ui.post(() -> {
                if (!alive(my)) return;
                items = r.items;
                renderClean(r.partial);
            });
        });
    }

    private String itemNote(SmartScan.Item it) {
        String note;
        switch (it.kind) {
            case SmartScan.K_DUP:
                note = getString(R.string.sm_dup_of, it.note);
                break;
            case SmartScan.K_APK:
                note = getString(R.string.sm_apk_note, it.note);
                break;
            case SmartScan.K_STALE:
                note = getString(R.string.sm_stale_note, it.note);
                break;
            case SmartScan.K_SIM:
                note = getString(R.string.sm_sim_of, it.note);
                break;
            case SmartScan.K_ZIP:
                note = getString(R.string.sm_zip_note, it.note);
                break;
            default:
                note = "";
        }
        File p = it.f.getParentFile();
        String path = p != null ? p.getAbsolutePath() : "";
        String size = it.size > 0 ? Fmt.size(it.size) + " \u00b7 " : "";
        return size + (note.isEmpty() ? "" : note + " \u00b7 ") + path;
    }

    private void renderClean(boolean partial) {
        busy(false);
        content.removeAllViews();
        if (items.isEmpty()) {
            content.addView(Ui.body(this, getString(R.string.sm_clean_none), 14, R.color.text_secondary));
            return;
        }
        content.addView(Ui.noteCard(this, getResources().getQuantityString(R.plurals.sm_clean_summary, (int) (items.size()), items.size())
                + (partial ? "\n" + getString(R.string.sm_partial) : ""), R.color.accent_text));
        action = Ui.block(this, Ui.button(this, R.string.delete, true));
        action.setOnClickListener(v -> deleteChecked());
        content.addView(action);
        int[] titles = {R.string.sm_k_dup, R.string.sm_k_apk, R.string.sm_k_stale, R.string.sm_k_junk, R.string.sm_k_empty,
                R.string.sm_k_sim, R.string.sm_k_zip};
        for (int k = 0; k < titles.length; k++) {
            List<SmartScan.Item> part = new ArrayList<>();
            for (SmartScan.Item it : items) if (it.kind == k) part.add(it);
            if (part.isEmpty()) continue;
            content.addView(Ui.sectionTitle(this, getString(titles[k]) + " (" + part.size() + ")"));
            LinearLayout box = new LinearLayout(this);
            box.setOrientation(LinearLayout.VERTICAL);
            int shown = Math.min(part.size(), 150);
            for (int i = 0; i < shown; i++) {
                final SmartScan.Item it = part.get(i);
                box.addView(checkRow(it.f.getName(), itemNote(it), it.checked, it.f, on -> {
                    it.checked = on;
                    updateAction();
                }));
            }
            Ui.group(this, box);
            content.addView(box);
        }
        updateAction();
    }

    private void updateAction() {
        int n = 0;
        long total = 0;
        for (SmartScan.Item it : items) {
            if (it.checked) {
                n++;
                total += it.size;
            }
        }
        action.setText(getString(R.string.sm_delete_sel, n, Fmt.size(total)));
        action.setEnabled(n > 0);
    }

    private void deleteChecked() {
        final List<File> files = new ArrayList<>();
        final List<File> dirs = new ArrayList<>();
        for (SmartScan.Item it : items) {
            if (!it.checked) continue;
            (it.kind == SmartScan.K_EMPTY ? dirs : files).add(it.f);
        }
        Collections.sort(dirs, (a, b) -> b.getAbsolutePath().length() - a.getAbsolutePath().length());
        files.addAll(dirs);
        confirmDelete(files, this::scanClean);
    }

    private void scanMoves() {
        scanning();
        final long my = ++gen;
        final boolean organize = mode.equals(M_ORG);
        io.execute(() -> {
            List<SmartPlan.Move> r = organize
                    ? SmartPlan.organize(this, SmartPlan.downloads(), () -> !alive(my))
                    : SmartPlan.renames(this, SmartPlan.renameRoots(), arabicNames(), () -> !alive(my));
            ui.post(() -> {
                if (!alive(my)) return;
                moves = r;
                renderMoves();
            });
        });
    }

    private void renderMoves() {
        busy(false);
        content.removeAllViews();
        final boolean organize = mode.equals(M_ORG);
        final int undo = SmartPlan.journalSize(this);
        if (undo > 0) {
            Button b = Ui.block(this, Ui.button(this, R.string.cancel, false));
            b.setText(getString(R.string.sm_undo, undo));
            b.setOnClickListener(v -> {
                busy(true);
                io.execute(() -> {
                    final int n = SmartPlan.undo(this);
                    ui.post(() -> {
                        if (destroyed) return;
                        busy(false);
                        Dlg.result(this, n > 0, getString(titleRes()), getResources().getQuantityString(R.plurals.sm_undone, (int) (n), n));
                        scanMoves();
                    });
                });
            });
            content.addView(b);
        }
        if (organize) content.addView(autoToggle());
        else content.addView(languageButton());
        if (moves.isEmpty()) {
            content.addView(Ui.body(this, getString(organize ? R.string.sm_org_none : R.string.sm_name_none), 14,
                    R.color.text_secondary));
            return;
        }
        Set<String> groups = new HashSet<>();
        for (SmartPlan.Move m : moves) groups.add(m.group);
        content.addView(Ui.noteCard(this, organize
                ? getString(R.string.sm_org_summary, moves.size(), groups.size())
                : getResources().getQuantityString(R.plurals.sm_name_summary, (int) (moves.size()), moves.size()), R.color.accent_text));
        action = Ui.block(this, Ui.button(this, R.string.delete, true));
        action.setOnClickListener(v -> applyMoves(organize));
        content.addView(action);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int shown = Math.min(moves.size(), 200);
        for (int i = 0; i < shown; i++) {
            final SmartPlan.Move m = moves.get(i);
            String sub = organize ? getString(R.string.sm_move_to, m.group) : "\u2192 " + m.to.getName();
            View row = checkRow(m.from.getName(), sub, m.checked, m.from, on -> {
                m.checked = on;
                updateMoveAction(organize);
            });
            if (!organize) {
                row.setOnLongClickListener(v -> {
                    editName(m, v);
                    return true;
                });
            }
            box.addView(row);
        }
        Ui.group(this, box);
        content.addView(box);
        if (!organize) content.addView(Ui.footer(this, getString(R.string.name_edit_hint)));
        updateMoveAction(organize);
    }

    private boolean arabicNames() {
        String def = getResources().getConfiguration().getLocales().get(0).getLanguage().equals("en") ? "en" : "ar";
        return "ar".equals(Store.strPref(this, "name_lang", def));
    }

    private Button languageButton() {
        Button b = Ui.block(this, Ui.button(this, R.string.cancel, false));
        b.setText(arabicNames() ? R.string.name_lang_ar : R.string.name_lang_en);
        b.setOnClickListener(v -> {
            Store.setStrPref(this, "name_lang", arabicNames() ? "en" : "ar");
            scanMoves();
        });
        return b;
    }

    private void editName(final SmartPlan.Move m, final View row) {
        LinearLayout box = Ui.box(this);
        final EditText name = Ui.edit(this, getString(R.string.fm_name_hint), m.to.getName());
        name.setSingleLine(true);
        box.addView(name);
        new Dlg(this).setTitle(R.string.fm_rename).setView(box)
                .setPositiveButton(R.string.save, (d, w) -> {
                    String n = name.getText().toString().trim();
                    if (n.isEmpty() || n.startsWith(".") || n.indexOf('/') >= 0 || n.indexOf('\t') >= 0 || n.indexOf('\n') >= 0) {
                        Flash.auto(this, R.string.fm_bad_name);
                        return;
                    }
                    m.to = new File(m.from.getParentFile(), n);
                    TextView sub = row.findViewById(R.id.sub);
                    if (sub != null) sub.setText("\u2192 " + n);
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void scanVersions() {
        scanning();
        final long my = ++gen;
        io.execute(() -> {
            List<Versions.Group> found;
            try {
                found = Versions.scan(this, root(), () -> !alive(my), n -> ui.post(() -> {
                    if (alive(my) && content.getChildCount() == 1 && content.getChildAt(0) instanceof TextView) {
                        ((TextView) content.getChildAt(0)).setText(getString(R.string.ver_progress, n));
                    }
                }));
            } catch (RuntimeException | OutOfMemoryError e) {
                found = new ArrayList<>();
            }
            final List<Versions.Group> r = found;
            ui.post(() -> {
                if (alive(my)) renderVersions(r);
            });
        });
    }

    private void renderVersions(List<Versions.Group> groups) {
        busy(false);
        content.removeAllViews();
        if (groups.isEmpty()) {
            content.addView(Ui.body(this, getString(R.string.ver_none), 14, R.color.text_secondary));
            return;
        }
        final Set<File> picked = new java.util.LinkedHashSet<>();
        final java.util.Map<File, Long> sizes = new java.util.HashMap<>();
        action = Ui.block(this, Ui.button(this, R.string.delete, true));
        final Runnable update = () -> {
            long total = 0;
            for (File f : picked) total += sizes.get(f);
            action.setText(getString(R.string.sm_delete_sel, picked.size(), Fmt.size(total)));
            action.setEnabled(!picked.isEmpty());
        };
        action.setOnClickListener(v -> deleteTrees(new ArrayList<>(picked)));
        content.addView(action);
        content.addView(Ui.footer(this, getString(R.string.ver_note)));
        String storage = Environment.getExternalStorageDirectory().getAbsolutePath();
        for (Versions.Group g : groups) {
            content.addView(Ui.sectionTitle(this, getString(R.string.ver_keep, g.name)));
            LinearLayout box = new LinearLayout(this);
            box.setOrientation(LinearLayout.VERTICAL);
            for (final Versions.Item it : g.older) {
                sizes.put(it.file, it.size);
                if (it.sure) picked.add(it.file);
                String parent = it.file.getParent();
                if (parent != null && parent.startsWith(storage)) parent = parent.substring(storage.length());
                String sub = Fmt.size(it.size) + " \u00b7 " + Fmt.ago(it.time)
                        + (it.version.isEmpty() ? "" : " \u00b7 " + it.version)
                        + (it.sure ? "" : " \u00b7 " + getString(R.string.ver_check)) + " \u00b7 " + parent;
                box.addView(checkRow(it.file.getName(), sub, it.sure, it.file, on -> {
                    if (on) picked.add(it.file);
                    else picked.remove(it.file);
                    update.run();
                }));
            }
            Ui.group(this, box);
            content.addView(box);
        }
        update.run();
    }

    private void deleteTrees(final List<File> files) {
        confirmDelete(files, this::scanVersions);
    }

    private void scanBin() {
        scanning();
        final long my = ++gen;
        io.execute(() -> {
            Bin.purge(this);
            final List<Trash.Entry> list = Bin.list(this);
            final List<Long> sizes = new ArrayList<>();
            long sum = 0;
            for (Trash.Entry e : list) {
                long n = Trash.size(e.item);
                sizes.add(n);
                sum += n;
            }
            final long total = sum;
            ui.post(() -> {
                if (alive(my)) renderBin(list, sizes, total);
            });
        });
    }

    private void renderBin(final List<Trash.Entry> list, List<Long> sizes, long total) {
        busy(false);
        content.removeAllViews();
        if (list.isEmpty()) {
            content.addView(Ui.body(this, getString(R.string.bin_empty), 14, R.color.text_secondary));
            return;
        }
        final Set<Trash.Entry> picked = new java.util.LinkedHashSet<>();
        content.addView(Ui.noteCard(this, getString(R.string.bin_note, list.size(), Fmt.size(total)), R.color.accent_text));
        final Button restore = Ui.block(this, Ui.button(this, R.string.bin_restore, true));
        final Button erase = Ui.block(this, Ui.button(this, R.string.bin_erase, false));
        final Runnable update = () -> {
            restore.setEnabled(!picked.isEmpty());
            erase.setEnabled(!picked.isEmpty());
        };
        restore.setOnClickListener(v -> runBin(new ArrayList<>(picked), true));
        erase.setOnClickListener(v -> new Dlg(this)
                .setTitle(R.string.bin_erase)
                .setMessage(getResources().getQuantityString(R.plurals.sm_confirm_del, picked.size(), picked.size()))
                .setPositiveButton(R.string.delete, (d, w) -> runBin(new ArrayList<>(picked), false))
                .setNegativeButton(R.string.cancel, null)
                .show());
        content.addView(restore);
        content.addView(erase);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int shown = Math.min(list.size(), 200);
        for (int i = 0; i < shown; i++) {
            final Trash.Entry e = list.get(i);
            File parent = e.from.getParentFile();
            String sub = Fmt.size(sizes.get(i)) + " \u00b7 " + Fmt.ago(e.time) + " \u00b7 " + (parent == null ? "" : parent.getPath());
            box.addView(checkRow(e.from.getName(), sub, false, e.item, on -> {
                if (on) picked.add(e);
                else picked.remove(e);
                update.run();
            }));
        }
        Ui.group(this, box);
        content.addView(box);
        update.run();
    }

    private void runBin(final List<Trash.Entry> list, final boolean restore) {
        if (list.isEmpty()) return;
        busy(true);
        io.execute(() -> {
            int ok = 0;
            List<String> paths = new ArrayList<>();
            for (Trash.Entry e : list) {
                if (restore) {
                    File to = Trash.restore(e);
                    if (to == null) continue;
                    paths.add(to.getAbsolutePath());
                    ok++;
                } else if (Trash.erase(e.box)) {
                    ok++;
                }
            }
            SmartPlan.scan(this, paths);
            final int done = ok;
            ui.post(() -> {
                if (destroyed) return;
                busy(false);
                Dlg.result(this, done > 0, getString(R.string.bin_title),
                        getString(restore ? R.string.bin_restored : R.string.sm_deleted, done, list.size()));
                scanBin();
            });
        });
    }

    private void updateMoveAction(boolean organize) {
        int n = 0;
        for (SmartPlan.Move m : moves) if (m.checked) n++;
        action.setText(getString(organize ? R.string.sm_org_apply : R.string.sm_name_apply, n));
        action.setEnabled(n > 0);
    }

    private void applyMoves(final boolean organize) {
        busy(true);
        io.execute(() -> {
            final int n = SmartPlan.apply(this, moves);
            ui.post(() -> {
                if (destroyed) return;
                busy(false);
                Dlg.result(this, n > 0, getString(titleRes()),
                        getResources().getQuantityString(organize ? R.plurals.sm_org_done : R.plurals.sm_name_done, (int) (n), n));
                scanMoves();
            });
        });
    }

    private Button autoToggle() {
        final Button b = Ui.block(this, Ui.button(this, R.string.cancel, false));
        b.setText(AutoOrganize.autoDownloads(this) ? R.string.sm_auto_dl_on : R.string.sm_auto_dl_off);
        b.setOnClickListener(v -> {
            AutoOrganize.setAutoDownloads(this, !AutoOrganize.autoDownloads(this));
            b.setText(AutoOrganize.autoDownloads(this) ? R.string.sm_auto_dl_on : R.string.sm_auto_dl_off);
        });
        return b;
    }

    private void scanAuto() {
        scanning();
        final long my = ++gen;
        final boolean deep = AutoOrganize.deep(this);
        io.execute(() -> {
            final List<SmartPlan.Move> r = AutoOrganize.plan(this, deep, () -> !alive(my));
            ui.post(() -> {
                if (!alive(my)) return;
                moves = r;
                renderAuto();
            });
        });
    }

    private void renderAuto() {
        busy(false);
        content.removeAllViews();
        final boolean deep = AutoOrganize.deep(this);
        final int undo = SmartPlan.journalSize(this);
        if (undo > 0) {
            Button b = Ui.block(this, Ui.button(this, R.string.cancel, false));
            b.setText(getString(R.string.sm_undo, undo));
            b.setOnClickListener(v -> {
                busy(true);
                io.execute(() -> {
                    final int n = SmartPlan.undo(this);
                    ui.post(() -> {
                        if (destroyed) return;
                        busy(false);
                        Dlg.result(this, n > 0, getString(titleRes()), getResources().getQuantityString(R.plurals.sm_undone, (int) (n), n));
                        scanAuto();
                    });
                });
            });
            content.addView(b);
        }
        Button scope = Ui.block(this, Ui.button(this, R.string.cancel, false));
        scope.setText(deep ? R.string.sm_auto_mode_deep : R.string.sm_auto_mode_safe);
        scope.setOnClickListener(v -> {
            AutoOrganize.setDeep(this, !deep);
            scanAuto();
        });
        content.addView(scope);
        content.addView(autoToggle());
        if (moves.isEmpty()) {
            content.addView(Ui.body(this, getString(R.string.sm_auto_none), 14, R.color.text_secondary));
            return;
        }
        java.util.LinkedHashMap<String, List<SmartPlan.Move>> groups = new java.util.LinkedHashMap<>();
        for (SmartPlan.Move m : moves) {
            List<SmartPlan.Move> g = groups.get(m.group);
            if (g == null) {
                g = new ArrayList<>();
                groups.put(m.group, g);
            }
            g.add(m);
        }
        content.addView(Ui.noteCard(this, getString(R.string.sm_auto_summary, moves.size(), groups.size()), R.color.accent_text));
        content.addView(Ui.footer(this, getString(R.string.sm_auto_protected)));
        action = Ui.block(this, Ui.button(this, R.string.delete, true));
        action.setOnClickListener(v -> applyAuto());
        content.addView(action);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        for (java.util.Map.Entry<String, List<SmartPlan.Move>> en : groups.entrySet()) {
            final List<SmartPlan.Move> list = en.getValue();
            long bytes = 0;
            StringBuilder names = new StringBuilder();
            for (int i = 0; i < list.size(); i++) {
                bytes += list.get(i).from.length();
                if (i < 3) {
                    if (names.length() > 0) names.append(", ");
                    names.append(list.get(i).from.getName());
                }
            }
            if (list.size() > 3) names.append(" \u2026");
            String title = getString(R.string.sm_auto_group, en.getKey(), list.size());
            box.addView(checkRow(title, Fmt.size(bytes) + " \u00b7 " + names, true, null, on -> {
                for (SmartPlan.Move m : list) m.checked = on;
                updateAutoAction();
            }));
        }
        Ui.group(this, box);
        content.addView(box);
        updateAutoAction();
    }

    private void updateAutoAction() {
        int n = 0;
        for (SmartPlan.Move m : moves) if (m.checked) n++;
        action.setText(getString(R.string.sm_auto_apply, n));
        action.setEnabled(n > 0);
    }

    private void applyAuto() {
        busy(true);
        io.execute(() -> {
            final int n = SmartPlan.apply(this, moves);
            ui.post(() -> {
                if (destroyed) return;
                busy(false);
                Dlg.result(this, n > 0, getString(titleRes()), getResources().getQuantityString(R.plurals.sm_org_done, (int) (n), n));
                scanAuto();
            });
        });
    }

    private void showFind() {
        busy(false);
        content.removeAllViews();
        query = Ui.edit(this, getString(R.string.sm_find_hint), null);
        query.setSingleLine(true);
        query.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        query.setOnEditorActionListener((v, a, e) -> {
            doSearch();
            return true;
        });
        content.addView(query);
        Button go = Ui.block(this, Ui.button(this, R.string.sm_find_btn, true));
        go.setOnClickListener(v -> doSearch());
        content.addView(go);
        status = Ui.noteCard(this, getString(R.string.sm_scanning), R.color.accent_text);
        content.addView(status);
        Button rebuild = Ui.block(this, Ui.button(this, R.string.sm_find_btn, false));
        rebuild.setText(R.string.sm_find_build);
        rebuild.setOnClickListener(v -> buildIndex());
        content.addView(rebuild);
        content.addView(Ui.footer(this, getString(R.string.sm_find_note)));
        results = new LinearLayout(this);
        results.setOrientation(LinearLayout.VERTICAL);
        content.addView(results);
        final long my = gen;
        io.execute(() -> {
            final int n = SmartIndex.size(this);
            final long at = SmartIndex.builtAt(this);
            ui.post(() -> {
                if (!alive(my)) return;
                if (n == 0) buildIndex();
                else showStatus(n, at);
            });
        });
    }

    private void showStatus(int n, long at) {
        status.setText(getResources().getQuantityString(R.plurals.sm_find_status, (int) (n), n, Fmt.ago(at)));
    }

    private void buildIndex() {
        busy(true);
        status.setText(getString(R.string.sm_find_building, 0));
        final long my = ++gen;
        io.execute(() -> {
            SmartIndex.build(this, () -> !alive(my), n -> ui.post(() -> {
                if (alive(my)) status.setText(getString(R.string.sm_find_building, n));
            }));
            final int n = SmartIndex.size(this);
            final long at = SmartIndex.builtAt(this);
            ui.post(() -> {
                if (destroyed) return;
                busy(false);
                showStatus(n, at);
            });
        });
    }

    private void doSearch() {
        final String q = query.getText().toString().trim();
        if (q.isEmpty()) return;
        final long my = gen;
        io.execute(() -> {
            final List<SmartIndex.Hit> hits = SmartIndex.search(this, q, 50);
            ui.post(() -> {
                if (destroyed || my != gen) return;
                renderHits(hits);
            });
        });
    }

    private void renderHits(List<SmartIndex.Hit> hits) {
        results.removeAllViews();
        if (hits.isEmpty()) {
            results.addView(Ui.body(this, getString(R.string.sm_find_none), 14, R.color.text_secondary));
            return;
        }
        results.addView(Ui.sectionTitle(this, getString(R.string.sm_find_results, hits.size())));
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        for (final SmartIndex.Hit h : hits) {
            File p = h.f.getParentFile();
            String sub = Fmt.size(h.f.length()) + " \u00b7 " + (p != null ? p.getAbsolutePath() : "");
            int type = Cats.typeOfExt(Cats.extOf(h.f.getName()));
            Row r = new Row(Cats.iconFor(type), false, h.f.getName(), sub, false, true)
                    .tint(Ui.color(this, Cats.colorFor(type)));
            box.addView(Ui.rowView(this, box, r, v -> Opener.open(this, h.f)));
        }
        Ui.group(this, box);
        results.addView(box);
    }

    private void scanGuard() {
        scanning();
        final long my = ++gen;
        io.execute(() -> {
            List<SmartGuard.Alert> r = SmartGuard.scan(this, () -> !alive(my));
            ui.post(() -> {
                if (!alive(my)) return;
                alerts = r;
                SmartGuard.markSeen(this, r);
                renderGuard();
            });
        });
    }

    private void renderGuard() {
        busy(false);
        content.removeAllViews();
        if (alerts.isEmpty()) {
            content.addView(Ui.body(this, getString(R.string.sm_guard_none), 14, R.color.text_secondary));
            content.addView(Ui.footer(this, getString(R.string.sm_guard_note)));
            return;
        }
        content.addView(Ui.noteCard(this, getResources().getQuantityString(R.plurals.sm_guard_summary, (int) (alerts.size()), alerts.size()), R.color.accent_text));
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        for (final SmartGuard.Alert a : alerts) {
            boolean high = a.level >= SecurityScan.HIGH;
            Row r = new Row(R.drawable.ic_shield, false, a.f.getName(), a.reason, false, true)
                    .tint(Ui.color(this, high ? R.color.bad : R.color.warn))
                    .badge(getString(high ? R.string.sm_lvl_high : R.string.sm_lvl_caution),
                            Ui.color(this, high ? R.color.bad : R.color.warn));
            box.addView(Ui.rowView(this, box, r, v -> alertMenu(a)));
        }
        Ui.group(this, box);
        content.addView(box);
        content.addView(Ui.footer(this, getString(R.string.sm_guard_note)));
    }

    private void alertMenu(final SmartGuard.Alert a) {
        String[] items = {getString(R.string.sm_open_folder), getString(R.string.sm_delete_file)};
        new Dlg(this).setTitle(a.f.getName()).setItems(items, (d, which) -> {
            if (which == 0) {
                openFolder(a.f);
            } else {
                confirmDelete(Collections.singletonList(a.f), this::scanGuard);
            }
        }).show();
    }
}
