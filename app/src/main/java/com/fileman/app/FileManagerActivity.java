package com.fileman.app;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.StatFs;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.LruCache;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import androidx.recyclerview.widget.RecyclerView;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.core.content.FileProvider;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.List;
import java.util.Locale;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import android.view.Gravity;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ConcurrentHashMap;

public class FileManagerActivity extends BaseActivity {
    @Override
    protected File aiFolder() {
        return mode == M_DIR && cur != null && cur.isDirectory() ? cur : null;
    }

    @Override
    protected File aiFile() {
        List<File> sel = selection.selectedFiles();
        return sel.size() == 1 && sel.get(0).isFile() ? sel.get(0) : null;
    }

    final FmDelete deletes = new FmDelete(this);
    private final FmMenus menus = new FmMenus(this);
    final FmDetails details = new FmDetails(this);
    final FmDrawer drawer = new FmDrawer(this);
    final FmList rows = new FmList(this);
    final FmThumbs thumbs = new FmThumbs(this);
    final FmSelection selection = new FmSelection(this);
    final FmTasks tasks = new FmTasks(this);
    final FmPaste paste = new FmPaste(this);
    final FmArchive archive = new FmArchive(this);
    final FmImport imports = new FmImport(this);
    private static final int SORT_NAME = 0, SORT_DATE = 1, SORT_SIZE = 2, SORT_TYPE = 3;
    static final int M_DIR = 0, M_SEARCH = 1, M_FAV = 2, M_LARGEST = 3, M_CAT = 4;
    static final int T_DIR = Cats.T_DIR, T_IMG = Cats.T_IMG, T_APK = Cats.T_APK, T_VID = Cats.T_VID,
            T_TXT = Cats.T_TXT;
    private static final int MAX_SEARCH = 300;
    private static final int MAX_LARGEST = 60;
    private static final int MAX_CAT = 400;

    static class Entry {
        final File f;
        final String name;
        final boolean dir;
        final long size;
        final long mod;
        volatile int kids;
        final String ext;
        String dateStr;
        int dateGen;
        String sizeStr, thumbKey, pathStr;
        Entry base;
        boolean selected, pinned, favorite, withParent, hidden;
        int kidsSnap;
        long id;

        private Entry(Entry o) {
            f = o.f;
            name = o.name;
            dir = o.dir;
            size = o.size;
            mod = o.mod;
            ext = o.ext;
            kids = o.kids;
            dateStr = o.dateStr;
            dateGen = o.dateGen;
            sizeStr = o.sizeStr;
            thumbKey = o.thumbKey;
        }

        String path() {
            if (pathStr == null) pathStr = f.getAbsolutePath();
            return pathStr;
        }

        Entry snap(boolean sel, boolean pin, boolean fav, boolean parent) {
            Entry s = new Entry(this);
            s.base = this;
            s.selected = sel;
            s.pinned = pin;
            s.favorite = fav;
            s.withParent = parent;
            s.kidsSnap = kids;
            s.hidden = name.startsWith(".");
            s.pathStr = path();
            long h = 0xcbf29ce484222325L;
            for (int i = 0; i < s.pathStr.length(); i++) h = (h ^ s.pathStr.charAt(i)) * 0x100000001b3L;
            s.id = h;
            return s;
        }

        boolean sameState(Entry live, boolean sel, boolean pin, boolean fav, boolean parent) {
            return base == live && selected == sel && pinned == pin && favorite == fav && withParent == parent
                    && kidsSnap == live.kids;
        }

        Entry(File f) {
            this.f = f;
            this.name = f.getName();
            this.hidden = name.startsWith(".");
            boolean d;
            long m;
            long s;
            try {
                java.nio.file.attribute.BasicFileAttributes a = java.nio.file.Files.readAttributes(
                        f.toPath(), java.nio.file.attribute.BasicFileAttributes.class);
                d = a.isDirectory();
                m = a.lastModifiedTime().toMillis();
                s = a.size();
            } catch (Throwable t) {
                d = f.isDirectory();
                m = f.lastModified();
                s = f.length();
            }
            this.dir = d;
            this.mod = m;
            if (d) {
                size = 0;
                ext = "";
                kids = cachedKids(f.getAbsolutePath(), m);
            } else {
                kids = 0;
                size = s;
                ext = extOf(name);
            }
        }
    }

    static final int KIDS_UNKNOWN = -2;
    private static final LruCache<String, Integer> KIDS_CACHE = new LruCache<>(3000);

    static int cachedKids(String path, long mod) {
        Integer v = KIDS_CACHE.get(path + "|" + mod);
        return v == null ? KIDS_UNKNOWN : v;
    }

    static void cacheKids(String path, long mod, int n) {
        KIDS_CACHE.put(path + "|" + mod, n);
    }

    final ExecutorService io = Bg.interactive(3, "fm-pool");
    private final ExecutorService searchIo = Bg.interactive(4, "fm-search");
    private final android.util.SparseArray<ColorStateList> tints = new android.util.SparseArray<>();

    private ColorStateList tint(int color) {
        ColorStateList t = tints.get(color);
        if (t == null) {
            t = ColorStateList.valueOf(color);
            tints.put(color, t);
        }
        return t;
    }

    final Handler ui = new Handler(Looper.getMainLooper());

    private SharedPreferences prefs;
    int sortMode = SORT_NAME;
    boolean sortDesc = false;
    boolean showHidden = false;

    File cur;
    int mode = M_DIR;
    private boolean lastGranted;
    boolean pick = false;
    boolean pickMulti = false;
    boolean pickDir = false;
    private String[] acceptMimes = null;
    String saveName = null;
    boolean listDenied = false;
    private String query = "";
    private boolean suppressSearch = false;
    private volatile long gen = 0;
    private LiveSync live;
    private volatile boolean quiet;
    private boolean shownDenied;
    private int shownMode = -1;
    private boolean resumedOnce;
    CollapseTitle collapse;
    private SkeletonView skeleton;
    UndoBar undoBar;
    final Set<String> touched = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private final Runnable showSkeleton = new Runnable() {
        @Override
        public void run() {
            if (skeleton != null || !shown.isEmpty() || isFinishing() || isDestroyed()) return;
            skeleton = new SkeletonView(FileManagerActivity.this, 9);
            rows.headers.add(skeleton);
        }
    };

    final List<Entry> shown = new ArrayList<>();
    final Set<String> selected = new LinkedHashSet<>();

    RecyclerView rv;
    TextView titleView, subtitleView, emptyView, selCount, usedPill;
    private ImageButton btnA2, btnRefresh;
    private View loadingBar, selBar, permBanner, crumbScroll;
    private TextView backCrumb;
    private EditText searchView;
    private LinearLayout crumbRow;
    private boolean searchOpen;

    String catKey = Cats.IMG;
    private boolean fromCat = false;

    ActivityResultLauncher<String> importLauncher;
    private final Runnable searchRun = () -> {
        if (query.isEmpty()) return;
        mode = M_SEARCH;
        refresh();
    };

    @Override
    protected void onPostCreate(Bundle savedInstanceState) {
        super.onPostCreate(savedInstanceState);
        collapse = new CollapseTitle(this, rv, titleView);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_files);
        prefs = getSharedPreferences("fm", MODE_PRIVATE);
        sortMode = prefs.getInt("sort", SORT_NAME);
        sortDesc = prefs.getBoolean("desc", false);
        showHidden = Store.showHidden(this);

        titleView = findViewById(R.id.title);
        subtitleView = findViewById(R.id.subtitle);
        emptyView = findViewById(R.id.empty);
        selCount = findViewById(R.id.selCount);
        usedPill = findViewById(R.id.usedPill);
        btnA2 = findViewById(R.id.btnA2);
        btnRefresh = findViewById(R.id.btnRefresh);
        loadingBar = findViewById(R.id.loading);
        selBar = findViewById(R.id.selBar);
        permBanner = findViewById(R.id.permBanner);
        crumbScroll = findViewById(R.id.crumbScroll);
        backCrumb = findViewById(R.id.backCrumb);
        searchView = findViewById(R.id.search);
        findViewById(R.id.searchCancel).setOnClickListener(v -> setSearchOpen(false, true));
        crumbRow = findViewById(R.id.crumbRow);
        rv = findViewById(R.id.list);
        if (loadingBar instanceof ProgressBar) Ui.tint(this, (ProgressBar) loadingBar);

        View listHeader = findViewById(R.id.listHeader);
        headerView = listHeader;
        rows.init(listHeader);
        undoBar = new UndoBar(this);

        drawer.init();

        drawer.bindMenuButton(listHeader);
        action(btnA2, R.drawable.ic_sort, R.string.fm_sort, v -> menus.sortMenu());
        btnRefresh.setImageResource(R.drawable.ic_more);
        btnRefresh.setContentDescription(getString(R.string.more));
        btnRefresh.setOnClickListener(v -> menus.overflowMenu(v));
        usedPill.setOnClickListener(v -> startActivity(new Intent(this, StorageActivity.class)));

        findViewById(R.id.selClose).setOnClickListener(v -> selection.clearSelection());
        findViewById(R.id.selAll).setOnClickListener(v -> selection.selectAll());
        findViewById(R.id.selCopy).setOnClickListener(v -> paste.toClipboard(false));
        findViewById(R.id.selCut).setOnClickListener(v -> paste.toClipboard(true));
        findViewById(R.id.selDelete).setOnClickListener(v -> deletes.deleteSelected());
        findViewById(R.id.selMore).setOnClickListener(v -> menus.moreMenu());
        pick = getIntent().getBooleanExtra("pick", false);
        pickMulti = pick && getIntent().getBooleanExtra("pick_multi", false);
        if (pick) {
            ImageButton done = findViewById(R.id.selCopy);
            done.setImageResource(R.drawable.ic_check);
            done.setContentDescription(getString(R.string.pick_done));
            done.setOnClickListener(v -> finishPick());
            findViewById(R.id.selCut).setVisibility(View.GONE);
            findViewById(R.id.selDelete).setVisibility(View.GONE);
            findViewById(R.id.selMore).setVisibility(View.GONE);
        }
        paste.init();
        listHeader.findViewById(R.id.permGrant).setOnClickListener(v -> Perms.requestAllFiles(this));

        searchView.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                if (suppressSearch) return;
                query = s.toString().trim().toLowerCase(Locale.ROOT);
                ui.removeCallbacks(searchRun);
                if (query.isEmpty()) {
                    if (mode == M_SEARCH) {
                        mode = M_DIR;
                        refresh();
                    }
                } else {
                    ui.postDelayed(searchRun, 220);
                }
            }
        });

        importLauncher = registerForActivityResult(new ActivityResultContracts.GetMultipleContents(),
                uris -> {
                    if (uris != null && !uris.isEmpty()) imports.importUris(uris);
                });

        fmBack = new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                onBack();
            }
        };
        getOnBackPressedDispatcher().addCallback(this, fmBack);

        lastGranted = Perms.hasAllFiles(this);
        File start = null;
        pickDir = getIntent().getBooleanExtra("pick_dir", false);
        saveName = getIntent().getStringExtra("save_name");
        acceptMimes = pick ? getIntent().getStringArrayExtra("mimes") : null;
        if (pick) {
            sortMode = SORT_DATE;
            sortDesc = true;
        }
        String fromIntent = getIntent().getStringExtra("path");
        if (fromIntent != null && new File(fromIntent).isDirectory()) start = new File(fromIntent);
        String last = prefs.getString("last", null);
        if (start == null && lastGranted && last != null && new File(last).isDirectory()) {
            start = new File(last);
        }
        if (start == null) start = defaultRoot();
        cur = start;
        String cat = getIntent().getStringExtra("cat");
        if (cat == null && pick && fromIntent == null) {
            File dl = android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS);
            if (dl != null && dl.isDirectory()) {
                start = dl;
                cur = dl;
            }
        }
        if (cat != null) {
            fromCat = true;
            if (Cats.FAV.equals(cat)) {
                mode = M_FAV;
            } else if (Cats.LARGE.equals(cat)) {
                mode = M_LARGEST;
                cur = defaultRoot();
            } else {
                mode = M_CAT;
                catKey = cat;
                cur = defaultRoot();
            }
        }
        paste.updatePasteBar();
        if (pick || pickDir || saveName != null) {
            toast(pickDir ? R.string.pick_dir_hint : saveName != null ? R.string.pick_save_hint : R.string.pick_hint);
            if (!Perms.hasAllFiles(this)) {
                new Dlg(this).setTitle(R.string.perm_intro_title).setMessage(R.string.perm_intro_body)
                        .setPositiveButton(R.string.perm_allow, (d, w) -> Perms.requestAllFiles(this))
                        .setNegativeButton(R.string.perm_later, null).show();
            }
        }
        refresh();
        boolean picking = pick || pickDir || saveName != null;
        navBar = picking ? null : NavBar.attach(this, getIntent().getBooleanExtra("search", false) ? NavBar.SEARCH : NavBar.FILES);
        buildFab();
        searchView.setOnFocusChangeListener((v, focus) -> {
            if (navBar != null) navBar.setVisibility(focus || !selected.isEmpty() ? View.GONE : View.VISIBLE);
        });
        if (getIntent().getBooleanExtra("search", false)) setSearchOpen(true, true);
    }

    @Override
    protected void onResume() {
        super.onResume();
        ui.postDelayed(() -> {
            if (isFinishing() || isDestroyed()) return;
            if (mode == M_DIR) AutoOrganize.sortDownloadsIfDue(this);
            if (volWatch == null) volWatch = Volumes.watch(this, () -> ui.postDelayed(this::volumesChanged, 700));
        }, 450);
        scheduleTip(25000);
        boolean g = Perms.hasAllFiles(this);
        if (g != lastGranted) {
            lastGranted = g;
            File target = g ? Environment.getExternalStorageDirectory() : appDir();
            navigate(target);
        }
        updatePermBanner();
        if (live == null) {
            live = new LiveSync(this, this::liveRefresh);
            live.setDelta(this::liveDelta);
        }
        if (resumedOnce && (mode == M_DIR || mode == M_CAT || mode == M_FAV)) refresh(true);
        resumedOnce = true;
        updateLive();
    }

    @Override
    protected void onPause() {
        super.onPause();
        ui.removeCallbacks(tipRun);
        if (live != null) live.stop();
        if (undoBar != null) undoBar.finish(true);
    }

    @Override
    protected int tapMode() {
        Intent in = getIntent();
        boolean picking = in != null && (in.getBooleanExtra("pick", false) || in.getBooleanExtra("pick_dir", false));
        return picking ? TapShare.OFF : TapShare.AUTO;
    }

    private void liveDelta(final String dirPath, final Set<String> names) {
        if (isFinishing() || isDestroyed()) return;
        if (tasks.busy != null && tasks.busy.isShowing()) return;
        if (mode != M_DIR || cur == null || !cur.getAbsolutePath().equals(dirPath)) {
            liveRefresh();
            return;
        }
        final long my = gen;
        final File dir = cur;
        final boolean hidden = showHidden;
        final List<String> ns = new ArrayList<>(names);
        io.execute(() -> {
            final Map<String, Entry> upd = new LinkedHashMap<>();
            for (String n : ns) {
                if (n.startsWith(".fmdel-") || (!hidden && n.startsWith("."))) continue;
                File f = new File(dir, n);
                upd.put(f.getAbsolutePath(), f.exists() ? new Entry(f) : null);
            }
            post(() -> {
                if (my != gen || mode != M_DIR || !dir.equals(cur)) return;
                applyDelta(upd);
            });
        });
    }

    void applyDelta(Map<String, Entry> upd) {
        Comparator<Entry> cmp = comparator();
        List<Entry> next = new ArrayList<>(shown);
        boolean changed = false;
        for (Map.Entry<String, Entry> me : upd.entrySet()) {
            String key = me.getKey();
            Entry ne = me.getValue();
            int idx = -1;
            for (int i = 0; i < next.size(); i++) {
                if (next.get(i).path().equals(key)) {
                    idx = i;
                    break;
                }
            }
            if (ne == null) {
                if (idx >= 0) {
                    next.remove(idx);
                    changed = true;
                }
                continue;
            }
            if (idx >= 0) {
                Entry old = next.get(idx);
                if (old.mod == ne.mod && old.size == ne.size && old.dir == ne.dir) continue;
                next.remove(idx);
            }
            int pos = Collections.binarySearch(next, ne, cmp);
            if (pos < 0) pos = -pos - 1;
            next.add(pos, ne);
            changed = true;
        }
        if (!changed) return;
        shown.clear();
        shown.addAll(next);
        Set<String> alive = new LinkedHashSet<>();
        for (Entry e : shown) alive.add(e.path());
        if (!pick) selected.retainAll(alive);
        updateChrome();
        rows.updateEmptyView();
        rows.requestKids();
    }

    private void liveRefresh() {
        if (isFinishing() || isDestroyed()) return;
        if (tasks.busy != null && tasks.busy.isShowing()) return;
        refresh(true);
    }

    private void updateLive() {
        if (live == null) return;
        List<File> dirs = new ArrayList<>();
        boolean media = false;
        switch (mode) {
            case M_DIR:
                if (cur != null) dirs.add(cur);
                break;
            case M_FAV:
                for (String fp : Store.favorites(this)) {
                    File par = new File(fp).getParentFile();
                    if (par != null) dirs.add(par);
                    if (dirs.size() >= 40) break;
                }
                break;
            case M_CAT:
                media = true;
                if (cur != null) dirs.add(cur);
                dirs.add(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS));
                dirs.add(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM));
                dirs.add(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES));
                dirs.add(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES));
                dirs.add(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC));
                dirs.add(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS));
                break;
            default:
                live.stop();
                return;
        }
        live.watch(dirs, media);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (volWatch != null) {
            try {
                unregisterReceiver(volWatch);
            } catch (Exception ignored) {
            }
            volWatch = null;
        }
        if (undoBar != null) undoBar.finish(true);
        if (live != null) live.stop();
        tasks.stop();
        ui.removeCallbacksAndMessages(null);
        io.shutdownNow();
        searchIo.shutdownNow();
        thumbs.shutdown();
        rows.shutdown();
    }

    private void action(ImageButton b, int icon, int desc, View.OnClickListener l) {
        b.setImageResource(icon);
        b.setContentDescription(getString(desc));
        b.setVisibility(View.VISIBLE);
        b.setOnClickListener(l);
    }

    void post(Runnable r) {
        ui.post(() -> {
            if (!isFinishing() && !isDestroyed()) r.run();
        });
    }

    void toast(int res) {
        Flash.auto(this, res);
    }

    void toast(String s) {
        Flash.auto(this, s);
    }

    private void loading(boolean on) {
        if (on && quiet) return;
        loadingBar.setVisibility(View.INVISIBLE);
        if (!on) searching(false);
        ui.removeCallbacks(showSkeleton);
        if (on) {
            if (shown.isEmpty()) ui.postDelayed(showSkeleton, 150);
        } else if (skeleton != null) {
            rows.headers.remove(skeleton);
            skeleton = null;
        }
    }

    private File appDir() {
        File d = getExternalFilesDir(null);
        if (d == null) d = getFilesDir();
        return d;
    }

    File defaultRoot() {
        return Perms.hasAllFiles(this) ? Environment.getExternalStorageDirectory() : appDir();
    }

    List<File> sdRoots() {
        return Volumes.roots(this);
    }

    private final Runnable tipRun = () -> Assistant.suggest(this, new Assistant.Host() {
        @Override
        public void openCategory(String key) {
            selection.clearSelectionQuiet();
            mode = M_CAT;
            catKey = key;
            cur = defaultRoot();
            refresh();
        }

        @Override
        public void addFavorite(String path) {
            Set<String> s = favs();
            s.add(path);
            Store.setFavorites(FileManagerActivity.this, s);
            toast(R.string.fm_favorited);
        }

        @Override
        public boolean isFavorite(String path) {
            return favs().contains(path);
        }

        @Override
        public void openFolder(String path) {
            navigate(new File(path));
        }

        @Override
        public void openSmart(String mode) {
            startActivity(new Intent(FileManagerActivity.this, SmartActivity.class)
                    .putExtra(SmartActivity.EXTRA, mode));
        }

        @Override
        public void openShare() {
            startActivity(new Intent(FileManagerActivity.this, ShareActivity.class));
        }
    });

    void scheduleTip(long delay) {
        ui.removeCallbacks(tipRun);
        if (Assistant.enabled(this)) ui.postDelayed(tipRun, delay);
    }

    private android.content.BroadcastReceiver volWatch;

    private void volumesChanged() {
        if (isFinishing() || isDestroyed()) return;
        drawer.buildFoldersTab();
        if (mode == M_DIR && cur != null && cur.getAbsolutePath().startsWith("/storage/")
                && !cur.getAbsolutePath().startsWith("/storage/emulated")) {
            File root = cur;
            while (root.getParentFile() != null && !"/storage".equals(root.getParentFile().getAbsolutePath())) {
                root = root.getParentFile();
            }
            if (!root.exists() || root.listFiles() == null) {
                toast(R.string.fm_usb_out);
                navigate(defaultRoot());
            }
        }
    }

    private boolean isVolumeRoot(File f) {
        if (f.equals(Environment.getExternalStorageDirectory()) || f.equals(appDir())) return true;
        for (File r : sdRoots()) if (r.equals(f)) return true;
        return f.getParentFile() == null;
    }

    private static boolean isInside(File child, File parent) {
        String c = child.getAbsolutePath();
        String p = parent.getAbsolutePath();
        return c.equals(p) || c.startsWith(p.endsWith("/") ? p : p + "/");
    }

    void navigate(File dir) {
        navigate(dir, true);
    }

    void navigate(File dir, boolean forward) {
        if (rv != null && mode == M_DIR && cur != null && !dir.equals(cur)) Motion.pageIn(rv, forward);
        if (!pick) selection.clearSelectionQuiet();
        ui.removeCallbacks(searchRun);
        suppressSearch = true;
        searchView.setText("");
        suppressSearch = false;
        query = "";
        mode = M_DIR;
        cur = dir;
        Assistant.log(this, "visit", 1, dir.getAbsolutePath());
        prefs.edit().putString("last", dir.getAbsolutePath()).apply();
        if (!isVolumeRoot(dir)) Store.addRecentPlace(this, dir.getAbsolutePath());
        refresh();
    }

    @Override
    protected void onNewIntent(android.content.Intent intent) {
        super.onNewIntent(intent);
        if (pick || pickDir || saveName != null || intent == null) return;
        boolean s = intent.getBooleanExtra("search", false);
        if (navBar != null) NavBar.select(navBar, this, s ? NavBar.SEARCH : NavBar.FILES);
        tabSwitch(s);
    }

    void tabSwitch(boolean search) {
        setSearchOpen(search, search, true);
    }

    private void setSearchOpen(boolean open, boolean focus) {
        setSearchOpen(open, focus, false);
    }

    private void setSearchOpen(boolean open, boolean focus, boolean keepScroll) {
        searchOpen = open;
        searchView.setVisibility(open && selected.isEmpty() ? View.VISIBLE : View.GONE);
        if (open && !keepScroll) rv.scrollToPosition(0);
        android.view.inputmethod.InputMethodManager imm = (android.view.inputmethod.InputMethodManager)
                getSystemService(Context.INPUT_METHOD_SERVICE);
        if (open && focus) {
            searchView.requestFocus();
            ui.postDelayed(() -> {
                if (imm != null) imm.showSoftInput(searchView, 0);
            }, 150);
        } else if (!open) {
            if (imm != null) imm.hideSoftInputFromWindow(searchView.getWindowToken(), 0);
            searchView.clearFocus();
            if (!searchView.getText().toString().isEmpty()) searchView.setText("");
        }
        applySearchLayout();
    }

    private void applySearchLayout() {
        if (headerView == null) return;
        View more = headerView.findViewById(R.id.btnRefresh);
        int v = searchOpen && selected.isEmpty() ? View.GONE : View.VISIBLE;
        if (more != null && more.getParent() instanceof View) ((View) more.getParent()).setVisibility(v);
        View title = headerView.findViewById(R.id.title);
        if (title != null && title.getParent() instanceof View) ((View) title.getParent()).setVisibility(v);
    }

    private OnBackPressedCallback fmBack;

    private File backFor;
    private boolean backOk;

    @Override
    protected void syncBack() {
        try {
            if (fmBack == null) return;
            boolean busy = !(pick || pickDir || saveName != null)
                    || drawer.isOpen() || searchOpen || searchView.hasFocus()
                    || !selected.isEmpty() || mode != M_DIR || !query.isEmpty();
            if (!busy && !isVolumeRoot(cur)) {
                if (backFor != cur) {
                    File p = cur.getParentFile();
                    backOk = p != null && p.canRead();
                    backFor = cur;
                }
                busy = backOk;
            }
            fmBack.setEnabled(busy);
        } catch (Throwable ignored) {
        }
    }

    private void onBack() {
        if (drawer.isOpen()) {
            drawer.close();
            return;
        }
        if (searchOpen && selected.isEmpty()) {
            setSearchOpen(false, false);
            return;
        }
        if (searchView.hasFocus()) {
            android.view.inputmethod.InputMethodManager imm = (android.view.inputmethod.InputMethodManager)
                    getSystemService(Context.INPUT_METHOD_SERVICE);
            androidx.core.view.WindowInsetsCompat wi = androidx.core.view.ViewCompat.getRootWindowInsets(searchView);
            boolean keyboardUp = wi != null && wi.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime());
            if (keyboardUp) {
                if (imm != null) imm.hideSoftInputFromWindow(searchView.getWindowToken(), 0);
                searchView.clearFocus();
                return;
            }
            searchView.clearFocus();
        }
        if (!selected.isEmpty()) {
            selection.clearSelection();
            return;
        }
        if (mode != M_DIR && fromCat && query.isEmpty()) {
            finish();
            return;
        }
        if (mode != M_DIR || !query.isEmpty()) {
            navigate(cur);
            return;
        }
        if (!isVolumeRoot(cur)) {
            File p = cur.getParentFile();
            if (p != null && p.canRead()) {
                navigate(p, false);
                return;
            }
        }
        if (!(pick || pickDir || saveName != null)) {
            NavBar.home(this);
            return;
        }
        finish();
    }

    private String crumbKey, storageKey;
    private long storageAt = 0;

    void refresh() {
        refresh(false);
    }

    void refresh(boolean silent) {
        quiet = silent;
        storageAt = 0;
        switch (mode) {
            case M_SEARCH:
                runSearch();
                break;
            case M_FAV:
                showFavorites();
                break;
            case M_LARGEST:
                showLargest();
                break;
            case M_CAT:
                showCategory();
                break;
            default:
                load();
                break;
        }
        updateChrome();
        if (!silent) updateLive();
    }

    private Comparator<Entry> comparator() {
        final int m = sortMode;
        final boolean d = sortDesc;
        final Set<String> pinned = Store.pins(this);
        return (a, b) -> {
            boolean pa = pinned.contains(a.path());
            boolean pb = pinned.contains(b.path());
            if (pa != pb) return pa ? -1 : 1;
            if (a.dir != b.dir) return a.dir ? -1 : 1;
            int r;
            switch (m) {
                case SORT_DATE:
                    r = Long.compare(a.mod, b.mod);
                    break;
                case SORT_SIZE:
                    r = Long.compare(a.size, b.size);
                    break;
                case SORT_TYPE:
                    r = a.ext.compareTo(b.ext);
                    if (r == 0) r = a.name.compareToIgnoreCase(b.name);
                    break;
                default:
                    r = a.name.compareToIgnoreCase(b.name);
                    break;
            }
            return d ? -r : r;
        };
    }

    private final Map<String, List<Entry>> dirCache = new LinkedHashMap<String, List<Entry>>(8, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, List<FileManagerActivity.Entry>> e) {
            return size() > 8;
        }
    };

    private void load() {
        final long my = ++gen;
        final File dir = cur;
        final String cacheKey = dir.getAbsolutePath() + "|" + showHidden;
        if (!quiet) {
            List<Entry> cached = dirCache.get(cacheKey);
            if (cached != null) {
                listDenied = false;
                setShown(new ArrayList<>(cached));
                quiet = true;
            }
        }
        final Map<String, Entry> prev = new HashMap<>();
        if (quiet && shownMode == mode) for (Entry e : shown) prev.put(e.f.getAbsolutePath(), e);
        loading(true);
        io.execute(() -> {
            File[] arr = dir.listFiles();
            final boolean denied = arr == null;
            final List<Entry> out = new ArrayList<>();
            if (arr != null) {
                for (File f : arr) {
                    if (f.getName().startsWith(".fmdel-") || (!showHidden && f.getName().startsWith("."))) continue;
                    Entry ne = new Entry(f);
                    Entry old = prev.get(f.getAbsolutePath());
                    boolean unchanged = old != null && old.mod == ne.mod && old.dir == ne.dir && (old.dir || old.size == ne.size);
                    out.add(unchanged ? old : ne);
                }
            }
            Collections.sort(out, comparator());
            post(() -> {
                if (my != gen) return;
                listDenied = denied;
                if (!denied) dirCache.put(cacheKey, new ArrayList<>(out));
                setShown(out);
                loading(false);
            });
        });
    }

    private void runSearch() {
        final long my = ++gen;
        final File dir = cur;
        final String q = query;
        loading(true);
        searching(true);
        io.execute(() -> {
            final ConcurrentHashMap<String, Entry> found = new ConcurrentHashMap<>();
            List<File> quick = mediaNames(dir, q);
            List<File> own = SmartIndex.names(this, dir.getAbsolutePath(), q, MAX_SEARCH);
            if (own != null) quick.addAll(own);
            for (File f : quick) {
                if (my != gen || found.size() >= MAX_SEARCH) break;
                if (!found.containsKey(f.getAbsolutePath())) found.put(f.getAbsolutePath(), new Entry(f));
            }
            if (!found.isEmpty()) publishSearch(my, found, false);
            walkSearch(dir, q, found, my);
            publishSearch(my, found, true);
        });
    }

    private void publishSearch(final long my, Map<String, Entry> found, final boolean done) {
        if (my != gen) return;
        final List<Entry> res = new ArrayList<>(found.values());
        Collections.sort(res, comparator());
        post(() -> {
            if (my != gen) return;
            listDenied = false;
            if (done) loading(false);
            setShown(res);
            searching(!done);
        });
    }

    private List<File> mediaNames(File dir, String q) {
        List<File> out = new ArrayList<>();
        String like = "%" + q.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
        String base = dir.getAbsolutePath();
        String under = base.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "/%";
        try (android.database.Cursor c = getContentResolver().query(
                android.provider.MediaStore.Files.getContentUri("external"), new String[]{"_data"},
                "_display_name LIKE ? ESCAPE '\\' AND _data LIKE ? ESCAPE '\\'", new String[]{like, under},
                "date_modified DESC")) {
            while (c != null && c.moveToNext() && out.size() < MAX_SEARCH) {
                String p = c.getString(0);
                if (p == null || !p.startsWith(base)) continue;
                if (!showHidden && p.substring(base.length()).contains("/.")) continue;
                File f = new File(p);
                if (f.exists()) out.add(f);
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    private void walkSearch(File root, final String q, final ConcurrentHashMap<String, Entry> found, final long my) {
        final LinkedBlockingQueue<File> queue = new LinkedBlockingQueue<>();
        final AtomicInteger pending = new AtomicInteger(1);
        final AtomicInteger budget = new AtomicInteger(250000);
        final int maxDepth = depthOf(root.getAbsolutePath()) + 14;
        final CountDownLatch readers = new CountDownLatch(4);
        queue.add(root);
        try {
            for (int w = 0; w < 4; w++) {
                searchIo.execute(() -> {
                    try {
                        while (my == gen && found.size() < MAX_SEARCH && budget.get() > 0 && pending.get() > 0) {
                            File d = queue.poll(20, TimeUnit.MILLISECONDS);
                            if (d == null) continue;
                            try {
                                File[] arr = d.listFiles();
                                if (arr == null) continue;
                                for (File f : arr) {
                                    if (my != gen || found.size() >= MAX_SEARCH) break;
                                    String n = f.getName();
                                    if (n.startsWith(".fmdel-") || (!showHidden && n.startsWith("."))) continue;
                                    budget.decrementAndGet();
                                    if (n.toLowerCase(Locale.ROOT).contains(q) && !found.containsKey(f.getAbsolutePath())) {
                                        found.put(f.getAbsolutePath(), new Entry(f));
                                    }
                                    if (f.isDirectory() && !isLink(f) && depthOf(f.getPath()) <= maxDepth) {
                                        pending.incrementAndGet();
                                        queue.add(f);
                                    }
                                }
                            } finally {
                                pending.decrementAndGet();
                            }
                        }
                    } catch (InterruptedException ignored) {
                    } finally {
                        readers.countDown();
                    }
                });
            }
            int last = found.size();
            while (!readers.await(300, TimeUnit.MILLISECONDS)) {
                if (my != gen) return;
                if (found.size() != last) {
                    last = found.size();
                    publishSearch(my, found, false);
                }
            }
        } catch (InterruptedException | java.util.concurrent.RejectedExecutionException ignored) {
        }
    }

    private static int depthOf(String path) {
        int n = 0;
        for (int i = 0; i < path.length(); i++) if (path.charAt(i) == '/') n++;
        return n;
    }

    private View searchRadar, searchPill;
    private AirView radarView;

    private void searching(boolean on) {
        if (rv == null || !(rv.getParent() instanceof FrameLayout)) return;
        if (!on || mode != M_SEARCH) {
            if (searchRadar != null) {
                radarView.stop();
                searchRadar.setVisibility(View.GONE);
                searchPill.setVisibility(View.GONE);
            }
            return;
        }
        if (searchRadar == null) buildSearchBadges((FrameLayout) rv.getParent());
        boolean nothingYet = shown.isEmpty();
        searchRadar.setVisibility(nothingYet ? View.VISIBLE : View.GONE);
        searchPill.setVisibility(nothingYet ? View.GONE : View.VISIBLE);
        if (nothingYet) {
            emptyView.setVisibility(View.GONE);
            radarView.start();
        } else {
            radarView.stop();
        }
    }

    private void buildSearchBadges(FrameLayout host) {
        LinearLayout radar = new LinearLayout(this);
        radar.setOrientation(LinearLayout.VERTICAL);
        radar.setGravity(Gravity.CENTER_HORIZONTAL);
        radarView = new AirView(this);
        int accent = Ui.color(this, R.color.accent);
        radarView.palette(accent, accent, 0xFFFFFFFF);
        radarView.disc(0.34f);
        radarView.icon(R.drawable.ic_search);
        radarView.setMode(AirView.IDLE);
        radar.addView(radarView, new LinearLayout.LayoutParams(Ui.dp(this, 176), Ui.dp(this, 176)));
        TextView t = new TextView(this);
        t.setText(R.string.search_running);
        t.setTextSize(16);
        t.setTextColor(Ui.color(this, R.color.text_secondary));
        t.setGravity(Gravity.CENTER);
        radar.addView(t);
        host.addView(radar, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP));
        ((FrameLayout.LayoutParams) radar.getLayoutParams()).topMargin = Ui.dp(this, 190);
        searchRadar = radar;

        LinearLayout pill = new LinearLayout(this);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setPadding(Ui.dp(this, 14), Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 8));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Ui.color(this, R.color.surface_high));
        bg.setCornerRadius(Ui.dp(this, 100));
        pill.setBackground(bg);
        pill.setElevation(Ui.dp(this, 6));
        SpinnerView spin = new SpinnerView(this);
        spin.setColor(Ui.color(this, R.color.text_secondary));
        pill.addView(spin, new LinearLayout.LayoutParams(Ui.dp(this, 16), Ui.dp(this, 16)));
        TextView pt = new TextView(this);
        pt.setText(R.string.search_running);
        pt.setTextSize(14);
        pt.setTextColor(Ui.color(this, R.color.text_primary));
        pt.setPaddingRelative(Ui.dp(this, 8), 0, 0, 0);
        pill.addView(pt);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        lp.bottomMargin = Edges.barClearance(this);
        host.addView(pill, lp);
        searchPill = pill;
    }

    private void showFavorites() {
        final long my = ++gen;
        loading(true);
        final Set<String> favs = Store.favorites(this);
        io.execute(() -> {
            List<Entry> out = new ArrayList<>();
            for (String p : favs) {
                File f = new File(p);
                if (f.exists()) out.add(new Entry(f));
            }
            Collections.sort(out, comparator());
            final List<Entry> res = out;
            post(() -> {
                if (my != gen) return;
                listDenied = false;
                setShown(res);
                loading(false);
            });
        });
    }

    private void showLargest() {
        final long my = ++gen;
        final File dir = cur;
        loading(true);
        io.execute(() -> {
            PriorityQueue<Entry> heap = new PriorityQueue<>(MAX_LARGEST + 1, (a, b) -> Long.compare(a.size, b.size));
            int[] budget = {250000};
            walkLargest(dir, heap, budget, my, 0);
            final List<Entry> res = new ArrayList<>(heap);
            Collections.sort(res, (a, b) -> Long.compare(b.size, a.size));
            post(() -> {
                if (my != gen) return;
                listDenied = false;
                setShown(res);
                loading(false);
            });
        });
    }

    private void walkLargest(File dir, PriorityQueue<Entry> heap, int[] budget, long my, int depth) {
        if (my != gen || budget[0] <= 0 || depth > 20) return;
        File[] arr = dir.listFiles();
        if (arr == null) return;
        for (File f : arr) {
            if (my != gen || budget[0] <= 0) return;
            if (f.getName().startsWith(".fmdel-") || (!showHidden && f.getName().startsWith("."))) continue;
            budget[0]--;
            if (f.isDirectory()) {
                if (!isLink(f)) walkLargest(f, heap, budget, my, depth + 1);
            } else {
                long len = f.length();
                if (heap.size() < MAX_LARGEST || len > heap.peek().size) {
                    heap.add(new Entry(f));
                    if (heap.size() > MAX_LARGEST) heap.poll();
                }
            }
        }
    }

    private void showCategory() {
        final long my = ++gen;
        final File dir = cur;
        final String cat = catKey;
        loading(true);
        io.execute(() -> {
            int cap = Cats.RECENT.equals(cat) ? 100 : MAX_CAT;
            PriorityQueue<Cats.Hit> heap = new PriorityQueue<>(cap + 1, Cats.HIT_OLDEST);
            int[] budget = {250000};
            walkCat(dir, cat, heap, cap, budget, my, 0);
            List<Cats.Hit> files = new ArrayList<>(heap);
            Collections.sort(files, Cats.HIT_NEWEST);
            final List<Entry> res = new ArrayList<>();
            for (Cats.Hit h : files) res.add(new Entry(h.f));
            post(() -> {
                if (my != gen) return;
                listDenied = false;
                setShown(res);
                loading(false);
            });
        });
    }

    private void walkCat(File dir, String cat, PriorityQueue<Cats.Hit> heap, int cap, int[] budget, long my, int depth) {
        if (my != gen || budget[0] <= 0 || depth > 20) return;
        File[] arr = dir.listFiles();
        if (arr == null) return;
        for (File f : arr) {
            if (my != gen || budget[0] <= 0) return;
            String n = f.getName();
            if (n.startsWith(".fmdel-") || (!showHidden && n.startsWith("."))) continue;
            if (depth == 0 && n.equals("Android")) continue;
            budget[0]--;
            if (f.isDirectory()) {
                if (!isLink(f)) walkCat(f, cat, heap, cap, budget, my, depth + 1);
            } else if ((Cats.RECENT.equals(cat) || Cats.matches(cat, extOf(n))) && accepts(f)) {
                long mod = f.lastModified();
                if (heap.size() < cap || mod > heap.peek().mod) {
                    heap.add(new Cats.Hit(f));
                    if (heap.size() > cap) heap.poll();
                }
            }
        }
    }

    private boolean sameList(List<Entry> a, List<Entry> b) {
        if (a.size() != b.size()) return false;
        for (int i = 0; i < a.size(); i++) {
            Entry x = a.get(i);
            Entry y = b.get(i);
            if (!x.f.equals(y.f) || x.mod != y.mod || x.size != y.size || x.dir != y.dir) return false;
        }
        return true;
    }

    private boolean accepts(File f) {
        if (acceptMimes == null || f.isDirectory()) return true;
        String m = Cats.mimeOf(f);
        for (String a : acceptMimes) {
            if (a == null || a.isEmpty() || a.equals("*/*") || a.equals("*")) return true;
            if (a.endsWith("/*")) {
                if (m.startsWith(a.substring(0, a.length() - 1))) return true;
            } else if (a.equalsIgnoreCase(m)) {
                return true;
            }
        }
        return false;
    }

    private List<Entry> onlyAccepted(List<Entry> list) {
        if (acceptMimes == null) return list;
        List<Entry> out = new ArrayList<>(list.size());
        for (Entry e : list) if (accepts(e.f)) out.add(e);
        return out;
    }

    private void setShown(List<Entry> list) {
        list = onlyAccepted(list);
        int prevMode = shownMode;
        boolean same = sameList(shown, list) && shownDenied == listDenied && prevMode == mode;
        shownDenied = listDenied;
        shownMode = mode;
        if (quiet && same) return;
        String key = mode + "|" + (cur == null ? "" : cur.getAbsolutePath()) + "|" + (mode == M_CAT ? catKey : "")
                + "|" + (mode == M_SEARCH ? query : "");
        if (!key.equals(rows.shownKey)) {
            rows.shownKey = key;
            rows.hardReplace = true;
        }
        shown.clear();
        shown.addAll(list);
        Set<String> alive = new LinkedHashSet<>();
        for (Entry e : shown) alive.add(e.path());
        if (!pick) selected.retainAll(alive);
        updateChrome();
        rows.updateEmptyView();
        rows.requestKids();
    }

    private String folderLabel(File f) {
        if (f.equals(Environment.getExternalStorageDirectory())) return getString(R.string.fm_internal);
        String n = f.getName();
        return n.isEmpty() ? "/" : n;
    }

    void updateChrome() {
        switch (mode) {
            case M_SEARCH:
                titleView.setText(getString(R.string.fm_search_results, shown.size()));
                setSubtitle(cur.getAbsolutePath());
                break;
            case M_FAV:
                titleView.setText(R.string.fm_favorites);
                setSubtitle(null);
                break;
            case M_LARGEST:
                titleView.setText(R.string.fm_largest);
                setSubtitle(cur.getAbsolutePath());
                break;
            case M_CAT:
                titleView.setText(Cats.titleOf(catKey));
                setSubtitle(shown.isEmpty() ? null
                        : getResources().getQuantityString(R.plurals.fm_n_files, (int) (shown.size()), shown.size()));
                break;
            default:
                titleView.setText(folderLabel(cur));
                setSubtitle(null);
                break;
        }
        boolean dirMode = mode == M_DIR;
        if (backCrumb != null) {
            File up = dirMode && cur != null && !isVolumeRoot(cur) ? cur.getParentFile() : null;
            if (up != null && up.canRead()) {
                final File target = up;
                backCrumb.setText(folderLabel(up));
                backCrumb.setOnClickListener(v -> navigate(target, false));
                backCrumb.setVisibility(View.VISIBLE);
            } else {
                backCrumb.setVisibility(View.INVISIBLE);
            }
        }
        crumbScroll.setVisibility(dirMode ? View.VISIBLE : View.GONE);
        usedPill.setVisibility(dirMode ? View.VISIBLE : View.GONE);
        if (dirMode) {
            String key = cur.getAbsolutePath();
            if (!key.equals(crumbKey)) {
                crumbKey = key;
                buildCrumbs();
            }
            long now = System.currentTimeMillis();
            if (!key.equals(storageKey) || now - storageAt > 15_000) {
                storageKey = key;
                storageAt = now;
                updateStorage();
            }
        }
        boolean sel = !selected.isEmpty();
        if (rows.adapter != null) rows.adapter.setSelectionMode(sel);
        if (fab != null) fab.setVisibility(mode == M_DIR && !sel ? View.VISIBLE : View.GONE);
        if (sel && selBar.getVisibility() != View.VISIBLE) {
            selBar.setTranslationY(Ui.dp(this, 24));
            selBar.setAlpha(0f);
            selBar.animate().translationY(0f).alpha(1f).setDuration(Motion.NORMAL).start();
        }
        selBar.setVisibility(sel ? View.VISIBLE : View.GONE);
        if (navBar != null) navBar.setVisibility(sel || searchView.hasFocus() ? View.GONE : View.VISIBLE);
        searchView.setVisibility(!sel && searchOpen ? View.VISIBLE : View.GONE);
        if (sel) {
            selCount.setText(String.valueOf(selected.size()));
            selCount.setContentDescription(getString(R.string.fm_selected_n, selected.size()));
        }
        updatePermBanner();
        paste.updatePasteBar();
        rows.pushList();
    }

    private void setSubtitle(String s) {
        if (s == null || s.isEmpty()) {
            subtitleView.setVisibility(View.GONE);
        } else {
            subtitleView.setText(s);
            subtitleView.setVisibility(View.VISIBLE);
        }
    }

    private void updatePermBanner() {
        boolean need = !Perms.hasAllFiles(this) && !isInside(cur, appDir());
        permBanner.setVisibility(need ? View.VISIBLE : View.GONE);
    }

    private ImageView crumbIcon(int res, View.OnClickListener l) {
        ImageView v = new ImageView(this);
        v.setImageResource(res);
        v.setImageTintList(ColorStateList.valueOf(Ui.color(this, R.color.accent_text)));
        v.setScaleType(ImageView.ScaleType.CENTER);
        v.setLayoutParams(new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40)));
        if (l != null) v.setOnClickListener(l);
        return v;
    }

    private TextView crumbSep() {
        TextView sep = new TextView(this);
        sep.setText(Ui.isRtl(this) ? "‹" : "›");
        sep.setTextColor(Ui.color(this, R.color.text_hint));
        sep.setTextSize(16);
        sep.setPadding(Ui.dp(this, 2), 0, Ui.dp(this, 2), 0);
        return sep;
    }

    private void buildCrumbs() {
        crumbRow.removeAllViews();
        File internal = Environment.getExternalStorageDirectory();
        List<File> chain = new ArrayList<>();
        File f = cur;
        while (f != null) {
            chain.add(0, f);
            if (f.equals(internal)) break;
            f = f.getParentFile();
        }
        crumbRow.addView(crumbIcon(R.drawable.ic_home, v -> {
            Intent h = new Intent(this, HomeActivity.class);
            h.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            startActivity(h);
        }));
        for (int i = 0; i < chain.size(); i++) {
            final File target = chain.get(i);
            boolean last = i == chain.size() - 1;
            crumbRow.addView(crumbSep());
            if (target.equals(internal)) {
                ImageView d = crumbIcon(R.drawable.ic_drive, last ? null : v -> navigate(target, false));
                d.setContentDescription(getString(R.string.fm_internal));
                crumbRow.addView(d);
                continue;
            }
            TextView c = new TextView(this);
            c.setText(target.getName().isEmpty() ? "/" : target.getName());
            c.setSingleLine(true);
            c.setTextSize(14);
            c.setTextColor(Ui.color(this, last ? R.color.text_primary : R.color.accent_text));
            c.setPadding(Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8), Ui.dp(this, 8));
            if (!last) c.setOnClickListener(v -> navigate(target, false));
            crumbRow.addView(c);
        }
        crumbScroll.setVisibility(chain.size() > 3 ? View.VISIBLE : View.INVISIBLE);
        crumbScroll.post(() -> ((HorizontalScrollView) crumbScroll).fullScroll(Ui.isRtl(this) ? View.FOCUS_LEFT : View.FOCUS_RIGHT));
    }

    private void updateStorage() {
        try {
            File probe = cur.exists() ? cur : Environment.getExternalStorageDirectory();
            StatFs st = new StatFs(probe.getAbsolutePath());
            long total = st.getTotalBytes();
            if (total <= 0) throw new IllegalStateException();
            long used = Math.max(0, total - st.getAvailableBytes());
            usedPill.setText(getString(R.string.home_used_pct, Math.round(used * 100.0 / total)));
            usedPill.setVisibility(mode == M_DIR ? View.VISIBLE : View.GONE);
        } catch (Exception e) {
            usedPill.setVisibility(View.GONE);
        }
    }

    private static String extOf(String name) {
        return Cats.extOf(name);
    }

    static boolean isLink(File f) {
        return Cats.isLink(f);
    }

    static int typeOf(Entry e) {
        return e.dir ? T_DIR : Cats.typeOfExt(e.ext);
    }

    static int iconFor(int t) {
        return Cats.iconFor(t);
    }

    private static int colorFor(int t) {
        return Cats.colorFor(t);
    }

    static int chipColorFor(int t) {
        int c = Cats.colorFor(t);
        return c == R.color.accent_text ? R.color.info : c == R.color.text_secondary ? R.color.text_hint : c;
    }

    static String mimeOf(File f) {
        return Cats.mimeOf(f);
    }

    Set<String> favCache;

    Set<String> favs() {
        favCache = null;
        return Store.favorites(this);
    }

    Set<String> pinCache;

    Set<String> pinSet() {
        if (pinCache == null) pinCache = Store.pins(this);
        return pinCache;
    }

    void togglePin(List<File> files, boolean remove) {
        Set<String> s = Store.pins(this);
        if (remove) s.removeAll(paths(files));
        else s.addAll(paths(files));
        Store.setPins(this, s);
        pinCache = null;
        selection.clearSelection();
        refresh();
        toast(remove ? R.string.fm_unpinned : R.string.fm_pinned);
    }

    Set<String> favSet() {
        if (favCache == null) favCache = Store.favorites(this);
        return favCache;
    }

    void onItemClick(Entry e) {
        if (!selected.isEmpty() && !(pick && e.dir)) {
            selection.toggleSelect(e);
            return;
        }
        if (e.dir) {
            fromCat = false;
            navigate(e.f);
        } else {
            openFile(e);
        }
    }

    private void finishDir() {
        if (mode != M_DIR || cur == null || !cur.isDirectory()) {
            toast(R.string.fm_open_folder_first);
            return;
        }
        if (saveName != null && !Perms.hasAllFiles(this) && !SaveTarget.publicSlot(cur)) {
            new Dlg(this).setTitle(R.string.perm_intro_title).setMessage(R.string.dl_need_access)
                    .setPositiveButton(R.string.perm_allow, (d, w) -> Perms.requestAllFiles(this))
                    .setNegativeButton(R.string.perm_later, null).show();
            return;
        }
        Intent r = new Intent().putExtra("picked_dir", cur.getAbsolutePath());
        if (saveName != null) r.putExtra("save_name", saveName);
        setResult(RESULT_OK, r);
        finish();
    }

    private void finishPick() {
        ArrayList<String> paths = new ArrayList<>();
        for (String p : selected) {
            File f = new File(p);
            if (f.isFile() || (pickMulti && f.isDirectory())) paths.add(p);
        }
        if (paths.isEmpty()) return;
        setResult(RESULT_OK, new Intent().putStringArrayListExtra("picked_all", paths));
        finish();
    }

    private void openFile(Entry e) {
        if (pickDir || saveName != null) {
            toast(pickDir ? R.string.pick_dir_hint : R.string.pick_save_hint);
            return;
        }
        if (pick) {
            if (pickMulti) {
                String key = e.f.getAbsolutePath();
                if (!selected.remove(key)) selected.add(key);
                Fx.light(rv);
                updateChrome();
            } else {
                setResult(RESULT_OK, new Intent().putExtra("picked", e.f.getAbsolutePath()));
                finish();
            }
            return;
        }
        if (Arc.browsable(e.f.getName())) {
            Intent zi = new Intent(this, ZipBrowseActivity.class);
            zi.putExtra("path", e.f.getAbsolutePath());
            startActivity(zi);
            return;
        }
        Opener.open(this, e.f, rows.rowScaleUp(e));
    }

    void openExternal(File f, boolean chooser) {
        Opener.external(this, f, chooser);
    }

    void info(String title, String msg) {
        new Dlg(this).setTitle(title).setMessage(msg)
                .setPositiveButton(android.R.string.ok, null).show();
    }

    void saveSort() {
        prefs.edit().putInt("sort", sortMode).putBoolean("desc", sortDesc)
                .putBoolean("hidden", showHidden).apply();
        refresh();
    }

    void applySort() {
        prefs.edit().putInt("sort", sortMode).putBoolean("desc", sortDesc).apply();
        dirCache.clear();
        if (mode == M_DIR || mode == M_SEARCH || mode == M_FAV) {
            List<Entry> next = new ArrayList<>(shown);
            Collections.sort(next, comparator());
            quiet = false;
            setShown(next);
        } else {
            refresh();
        }
    }

    private View navBar;
    private android.widget.ImageButton fab;
    private View headerView;

    private void buildFab() {
        if (!pickDir && saveName == null) {
            fab = headerView.findViewById(R.id.btnNew);
            fab.setOnClickListener(v -> menus.newMenu());
            fab.setVisibility(mode == M_DIR && selected.isEmpty() ? View.VISIBLE : View.GONE);
            return;
        }
        if (!(rv.getParent() instanceof FrameLayout)) return;
        fab = new android.widget.ImageButton(this);
        fab.setImageResource(R.drawable.ic_check);
        fab.setImageTintList(android.content.res.ColorStateList.valueOf(Ui.color(this, R.color.on_accent)));
        fab.setBackgroundResource(R.drawable.bg_fab);
        fab.setScaleType(android.widget.ImageView.ScaleType.CENTER);
        fab.setContentDescription(getString(R.string.pick_this_folder));
        fab.setElevation(Ui.dp(this, 6));
        Ui.press(this, fab);
        fab.setOnClickListener(v -> finishDir());
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Ui.dp(this, 58), Ui.dp(this, 58),
                android.view.Gravity.BOTTOM | android.view.Gravity.END);
        lp.setMargins(Ui.dp(this, 18), Ui.dp(this, 18), Ui.dp(this, 18), Ui.dp(this, 18));
        ((FrameLayout) rv.getParent()).addView(fab, lp);
        rv.addOnLayoutChangeListener((lv, x1, y1, x2, y2, x3, y3, x4, y4) ->
                fab.setTranslationY(-Math.max(0, lv.getPaddingBottom() - Ui.dp(FileManagerActivity.this, 24))));
        fab.setVisibility(mode == M_DIR && selected.isEmpty() ? View.VISIBLE : View.GONE);
    }

    static List<String> paths(List<File> files) {
        List<String> out = new ArrayList<>();
        for (File f : files) out.add(f.getAbsolutePath());
        return out;
    }

    void toggleFav(List<File> files, boolean remove) {
        Set<String> s = favs();
        if (remove) s.removeAll(paths(files));
        else s.addAll(paths(files));
        Store.setFavorites(this, s);
        selection.clearSelection();
        if (mode == M_FAV) refresh();
        toast(remove ? R.string.fm_unfavorited : R.string.fm_favorited);
    }

    void copyText(String text) {
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText("path", text));
            Flash.ok(this, R.string.copied);
        }
    }

    void settleList() {
        if (mode != M_DIR || cur == null || touched.isEmpty()) {
            boolean none = touched.isEmpty();
            touched.clear();
            if (none) refresh(true);
            return;
        }
        final File dir = cur;
        Set<String> names = new LinkedHashSet<>();
        for (String t : touched) {
            File par = new File(t).getParentFile();
            if (par != null && par.equals(dir)) names.add(new File(t).getName());
        }
        touched.clear();
        if (!names.isEmpty()) liveDelta(dir.getAbsolutePath(), names);
    }

    void rescan(String[] paths) {
        if (paths.length == 0) return;
        try {
            SmartIndex.touch(getApplicationContext(), paths);
        } catch (Throwable ignored) {
        }
        try {
            android.media.MediaScannerConnection.scanFile(getApplicationContext(), paths, null, null);
        } catch (Throwable ignored) {
        }
    }

    void renameDialog(final File f) {
        LinearLayout box = Ui.box(this);
        final EditText name = Ui.edit(this, getString(R.string.fm_name_hint), f.getName());
        box.addView(name);
        new Dlg(this).setTitle(R.string.fm_rename).setView(box)
                .validate(() -> {
                    String n = name.getText().toString().trim();
                    if (!validName(n)) return R.string.fm_bad_name;
                    if (n.equals(f.getName())) return 0;
                    return nameTaken(f, n) ? R.string.fm_exists : 0;
                })
                .setPositiveButton(R.string.save, (d, w) -> {
                    String n = name.getText().toString().trim();
                    if (!validName(n)) {
                        toast(R.string.fm_bad_name);
                        return;
                    }
                    if (n.equals(f.getName())) return;
                    final File t = new File(f.getParentFile(), n);
                    if (nameTaken(f, n)) {
                        toast(R.string.fm_exists);
                        return;
                    }
                    selection.clearSelection();
                    final File dir = cur;
                    io.execute(() -> {
                        boolean ok = f.renameTo(t);
                        Entry fresh0 = null;
                        if (ok) {
                            paste.moveMarks(f, t);
                            fresh0 = new Entry(t);
                            rescan(new String[]{f.getAbsolutePath(), t.getAbsolutePath()});
                        }
                        final boolean fok = ok;
                        final Entry ne = fresh0;
                        post(() -> {
                            if (!fok) {
                                toast(R.string.fm_rename_failed);
                                refresh(true);
                            } else if (mode == M_DIR && dir != null && dir.equals(cur) && dir.equals(f.getParentFile())) {
                                rows.flagNew(t.getAbsolutePath());
                                Map<String, Entry> upd = new LinkedHashMap<>();
                                upd.put(f.getAbsolutePath(), null);
                                upd.put(t.getAbsolutePath(), ne);
                                applyDelta(upd);
                            } else {
                                refresh(true);
                            }
                        });
                    });
                })
                .setNegativeButton(R.string.cancel, null).show();
    }

    private static boolean nameTaken(File f, String n) {
        File parent = f.getParentFile();
        if (!new File(parent, n).exists()) return false;
        if (!n.equalsIgnoreCase(f.getName())) return true;
        String[] names = parent == null ? null : parent.list();
        return names == null || java.util.Arrays.asList(names).contains(n);
    }

    void share(List<File> files) {
        try {
            ArrayList<Uri> uris = new ArrayList<>();
            String firstMime = null;
            for (File f : files) {
                if (!f.isFile() || !Safe.mayExpose(this, f)) continue;
                uris.add(FileProvider.getUriForFile(this, getPackageName() + ".files", f));
                if (firstMime == null) firstMime = mimeOf(f);
            }
            if (uris.isEmpty()) return;
            Intent i;
            if (uris.size() == 1) {
                i = new Intent(Intent.ACTION_SEND);
                i.setType(firstMime);
                i.putExtra(Intent.EXTRA_STREAM, uris.get(0));
                i.setClipData(ClipData.newRawUri("", uris.get(0)));
            } else {
                i = new Intent(Intent.ACTION_SEND_MULTIPLE);
                i.setType("*/*");
                i.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
                ClipData cd = ClipData.newRawUri("", uris.get(0));
                for (int k = 1; k < uris.size(); k++) cd.addItem(new ClipData.Item(uris.get(k)));
                i.setClipData(cd);
            }
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(i, getString(R.string.share)));
            selection.clearSelection();
        } catch (Exception e) {
            toast(R.string.fm_no_app);
        }
    }

    static boolean validName(String n) {
        return !n.isEmpty() && !n.contains("/") && !n.equals(".") && !n.equals("..") && n.length() <= 200;
    }
}
