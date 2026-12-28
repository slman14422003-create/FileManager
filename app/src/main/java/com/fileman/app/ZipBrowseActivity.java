package com.fileman.app;

import android.content.res.ColorStateList;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AlertDialog;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Browses a ZIP / JAR / CBZ like a folder tree without unpacking it: open a file to preview it,
 * long-press to select, extract everything or only the selection.
 */
public class ZipBrowseActivity extends BaseActivity {
    @Override
    protected java.io.File aiFile() {
        return null;
    }

    private static final int MAX_ENTRIES = Arc.MAX_ENTRIES;

    private static final class Node {
        String name;       // last path segment
        String path;       // full entry name, folders end with "/"
        boolean dir;
        long size, packed, time;
        int kids;
        Arc.Item item;
        String lower;      // lower-cased name for searching, set while the archive is read
        String subBase;    // formatted "size . date" / "N items", built on first bind
    }

    private final ExecutorService io = Bg.single("fm-bg");
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Map<String, List<Node>> tree = new HashMap<>();
    private final Set<String> selected = new LinkedHashSet<>();
    private final List<Node> shown = new ArrayList<>();
    private final boolean[] cancel = {false};

    private File zip;
    private Arc arc;
    private String pwd;
    private String cur = "";
    private int fileCount;
    private long totalSize, totalPacked;
    private String query = "";
    private volatile boolean destroyed;

    private View loading;
    private TextView title, subtitle, empty, zipPill;
    private LinearLayout crumbRow;
    private ListView list;
    private Button extractBtn;
    private View statCard;
    private TextView statFiles, statSize, statPacked, selInfo;
    private ListAdapter adapter;
    private AlertDialog busyDialog;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_zip);
        useGroupedBackground();
        String path = getIntent().getStringExtra("path");
        zip = path == null ? null : new File(path);
        if (zip == null || !zip.isFile()) {
            Flash.auto(this, R.string.fm_cannot_open);
            finish();
            return;
        }
        title = findViewById(R.id.title);
        subtitle = findViewById(R.id.subtitle);
        subtitle.setSingleLine(true);
        subtitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
        title.setText(zip.getName());
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        zipPill = findViewById(R.id.zipPill);
        crumbRow = findViewById(R.id.crumbRow);
        ViewerBar.headerIcon(this, zip);
        loading = findViewById(R.id.loading);
        if (loading instanceof ProgressBar) Ui.tint(this, (ProgressBar) loading);
        empty = findViewById(R.id.empty);
        list = findViewById(R.id.list);
        extractBtn = findViewById(R.id.extractBtn);
        statCard = findViewById(R.id.statCard);
        statFiles = findViewById(R.id.statFiles);
        statSize = findViewById(R.id.statSize);
        statPacked = findViewById(R.id.statPacked);
        selInfo = findViewById(R.id.selInfo);
        android.graphics.drawable.GradientDrawable cardBg = new android.graphics.drawable.GradientDrawable();
        cardBg.setColor(Ui.color(this, R.color.surface));
        cardBg.setCornerRadius(Ui.dp(this, 22));
        statCard.setBackground(cardBg);
        findViewById(R.id.btnBack).setOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());
        findViewById(R.id.btnRefresh).setVisibility(View.GONE);
        ImageButton more = findViewById(R.id.btnA1);
        more.setImageResource(R.drawable.ic_more);
        more.setContentDescription(getString(R.string.more));
        more.setVisibility(View.VISIBLE);
        more.setOnClickListener(v -> moreMenu());
        ImageButton find = findViewById(R.id.btnA2);
        find.setImageResource(R.drawable.ic_search);
        find.setContentDescription(getString(R.string.zip_search_hint));
        find.setVisibility(View.VISIBLE);
        find.setOnClickListener(v -> askSearch());

        adapter = new ListAdapter();
        list.setAdapter(adapter);
        list.setOnItemClickListener((p, v, pos, id) -> onClick(shown.get(pos)));
        list.setOnItemLongClickListener((p, v, pos, id) -> {
            if (!selected.isEmpty()) toggle(shown.get(pos));
            else itemMenu(shown.get(pos));
            return true;
        });
        extractBtn.setOnClickListener(v -> chooseDestination());
        styleExtract();

        getOnBackPressedDispatcher().addCallback(this, new androidx.activity.OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (!selected.isEmpty()) {
                    selected.clear();
                    refreshChrome();
                } else if (!query.isEmpty()) {
                    query = "";
                    show();
                } else if (!cur.isEmpty()) {
                    int cut = cur.lastIndexOf('/', cur.length() - 2);
                    cur = cut < 0 ? "" : cur.substring(0, cut + 1);
                    show();
                } else {
                    setEnabled(false);
                    getOnBackPressedDispatcher().onBackPressed();
                }
            }
        });

        if (!inPreviewCache()) deleteTree(new File(getCacheDir(), "zipview"));
        loading.setVisibility(View.VISIBLE);
        io.execute(this::load);
    }

    /** Returns the message for a failed archive read; encrypted archives ask for the password and run retry. */
    private int lockedOrUnsupported(final Arc.Unsupported e, final Runnable retry) {
        if (!e.encrypted) return R.string.zip_unsupported;
        final boolean wrong = e.wrong;
        ui.post(() -> {
            if (destroyed) return;
            hideBusy();
            loading.setVisibility(View.INVISIBLE);
            LockPrompt.ask(this, R.string.lock_title_zip, wrong, new LockPrompt.Result() {
                @Override
                public void password(String p) {
                    pwd = p;
                    if (arc != null) arc.setPassword(p);
                    retry.run();
                }

                @Override
                public void cancelled() {
                    if (arc == null) finish();
                }
            });
        });
        return -1;
    }

    private void reload() {
        loading.setVisibility(View.VISIBLE);
        io.execute(this::load);
    }

    // ------------------------------------------------------------------ reading the archive

    private void load() {
        int err = 0;
        try {
            arc = Arc.open(zip, pwd);
            Map<String, Node> dirs = new HashMap<>();
            for (Arc.Item e : arc.items) {
                String name = e.name;
                boolean dir = e.dir || name.endsWith("/");
                String[] parts = (dir ? name.substring(0, name.length() - 1) : name).split("/");
                StringBuilder acc = new StringBuilder();
                for (int i = 0; i < parts.length; i++) {
                    boolean last = i == parts.length - 1;
                    String parent = acc.toString();
                    acc.append(parts[i]).append(last && !dir ? "" : "/");
                    if (parts[i].isEmpty()) continue;
                    String full = acc.toString();
                    if (last && !dir) {
                        Node f = new Node();
                        f.name = parts[i];
                        f.lower = parts[i].toLowerCase(Locale.ROOT);
                        f.path = full;
                        f.size = Math.max(0, e.size);
                        f.packed = Math.max(0, e.packed);
                        f.time = e.time;
                        f.item = e;
                        add(parent, f);
                        fileCount++;
                        totalSize += f.size;
                        totalPacked += f.packed;
                    } else if (!dirs.containsKey(full)) {
                        Node d = new Node();
                        d.name = parts[i];
                        d.lower = parts[i].toLowerCase(Locale.ROOT);
                        d.path = full;
                        d.dir = true;
                        d.time = last ? e.time : 0;
                        dirs.put(full, d);
                        add(parent, d);
                    }
                }
            }
            for (List<Node> l : tree.values()) {
                for (Node nd : l) if (nd.dir) nd.kids = tree.containsKey(nd.path) ? tree.get(nd.path).size() : 0;
                Collections.sort(l, (a, c) -> {
                    if (a.dir != c.dir) return a.dir ? -1 : 1;
                    return a.name.compareToIgnoreCase(c.name);
                });
            }
        } catch (Arc.Unsupported e) {
            arc = null;
            tree.clear();
            fileCount = 0;
            totalSize = 0;
            totalPacked = 0;
            err = lockedOrUnsupported(e, this::reload);
        } catch (IOException | RuntimeException | OutOfMemoryError e) {
            err = R.string.zip_failed;
        }
        if (err == -1) return;
        final int ferr = err;
        ui.post(() -> {
            if (destroyed) return;
            loading.setVisibility(View.INVISIBLE);
            if (ferr != 0) {
                Flash.auto(this, ferr);
                finish();
                return;
            }
            subtitle.setText(arc.format);
            show();
        });
    }

    private void add(String parent, Node n) {
        List<Node> l = tree.get(parent);
        if (l == null) {
            l = new ArrayList<>();
            tree.put(parent, l);
        }
        l.add(n);
    }

    // ------------------------------------------------------------------ list

    private void show() {
        shown.clear();
        if (!query.isEmpty()) {
            for (List<Node> l : tree.values()) {
                for (Node n : l) {
                    if (n.lower.contains(query)) shown.add(n);
                    if (shown.size() >= 500) break;
                }
                if (shown.size() >= 500) break;
            }
            Collections.sort(shown, (a, c) -> a.name.compareToIgnoreCase(c.name));
        } else {
            List<Node> l = tree.get(cur);
            if (l != null) shown.addAll(l);
        }
        selected.clear();
        list.setSelection(0);
        refreshChrome();   // notifies the adapter
    }

    private void styleExtract() {
        int blue = Ui.color(this, R.color.accent);
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(blue);
        g.setCornerRadius(Ui.dp(this, 27));
        android.graphics.drawable.GradientDrawable m = new android.graphics.drawable.GradientDrawable();
        m.setColor(0x33FFFFFF);
        m.setCornerRadius(Ui.dp(this, 27));
        android.graphics.drawable.StateListDrawable st = new android.graphics.drawable.StateListDrawable();
        st.setExitFadeDuration(200);
        st.addState(new int[]{android.R.attr.state_pressed}, new android.graphics.drawable.LayerDrawable(
                new android.graphics.drawable.Drawable[]{g, m}));
        st.addState(new int[]{}, g);
        extractBtn.setBackground(st);
        extractBtn.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_download, 0, 0, 0);
        extractBtn.setCompoundDrawableTintList(android.content.res.ColorStateList.valueOf(Ui.color(this, R.color.on_accent)));
        extractBtn.setTextColor(Ui.color(this, R.color.on_accent));
        extractBtn.setCompoundDrawablePadding(Ui.dp(this, 10));
        extractBtn.setPaddingRelative(Ui.dp(this, 24), 0, Ui.dp(this, 24), 0);
        android.graphics.drawable.GradientDrawable pill = new android.graphics.drawable.GradientDrawable();
        pill.setColor(Ui.color(this, R.color.surface));
        pill.setCornerRadius(Ui.dp(this, 16));
        selInfo.setBackground(pill);
    }

    private void refreshChrome() {
        subtitle.setText(query.isEmpty() ? (arc == null ? "" : arc.format + " · ") + Fmt.size(zip.length())
                : getString(R.string.zip_search_n, shown.size(), query));
        zipPill.setText(getResources().getQuantityString(R.plurals.fm_n_files, (int) (fileCount), fileCount));
        buildCrumbs();
        empty.setVisibility(shown.isEmpty() ? View.VISIBLE : View.GONE);
        empty.setText(tree.isEmpty() ? R.string.zip_empty : R.string.zip_folder_empty);
        boolean any = !tree.isEmpty();
        boolean top = any && cur.isEmpty() && query.isEmpty();
        statCard.setVisibility(top ? View.VISIBLE : View.GONE);
        long packedSize = totalPacked > 0 ? totalPacked : zip.length();
        int saved = totalSize > 0 ? (int) Math.max(0, Math.min(100, 100 - packedSize * 100 / totalSize)) : 0;
        findViewById(R.id.ratioRow).setVisibility(top && saved > 0 ? View.VISIBLE : View.GONE);
        ((ProgressBar) findViewById(R.id.ratioBar)).setProgress(100 - saved);
        ((TextView) findViewById(R.id.ratioText)).setText(getString(R.string.zip_saved, saved));
        ((TextView) findViewById(R.id.sectionTitle)).setText(getString(R.string.zip_contents) + " · " + shown.size());
        findViewById(R.id.sectionTitle).setVisibility(any && !shown.isEmpty() ? View.VISIBLE : View.GONE);
        findViewById(R.id.crumbScroll).setVisibility(cur.isEmpty() && query.isEmpty() ? View.GONE : View.VISIBLE);
        statFiles.setText(String.valueOf(fileCount));
        statSize.setText(Fmt.size(totalSize));
        statPacked.setText(Fmt.size(totalPacked > 0 ? totalPacked : zip.length()));
        selInfo.setVisibility(any && !selected.isEmpty() ? View.VISIBLE : View.GONE);
        selInfo.setText(getString(R.string.zip_sel_n, selected.size()));
        extractBtn.setVisibility(any ? View.VISIBLE : View.GONE);
        extractBtn.setText(selected.isEmpty() ? getString(R.string.zip_extract_all)
                : getString(R.string.zip_extract_sel, selected.size()));
        adapter.notifyDataSetChanged();
    }

    /** archive icon > folder > folder: tap a part to jump back to it. */
    private void buildCrumbs() {
        crumbRow.removeAllViews();
        ImageView root = new ImageView(this);
        root.setImageResource(R.drawable.ic_archive);
        root.setImageTintList(android.content.res.ColorStateList.valueOf(Ui.color(this, R.color.accent_text)));
        root.setScaleType(ImageView.ScaleType.CENTER);
        root.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40)));
        root.setOnClickListener(v -> {
            query = "";
            cur = "";
            show();
        });
        crumbRow.addView(root);
        String[] parts = cur.isEmpty() ? new String[0] : cur.split("/");
        StringBuilder path = new StringBuilder();
        for (int i = 0; i < parts.length; i++) {
            if (parts[i].isEmpty()) continue;
            path.append(parts[i]).append('/');
            final String target = path.toString();
            TextView sep = new TextView(this);
            sep.setText(Ui.isRtl(this) ? "‹" : "›");
            sep.setTextColor(Ui.color(this, R.color.text_hint));
            sep.setTextSize(16);
            sep.setPadding(Ui.dp(this, 2), 0, Ui.dp(this, 2), 0);
            crumbRow.addView(sep);
            boolean last = i == parts.length - 1;
            TextView t = new TextView(this);
            t.setText(parts[i]);
            t.setTextSize(14);
            t.setSingleLine(true);
            t.setTextColor(Ui.color(this, last ? R.color.text_primary : R.color.accent_text));
            if (last) t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            t.setPadding(Ui.dp(this, 6), Ui.dp(this, 8), Ui.dp(this, 6), Ui.dp(this, 8));
            if (!last) {
                t.setOnClickListener(v -> {
                    query = "";
                    cur = target;
                    show();
                });
            }
            crumbRow.addView(t);
        }
        final android.widget.HorizontalScrollView hs = (android.widget.HorizontalScrollView) crumbRow.getParent();
        hs.post(() -> hs.fullScroll(Ui.isRtl(this) ? View.FOCUS_LEFT : View.FOCUS_RIGHT));
    }

    private void toggle(Node n) {
        if (!selected.remove(n.path)) selected.add(n.path);
        refreshChrome();
    }

    private void onClick(Node n) {
        if (!selected.isEmpty()) {
            toggle(n);
            return;
        }
        if (n.dir) {
            cur = n.path;
            query = "";
            show();
        } else {
            preview(n);
        }
    }

    private final class ListAdapter extends BaseAdapter {
        @Override
        public int getCount() {
            return shown.size();
        }

        @Override
        public Object getItem(int position) {
            return shown.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            View v = convertView != null ? convertView
                    : android.view.LayoutInflater.from(ZipBrowseActivity.this).inflate(R.layout.item_row, parent, false);
            Node n = shown.get(position);
            String ext = Cats.extOf(n.name);
            int type = n.dir ? Cats.T_DIR : Cats.typeOfExt(ext);
            String sub = n.subBase;
            if (sub == null) {   // formatting dates and sizes is costly: once per entry, not once per bind
                sub = n.dir ? getResources().getQuantityString(R.plurals.fm_items_n, (int) (n.kids), n.kids)
                        : Fmt.size(n.size) + (n.time > 0 ? " · " + Fmt.date(n.time) : "");
                n.subBase = sub;
            }
            if (!query.isEmpty()) {
                int cut = n.path.lastIndexOf('/', n.path.length() - 2);
                sub = (cut < 0 ? "/" : "/" + n.path.substring(0, cut + 1)) + " · " + sub;
            }
            boolean sel = selected.contains(n.path);
            Row r = new Row(sel ? R.drawable.ic_check_circle : Cats.iconForExt(ext, type), false, n.name, sub, false, n.dir && !sel)
                    .tint(Ui.color(ZipBrowseActivity.this, sel ? R.color.accent_text : Cats.colorFor(type)));
            RowAdapter.bind(ZipBrowseActivity.this, v, r);
            Ui.shapeRow(ZipBrowseActivity.this, v, position == 0, position == shown.size() - 1,
                    sel ? R.color.accent_soft : R.color.surface);
            return v;
        }
    }

    // ------------------------------------------------------------------ menu

    private void moreMenu() {
        final boolean cached = inIncoming();
        String[] items = cached
                ? new String[]{getString(R.string.zip_select_all), getString(R.string.zip_info),
                getString(R.string.fm_open_with), getString(R.string.zip_save_copy)}
                : new String[]{getString(R.string.zip_select_all), getString(R.string.zip_info),
                getString(R.string.fm_open_with)};
        new Dlg(this).setTitle(zip.getName()).setItems(items, (d, which) -> {
            if (which == 0) {
                selected.clear();
                for (Node n : shown) selected.add(n.path);
                refreshChrome();
            } else if (which == 1) {
                new Dlg(this).setTitle(R.string.zip_info)
                        .setMessage(getString(R.string.zip_info_body, fileCount, Fmt.size(totalSize),
                                Fmt.size(totalPacked > 0 ? totalPacked : zip.length())))
                        .setPositiveButton(android.R.string.ok, null).show();
            } else if (which == 2) {
                Opener.external(this, zip, true);
            } else {
                saveCopyToDownloads();
            }
        }).show();
    }

    // ------------------------------------------------------------------ item actions

    private void askSearch() {
        final android.widget.EditText q = Ui.edit(this, getString(R.string.zip_search_hint), query);
        new Dlg(this).setTitle(R.string.zip_search_hint).setView(q)
                .setPositiveButton(android.R.string.search_go, (d, w) -> {
                    query = q.getText().toString().trim().toLowerCase(Locale.ROOT);
                    show();
                })
                .setNegativeButton(R.string.cancel, (d, w) -> {
                    if (!query.isEmpty()) {
                        query = "";
                        show();
                    }
                })
                .show();
    }

    private void itemMenu(final Node n) {
        final File parent = SaveTarget.extractBase(this, zip);
        String[] items = n.dir
                ? new String[]{getString(R.string.zip_item_open), getString(R.string.zip_item_copy),
                        getString(R.string.zip_item_select)}
                : new String[]{getString(R.string.zip_item_preview), getString(R.string.zip_item_copy),
                        getString(R.string.zip_item_share), getString(R.string.fm_open_with),
                        getString(R.string.zip_item_details), getString(R.string.zip_item_select)};
        new Dlg(this).setTitle(n.name).setItems(items, (d, which) -> {
            String pick = items[which];
            if (pick.equals(getString(R.string.zip_item_open))) {
                cur = n.path;
                query = "";
                show();
            } else if (pick.equals(getString(R.string.zip_item_preview))) {
                preview(n);
            } else if (pick.equals(getString(R.string.zip_item_copy))) {
                if (parent == null) return;
                final Set<String> one = new HashSet<>();
                one.add(n.path);
                destinationMenu(R.string.zip_copy_to, parent, dest -> extract(dest, one, !n.dir));
            } else if (pick.equals(getString(R.string.zip_item_share))) {
                exportEntry(n, true);
            } else if (pick.equals(getString(R.string.fm_open_with))) {
                exportEntry(n, false);
            } else if (pick.equals(getString(R.string.zip_item_details))) {
                details(n);
            } else {
                toggle(n);
            }
        }).show();
    }

    /** Most an entry may take in the cache: whatever space the device has left, minus a safety margin. */
    private long cacheRoom() {
        return Math.max(0L, getCacheDir().getUsableSpace() - 128L * 1024 * 1024);
    }

    /** Unpacks one entry into the cache, then shares it or hands it to another app. */
    private void exportEntry(final Node n, final boolean share) {
        if (n.size > cacheRoom()) {
            Flash.auto(this, R.string.zip_too_big);
            return;
        }
        loading.setVisibility(View.VISIBLE);
        io.execute(() -> {
            File out = null;
            int err = 0;
            try {
                out = unpackToCache(n);
            } catch (Arc.Unsupported e) {
                err = lockedOrUnsupported(e, () -> exportEntry(n, share));
            } catch (Exception e) {
                err = R.string.zip_failed;
            }
            if (err == -1) return;
            final File f = out;
            final int ferr = err;
            ui.post(() -> {
                if (destroyed) return;
                loading.setVisibility(View.INVISIBLE);
                if (f == null) Flash.auto(this, ferr != 0 ? ferr : R.string.zip_failed);
                else if (share) Opener.share(this, f);
                else Opener.external(this, f, true);
            });
        });
    }

    private File unpackToCache(Node n) throws IOException {
        File dir = new File(getCacheDir(), "zipview/" + System.nanoTime());
        if (!dir.mkdirs()) throw new IOException("mkdir");
        File out = new File(dir, safeName(n.name));
        arc.copyTo(n.item, out, cacheRoom(), null);
        return out;
    }

    private void details(Node n) {
        String crc = n.item != null && n.item.crc >= 0 ? String.format(Locale.US, "%08X", n.item.crc) : "—";
        String method = n.item != null && !n.item.method.isEmpty()
                ? (n.item.method.equals("Store") ? getString(R.string.zip_stored) : n.item.method) : "—";
        long packed = n.packed;
        int ratio = n.size > 0 && packed > 0 ? (int) Math.round(100.0 - packed * 100.0 / n.size) : 0;
        new Dlg(this).setTitle(n.name)
                .setMessage(getString(R.string.zip_detail_body, "/" + n.path, Fmt.size(n.size), Fmt.size(packed),
                        Math.max(0, ratio), n.time > 0 ? Fmt.date(n.time) : "—", method, crc))
                .setPositiveButton(android.R.string.ok, null).show();
    }

    // ------------------------------------------------------------------ preview

    private void preview(final Node n) {
        if (n.size > cacheRoom()) {
            Flash.auto(this, R.string.zip_too_big);
            return;
        }
        loading.setVisibility(View.VISIBLE);
        io.execute(() -> {
            File out = null;
            int err = 0;
            try {
                out = unpackToCache(n);
            } catch (Arc.Unsupported e) {
                err = lockedOrUnsupported(e, () -> preview(n));
            } catch (Exception e) {
                err = R.string.zip_failed;
            }
            if (err == -1) return;
            final File f = out;
            final int ferr = err;
            ui.post(() -> {
                if (destroyed) return;
                loading.setVisibility(View.INVISIBLE);
                if (ferr != 0 || f == null) {
                    Flash.auto(this, ferr != 0 ? ferr : R.string.zip_failed);
                } else {
                    Opener.open(this, f);
                }
            });
        });
    }

    private static String safeName(String n) {
        String s = n.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_").trim();
        if (s.isEmpty() || s.equals(".") || s.equals("..")) s = "file";
        return s;
    }

    // ------------------------------------------------------------------ extraction

    private void chooseDestination() {
        final File parent = SaveTarget.extractBase(this, zip);
        if (parent == null) return;
        final Set<String> sel = new HashSet<>(selected);
        destinationMenu(R.string.zip_dest_title, parent, dest -> extract(dest, sel, false));
    }

    interface Dest {
        void to(File dir);
    }

    /** Where to put the files: next to the archive, a new folder named after it, Downloads, or any folder. */
    private void destinationMenu(int titleRes, final File parent, final Dest d) {
        final File dl = android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS);
        String[] items = {getString(R.string.zip_dest_here), getString(R.string.zip_dest_folder),
                getString(R.string.zip_dest_download), getString(R.string.zip_dest_pick)};
        Dlg sheetDlg = new Dlg(this);
        sheetDlg.setTitle(titleRes);
        sheetDlg.setMessage(zip.getName());
        sheetDlg.setItems(items, new int[]{R.drawable.ic_folder, R.drawable.ic_add, R.drawable.ic_download, R.drawable.ic_open}, (dlg, which) -> {
            if (which == 0) d.to(parent);
            else if (which == 1) d.to(unique(parent, stripExt(zip.getName())));
            else if (which == 2) d.to(dl);
            else pickFolder(parent, d);
        });
        sheetDlg.show();
    }

    private AlertDialog pickDialog;

    /** A small folder browser: go into folders, go up, then choose the current one. */
    private void pickFolder(final File start, final Dest d) {
        try {
            io.execute(() -> {   // listing a big or removable folder can block: never on the UI thread
                final File[] kids = start.listFiles(f -> f.isDirectory() && !f.getName().startsWith("."));
                final List<File> dirs = new ArrayList<>();
                if (kids != null) Collections.addAll(dirs, kids);
                Collections.sort(dirs, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
                ui.post(() -> {
                    if (destroyed || isFinishing() || isDestroyed()) return;
                    showPickDialog(start, d, dirs);
                });
            });
        } catch (java.util.concurrent.RejectedExecutionException ignored) {
        }
    }

    private void showPickDialog(final File start, final Dest d, final List<File> dirs) {
        if (pickDialog != null) {
            try {
                pickDialog.dismiss();
            } catch (Exception ignored) {
            }
        }
        final File up = start.getParentFile();
        final boolean canUp = up != null && up.canRead();
        List<String> names = new ArrayList<>();
        if (canUp) names.add(getString(R.string.zip_pick_up));
        for (File f : dirs) names.add(f.getName());
        pickDialog = new Dlg(this).setTitle(start.getAbsolutePath())
                .setItems(names.toArray(new String[0]), (dlg, which) -> {
                    int idx = canUp ? which - 1 : which;
                    pickFolder(idx < 0 ? up : dirs.get(idx), d);
                })
                .setPositiveButton(R.string.zip_pick_here, (dlg, w) -> d.to(start))
                .setNegativeButton(R.string.cancel, null)
                .create();
        pickDialog.show();
    }

    private static String stripExt(String n) {
        int i = n.lastIndexOf('.');
        return i > 0 ? n.substring(0, i) : n;
    }

    private static File uniqueFile(File dir, String name) {
        File f = new File(dir, name);
        if (!f.exists()) return f;
        int dot = name.lastIndexOf('.');
        String base = dot > 0 ? name.substring(0, dot) : name;
        String ext = dot > 0 ? name.substring(dot) : "";
        int i = 2;
        while (f.exists()) f = new File(dir, base + " (" + (i++) + ")" + ext);
        return f;
    }

    private static File unique(File parent, String base) {
        File f = new File(parent, base);
        int i = 2;
        while (f.exists()) f = new File(parent, base + " (" + (i++) + ")");
        return f;
    }

    private boolean wanted(String name, Set<String> sel) {
        if (sel.isEmpty()) return true;
        for (String s : sel) {
            if (s.endsWith("/") ? name.startsWith(s) : name.equals(s)) return true;
        }
        return false;
    }

    private void extract(final File dest, final Set<String> sel, final boolean flat) {
        cancel[0] = false;
        showBusy();
        final long[] totalBytes = {0};
        final long[] done = {0};
        final int[] files = {0};
        final int[] filesDone = {0};
        final long[] lastPost = {0};
        final int[] lastPct = {-2};
        final String[] cur = {""};
        final Runnable report = () -> {
            int pct = totalBytes[0] > 0 ? (int) Math.min(99, done[0] * 100 / totalBytes[0])
                    : files[0] > 0 ? Math.min(99, filesDone[0] * 100 / files[0]) : -1;
            long now = System.currentTimeMillis();
            if (pct != lastPct[0] || now - lastPost[0] > 150) {
                lastPct[0] = pct;
                lastPost[0] = now;
                pushProgress(pct, cur[0]);
            }
        };
        io.execute(() -> {
            int count = 0;
            int err = 0;
            String errText = null;
            final int[] counter = {0};
            try {
                if (!dest.exists() && !dest.mkdirs()) throw new IOException(getString(R.string.fm_err_mkdir, dest.getName()));
                final String root = dest.getCanonicalPath() + File.separator;
                // size of what will be written, so the dialog can show a real percentage
                for (Arc.Item pe : arc.items) {
                    if (pe.dir || !wanted(pe.name, sel)) continue;
                    files[0]++;
                    if (pe.size > 0) totalBytes[0] += pe.size;
                }
                final long room = Math.max(0L, dest.getUsableSpace() - 64L * 1024 * 1024);
                if (totalBytes[0] > room) throw new IOException(getString(R.string.zip_no_space, Fmt.size(totalBytes[0]), Fmt.size(room)));
                final long[] written = {0};
                final ZipWriter.Sink sink = new ZipWriter.Sink() {
                    @Override
                    public void bytes(long b) {
                        done[0] += b;
                        report.run();
                    }

                    @Override
                    public boolean cancelled() {
                        return cancel[0];
                    }
                };
                arc.walk(it -> wanted(it.name, sel), (it, in) -> {
                    if (cancel[0]) throw new IOException("cancelled");
                    String name = it.name;
                    if (flat) name = safeName(name.substring(name.lastIndexOf('/') + 1));
                    File out = flat ? uniqueFile(dest, name) : new File(dest, name);
                    if (!out.getCanonicalPath().startsWith(root)) throw new IOException(getString(R.string.fm_err_zip_unsafe));
                    File p = out.getParentFile();
                    if (p != null) p.mkdirs();
                    cur[0] = out.getName();
                    report.run();
                    written[0] += Arc.copy(in, out, Math.max(0, room - written[0]), sink);
                    if (it.time > 0) //noinspection ResultOfMethodCallIgnored
                        out.setLastModified(it.time);
                    filesDone[0]++;
                    counter[0]++;
                });
                if (!flat) {   // folders (also the empty ones) as they were in the archive
                    for (Arc.Item di : arc.items) {
                        if (!di.dir || !wanted(di.name, sel)) continue;
                        File d = new File(dest, di.name);
                        if (d.getCanonicalPath().startsWith(root)) //noinspection ResultOfMethodCallIgnored
                            d.mkdirs();
                    }
                }
                count = counter[0];
            } catch (Arc.Unsupported e) {
                err = lockedOrUnsupported(e, () -> extract(dest, sel, flat));
            } catch (IOException e) {
                if (cancel[0]) err = R.string.fm_cancelled;
                else errText = e.getMessage() == null ? getString(R.string.zip_failed) : e.getMessage();
            } catch (RuntimeException e) {
                err = R.string.zip_failed;
            }
            if (err == -1) return;
            final int fc = counter[0];
            final int ferr = err;
            final String ftext = errText;
            ui.post(() -> {
                if (destroyed) return;
                hideBusy();
                String msg = ferr != 0 ? getString(ferr)
                        : ftext != null ? ftext
                        : getResources().getQuantityString(R.plurals.zip_extracted_to, (int) (fc), fc, dest.getName());
                if (ferr == 0 && ftext == null) {
                    selected.clear();
                    refreshChrome();
                    new Dlg(this).setTitle(R.string.zip_done_title).setMessage(msg)
                            .setPositiveButton(R.string.zip_item_open, (d, w) -> {
                                android.content.Intent i = new android.content.Intent(this, FileManagerActivity.class);
                                i.putExtra("path", dest.getAbsolutePath());
                                startActivity(i);
                            })
                            .setNegativeButton(android.R.string.ok, null).show();
                } else {
                    Flash.auto(this, msg);
                }
            });
        });
    }

    private BusyBox busyBox;

    private void pushProgress(final int pct, final String name) {
        ui.post(() -> {
            if (destroyed || busyBox == null) return;
            busyBox.setPercent(pct);
            if (name != null && !name.isEmpty()) busyBox.setText(name);
        });
    }

    private void showBusy() {
        hideBusy();
        busyBox = new BusyBox(this, "");
        busyDialog = new Dlg(this).setTitle(R.string.fm_extracting).setView(busyBox.view).setCancelable(false)
                .setNegativeButton(R.string.cancel, (d, w) -> cancel[0] = true).create();
        busyDialog.show();
    }

    private void hideBusy() {
        if (busyDialog != null) {
            try {
                busyDialog.dismiss();
            } catch (Exception ignored) {
            }
            busyDialog = null;
        }
        busyBox = null;
    }

    private static void deleteTree(File f) {
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) deleteTree(k);
        f.delete();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        destroyed = true;
        cancel[0] = true;
        ui.removeCallbacksAndMessages(null);
        io.shutdownNow();
        hideBusy();
        try {
            if (arc != null) arc.close();
        } catch (IOException ignored) {
        }
        if (pickDialog != null) {
            try {
                pickDialog.dismiss();
            } catch (Exception ignored) {
            }
        }
        if (isFinishing() && !inPreviewCache()) deleteTree(new File(getCacheDir(), "zipview"));
    }

    /** True when the archive is only a temporary copy of a file received from another app. */
    private boolean inIncoming() {
        try {
            return zip.getCanonicalPath().startsWith(new File(getCacheDir(), "incoming").getCanonicalPath() + File.separator);
        } catch (IOException e) {
            return false;
        }
    }

    private void saveCopyToDownloads() {
        io.execute(() -> {
            final boolean ok = SaveCopy.toDownloads(this, zip);
            ui.post(() -> {
                if (destroyed) return;
                Flash.auto(this, ok ? R.string.zip_saved_copy : R.string.zip_save_failed);
            });
        });
    }

    /** True when this archive was itself unpacked from another archive (nested zip). */
    private boolean inPreviewCache() {
        try {
            return zip.getCanonicalPath().startsWith(new File(getCacheDir(), "zipview").getCanonicalPath() + File.separator);
        } catch (IOException e) {
            return false;
        }
    }
}
