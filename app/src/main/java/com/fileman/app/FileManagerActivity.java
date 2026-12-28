package com.fileman.app;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.StatFs;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.LruCache;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.MimeTypeMap;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import androidx.recyclerview.widget.ConcatAdapter;
import androidx.recyclerview.widget.DefaultItemAnimator;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.FileProvider;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.MessageDigest;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.Enumeration;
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
import java.util.concurrent.Executors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * The file manager screen: browse every folder, search, sort, multi-select, copy / move / delete /
 * rename, zip + unzip, share, favorites, storage usage, categories (images, videos, ...), "largest
 * files", text editing, APK install and image / APK thumbnails.
 *
 * Intent extras: "path" = folder to open, "cat" = a {@link Cats} key to open a category list.
 */
public class FileManagerActivity extends BaseActivity {
    @Override
    protected File aiFolder() {
        return mode == M_DIR && cur != null && cur.isDirectory() ? cur : null;
    }

    @Override
    protected File aiFile() {
        List<File> sel = selectedFiles();
        return sel.size() == 1 && sel.get(0).isFile() ? sel.get(0) : null;
    }


    private static final int SORT_NAME = 0, SORT_DATE = 1, SORT_SIZE = 2, SORT_TYPE = 3;
    private static final int M_DIR = 0, M_SEARCH = 1, M_FAV = 2, M_LARGEST = 3, M_CAT = 4;
    private static final int T_DIR = Cats.T_DIR, T_IMG = Cats.T_IMG, T_APK = Cats.T_APK, T_VID = Cats.T_VID,
            T_TXT = Cats.T_TXT;
    private static final int MAX_SEARCH = 300;
    private static final int MAX_LARGEST = 60;
    private static final int MAX_CAT = 400;

    /** One row of the list, with everything precomputed off the UI thread. */
    static class Entry {
        final File f;
        final String name;
        final boolean dir;
        final long size;
        final long mod;
        /** Number of items in a folder: KIDS_UNKNOWN until it has been counted in the background, -1 when unreadable. */
        volatile int kids;
        final String ext;
        /** Formatted modified date, filled on first bind (UI thread only). */
        String dateStr;
        /** Fmt.dateGen() the cached dateStr was built with (the 12/24-hour setting or language may change). */
        int dateGen;
        /** Formatted size and thumbnail cache key, filled on first bind (UI thread only). */
        String sizeStr, thumbKey, pathStr;
        /** Row snapshot state (see snap): the live entry it came from and the flags the list shows. */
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
                // one stat call for type, date and size (each File.isDirectory / lastModified / length is a separate call)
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
                kids = cachedKids(f.getAbsolutePath(), m);   // counting a folder's items is slow: never done on the listing path
            } else {
                kids = 0;
                size = s;
                ext = extOf(name);
            }
        }
    }

    static final int KIDS_UNKNOWN = -2;
    /** Item counts by folder path and modified time (a folder's time changes whenever its items do). */
    private static final LruCache<String, Integer> KIDS_CACHE = new LruCache<>(3000);

    static int cachedKids(String path, long mod) {
        Integer v = KIDS_CACHE.get(path + "|" + mod);
        return v == null ? KIDS_UNKNOWN : v;
    }

    static void cacheKids(String path, long mod, int n) {
        KIDS_CACHE.put(path + "|" + mod, n);
    }

    private static class Cancel extends IOException {
        Cancel() {
            super("cancelled");
        }
    }

    private interface Work {
        String run() throws Exception;
    }

    private final ExecutorService io = Bg.interactive(3, "fm-pool");
    private final ExecutorService searchIo = Bg.interactive(4, "fm-search");
    // newest request first: after a fast scroll the rows on screen are decoded before the ones already scrolled past
    private final java.util.concurrent.ThreadPoolExecutor thumbIo = new java.util.concurrent.ThreadPoolExecutor(2, 2, 0L,
            java.util.concurrent.TimeUnit.MILLISECONDS,
            new java.util.concurrent.LinkedBlockingDeque<Runnable>() {
                @Override
                public boolean offer(Runnable r) {
                    return offerFirst(r);
                }
            }, r -> new Thread(() -> {
        android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
        r.run();
    }, "thumb"));
    private final android.util.SparseArray<ColorStateList> tints = new android.util.SparseArray<>();

    private ColorStateList tint(int color) {
        ColorStateList t = tints.get(color);
        if (t == null) {
            t = ColorStateList.valueOf(color);
            tints.put(color, t);
        }
        return t;
    }

    private final ExecutorService kidsIo = Bg.interactive(1, "fm-count");
    private long kidsGen;
    private long favGen;
    private final Runnable kidsVisible = this::scheduleKids;
    private boolean scrolling;
    private final Runnable kidsNotify = new Runnable() {
        @Override
        public void run() {
            if (isFinishing() || isDestroyed()) return;
            if (scrolling) {   // never rebind rows under the finger: wait until the list settles
                ui.postDelayed(this, 300);
                return;
            }
            pushList();
        }
    };
    private final Handler ui = new Handler(Looper.getMainLooper());

    private SharedPreferences prefs;
    private int sortMode = SORT_NAME;
    private boolean sortDesc = false;
    private boolean showHidden = false;

    private File cur;
    private int mode = M_DIR;
    private boolean lastGranted;
    /** True when another app asked for a file (see PickActivity): tapping a file returns it. */
    private boolean pick = false;
    private boolean pickMulti = false;
    private boolean pickDir = false;
    private String[] acceptMimes = null;
    private String saveName = null;
    private boolean listDenied = false;
    private String query = "";
    private boolean suppressSearch = false;
    private volatile long gen = 0;
    private LiveSync live;
    private volatile boolean quiet;
    private boolean shownDenied;
    private int shownMode = -1;
    private boolean resumedOnce;
    private volatile boolean cancelled = false;
    private CollapseTitle collapse;
    private SkeletonView skeleton;
    private UndoBar undoBar;
    private final Set<String> touched = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private final java.util.concurrent.atomic.AtomicLong opDone = new java.util.concurrent.atomic.AtomicLong();
    private volatile long opTotal;
    private volatile long opT0;
    private volatile long opLastUi;
    private final Runnable showSkeleton = new Runnable() {
        @Override
        public void run() {
            if (skeleton != null || !shown.isEmpty() || isFinishing() || isDestroyed()) return;
            skeleton = new SkeletonView(FileManagerActivity.this, 9);
            headers.add(skeleton);
        }
    };

    private final List<Entry> shown = new ArrayList<>();
    private final Set<String> selected = new LinkedHashSet<>();
    private final List<File> clip = new ArrayList<>();
    private boolean clipCut = false;

    private RecyclerView rv;
    private FileAdapter adapter;
    private FileAdapter.Header headers;
    private final DefaultItemAnimator animator = new DefaultItemAnimator();
    private boolean animOn = true;
    private boolean hardReplace;
    private String shownKey = "";
    private final java.util.HashMap<String, Entry> snaps = new java.util.HashMap<>();
    private TextView titleView, subtitleView, statusView, emptyView, selCount, pasteText, usedPill;
    private ImageButton btnA1, btnA2, btnRefresh, btnSearch;
    private View loadingBar, selBar, pasteBar, permBanner, crumbScroll;
    private TextView backCrumb;
    private EditText searchView;
    private LinearLayout crumbRow;
    private boolean searchOpen;

    private AlertDialog busy;
    private TextView busyText;
    private BusyBox busyBox;

    /** Category shown right now (a Cats key) when mode == M_CAT, and whether we were opened with one. */
    private String catKey = Cats.IMG;
    private boolean fromCat = false;

    private androidx.drawerlayout.widget.DrawerLayout drawerRoot;
    private View placesPanel;
    private View tabFolders, tabFav, tabHistory;
    private ImageView iconTabFolders, iconTabFav, iconTabHistory;
    private View indFolders, indFav, indHistory;
    private LinearLayout listFolders, listFav, listHistory;
    private View scrollFolders, tabFavContent, tabHistoryContent;
    private int placesTab = 0;

    private ActivityResultLauncher<String> importLauncher;
    private final Runnable searchRun = () -> {
        if (query.isEmpty()) return;
        mode = M_SEARCH;
        refresh();
    };

    // at most 1/8 of the app heap and never above 32 MB (largeHeap can be 512 MB): bigger lists keep their
    // thumbnails when scrolling back, without one cache crowding out everything else on a modest phone
    private final LruCache<String, Bitmap> thumbs = new LruCache<String, Bitmap>(
            (int) Math.min(Runtime.getRuntime().maxMemory() / 8, 32L * 1024 * 1024)) {
        @Override
        protected int sizeOf(String key, Bitmap b) {
            return b.getByteCount();
        }
    };

    // ------------------------------------------------------------------ lifecycle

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
        statusView = findViewById(R.id.status);
        emptyView = findViewById(R.id.empty);
        selCount = findViewById(R.id.selCount);
        pasteText = findViewById(R.id.pasteText);
        usedPill = findViewById(R.id.usedPill);
        btnSearch = findViewById(R.id.btnA1);
        btnA1 = findViewById(R.id.btnA1);
        btnA2 = findViewById(R.id.btnA2);
        btnRefresh = findViewById(R.id.btnRefresh);
        loadingBar = findViewById(R.id.loading);
        selBar = findViewById(R.id.selBar);
        pasteBar = findViewById(R.id.pasteBar);
        permBanner = findViewById(R.id.permBanner);
        crumbScroll = findViewById(R.id.crumbScroll);
        backCrumb = findViewById(R.id.backCrumb);
        searchView = findViewById(R.id.search);
        findViewById(R.id.searchCancel).setOnClickListener(v -> setSearchOpen(false, true));
        crumbRow = findViewById(R.id.crumbRow);
        rv = findViewById(R.id.list);
        if (android.os.Build.VERSION.SDK_INT >= 35) rv.setRequestedFrameRate(View.REQUESTED_FRAME_RATE_CATEGORY_HIGH);
        LinearLayoutManager rvLm = new LinearLayoutManager(this);
        rvLm.setItemPrefetchEnabled(true);
        rv.setLayoutManager(rvLm);
        rv.setHasFixedSize(true);
        rv.setItemViewCacheSize(14);
        styleAnimator();
        rv.setItemAnimator(animator);
        if (loadingBar instanceof ProgressBar) Ui.tint(this, (ProgressBar) loadingBar);

        View listHeader = findViewById(R.id.listHeader);
        headerView = listHeader;
        if (listHeader.getParent() instanceof ViewGroup) ((ViewGroup) listHeader.getParent()).removeView(listHeader);
        headers = new FileAdapter.Header(this);
        headers.add(listHeader);
        adapter = new FileAdapter(this, new FileAdapter.Host() {
            @Override
            public void onRowClick(Entry live) {
                onItemClick(live);
            }

            @Override
            public void onRowLongClick(Entry live, View row) {
                if (pickDir || saveName != null) {
                    toast(pickDir ? R.string.pick_dir_hint : R.string.pick_save_hint);
                    return;
                }
                if (pick && !pickMulti && live.dir) {
                    toast(R.string.pick_hint);
                    return;
                }
                toggleSelect(live);
            }

            @Override
            public Bitmap thumb(String key) {
                return thumbs.get(key);
            }

            @Override
            public void loadThumb(Entry e, int type, ImageView thumb, ImageView icon) {
                FileManagerActivity.this.loadThumb(e, type, thumb, icon);
            }

            @Override
            public void cancelThumb(ImageView thumb) {
                FileManagerActivity.this.cancelThumb(thumb);
            }

            @Override
            public boolean scrolling() {
                return scrolling;
            }
        });
        rv.setAdapter(new ConcatAdapter(new ConcatAdapter.Config.Builder()
                .setIsolateViewTypes(true)
                .setStableIdMode(ConcatAdapter.Config.StableIdMode.ISOLATED_STABLE_IDS)
                .build(), headers, adapter));
        new androidx.recyclerview.widget.ItemTouchHelper(swipeCallback()).attachToRecyclerView(rv);
        undoBar = new UndoBar(this);
        rv.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(RecyclerView view, int state) {
                scrolling = state != RecyclerView.SCROLL_STATE_IDLE;
                if (!scrolling) {
                    requestKids();
                    loadVisibleThumbs();
                }
            }

            @Override
            public void onScrolled(RecyclerView view, int dx, int dy) {
                if (collapse != null) collapse.onScroll(0);
            }
        });

        drawerRoot = findViewById(R.id.drawerRoot);
        placesPanel = findViewById(R.id.placesPanel);
        tabFolders = findViewById(R.id.tabFolders);
        tabFav = findViewById(R.id.tabFav);
        tabHistory = findViewById(R.id.tabHistory);
        iconTabFolders = findViewById(R.id.iconTabFolders);
        iconTabFav = findViewById(R.id.iconTabFav);
        iconTabHistory = findViewById(R.id.iconTabHistory);
        indFolders = findViewById(R.id.indFolders);
        indFav = findViewById(R.id.indFav);
        indHistory = findViewById(R.id.indHistory);
        listFolders = findViewById(R.id.listFolders);
        listFav = findViewById(R.id.listFav);
        listHistory = findViewById(R.id.listHistory);
        scrollFolders = findViewById(R.id.scrollFolders);
        tabFavContent = findViewById(R.id.tabFavContent);
        tabHistoryContent = findViewById(R.id.tabHistoryContent);
        tabFolders.setOnClickListener(v -> selectPlacesTab(0));
        tabFav.setOnClickListener(v -> selectPlacesTab(1));
        tabHistory.setOnClickListener(v -> selectPlacesTab(2));
        findViewById(R.id.favEdit).setOnClickListener(v -> {
            drawerRoot.closeDrawer(placesPanel);
            clearSelectionQuiet();
            mode = M_FAV;
            refresh();
        });
        findViewById(R.id.historyClear).setOnClickListener(v -> {
            Store.clearRecentPlaces(this);
            buildHistoryTab();
        });
        drawerRoot.setDrawerLockMode(androidx.drawerlayout.widget.DrawerLayout.LOCK_MODE_LOCKED_CLOSED);
        drawerRoot.setScrimColor(0x59000000);
        placesPanel.setTranslationX(Ui.dp(this, Ui.isRtl(this) ? -8 : 8));
        drawerRoot.addDrawerListener(new androidx.drawerlayout.widget.DrawerLayout.DrawerListener() {
            @Override
            public void onDrawerSlide(View v, float slideOffset) {
            }

            @Override
            public void onDrawerOpened(View v) {
                drawerRoot.setDrawerLockMode(androidx.drawerlayout.widget.DrawerLayout.LOCK_MODE_UNLOCKED);
                refreshPlacesDrawer();
            }

            @Override
            public void onDrawerClosed(View v) {
                drawerRoot.setDrawerLockMode(androidx.drawerlayout.widget.DrawerLayout.LOCK_MODE_LOCKED_CLOSED);
            }

            @Override
            public void onDrawerStateChanged(int newState) {
            }
        });

        listHeader.findViewById(R.id.btnBack).setOnClickListener(v -> {
            refreshPlacesDrawer();
            drawerRoot.openDrawer(placesPanel);
        });
        ((ImageButton) listHeader.findViewById(R.id.btnBack)).setImageResource(R.drawable.ic_menu);
        listHeader.findViewById(R.id.btnBack).setContentDescription(getString(R.string.fm_places));
        action(btnA2, R.drawable.ic_sort, R.string.fm_sort, v -> sortMenu());
        btnRefresh.setImageResource(R.drawable.ic_more);
        btnRefresh.setContentDescription(getString(R.string.more));
        btnRefresh.setOnClickListener(v -> overflowMenu(v));
        usedPill.setOnClickListener(v -> startActivity(new Intent(this, StorageActivity.class)));

        findViewById(R.id.selClose).setOnClickListener(v -> clearSelection());
        findViewById(R.id.selAll).setOnClickListener(v -> selectAll());
        findViewById(R.id.selCopy).setOnClickListener(v -> toClipboard(false));
        findViewById(R.id.selCut).setOnClickListener(v -> toClipboard(true));
        findViewById(R.id.selDelete).setOnClickListener(v -> deleteSelected());
        findViewById(R.id.selMore).setOnClickListener(v -> moreMenu());
        pick = getIntent().getBooleanExtra("pick", false);
        pickMulti = pick && getIntent().getBooleanExtra("pick_multi", false);
        if (pick) {
            // picking for another app: the selection bar only offers "done" (no copy / move / delete)
            ImageButton done = findViewById(R.id.selCopy);
            done.setImageResource(R.drawable.ic_check);
            done.setContentDescription(getString(R.string.pick_done));
            done.setOnClickListener(v -> finishPick());
            findViewById(R.id.selCut).setVisibility(View.GONE);
            findViewById(R.id.selDelete).setVisibility(View.GONE);
            findViewById(R.id.selMore).setVisibility(View.GONE);
        }
        findViewById(R.id.pasteGo).setOnClickListener(v -> paste());
        findViewById(R.id.pasteCancel).setOnClickListener(v -> {
            clip.clear();
            updatePasteBar();
        });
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
                    if (uris != null && !uris.isEmpty()) importUris(uris);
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
        pick = getIntent().getBooleanExtra("pick", false);
        pickDir = getIntent().getBooleanExtra("pick_dir", false);
        saveName = getIntent().getStringExtra("save_name");
        acceptMimes = pick ? getIntent().getStringArrayExtra("mimes") : null;
        if (pick) {
            // choosing a file for another app: newest first, without touching the saved sort choice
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
            // choosing a file for another app: most files are in Downloads, so start there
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
        updatePasteBar();
        if (pick || pickDir || saveName != null) {
            toast(pickDir ? R.string.pick_dir_hint : saveName != null ? R.string.pick_save_hint : R.string.pick_hint);
            if (!Perms.hasAllFiles(this)) {
                new Dlg(this).setTitle(R.string.perm_intro_title).setMessage(R.string.perm_intro_body)
                        .setPositiveButton(R.string.perm_allow, (d, w) -> Perms.requestAllFiles(this))
                        .setNegativeButton(R.string.perm_later, null).show();
            }
        }
        refresh();   // also builds the places row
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
        ui.postDelayed(SharedOpen::clear, 700);
        ui.postDelayed(() -> {   // not needed for the first frame: keep the screen change smooth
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
        if (undoBar != null) undoBar.finish(true);   // the undo window ends when the screen goes away
    }

    @Override
    protected int tapMode() {
        Intent in = getIntent();
        boolean picking = in != null && (in.getBooleanExtra("pick", false) || in.getBooleanExtra("pick_dir", false));
        return picking ? TapShare.OFF : TapShare.AUTO;
    }

    /** One folder reported a few changed names: patch the shown list in place instead of listing it again. */
    private void liveDelta(final String dirPath, final Set<String> names) {
        if (isFinishing() || isDestroyed()) return;
        if (busy != null && busy.isShowing()) return;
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

    private void applyDelta(Map<String, Entry> upd) {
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
        updateChrome();   // builds the new snapshot list and submits it
        updateEmptyView();
        requestKids();
    }

    private void liveRefresh() {
        if (isFinishing() || isDestroyed()) return;
        if (busy != null && busy.isShowing()) return;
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
        if (busyBox != null) busyBox.stop();
        ui.removeCallbacksAndMessages(null);
        io.shutdownNow();
        searchIo.shutdownNow();
        thumbIo.shutdownNow();
        kidsIo.shutdownNow();
    }

    private void action(ImageButton b, int icon, int desc, View.OnClickListener l) {
        b.setImageResource(icon);
        b.setContentDescription(getString(desc));
        b.setVisibility(View.VISIBLE);
        b.setOnClickListener(l);
    }

    private void post(Runnable r) {
        ui.post(() -> {
            if (!isFinishing() && !isDestroyed()) r.run();
        });
    }

    private void toast(int res) {
        Flash.auto(this, res);
    }

    private void toast(String s) {
        Flash.auto(this, s);
    }

    private void loading(boolean on) {
        if (on && quiet) return;
        loadingBar.setVisibility(View.INVISIBLE);   // no line across the top: skeleton rows and the search badge tell it
        if (!on) searching(false);
        ui.removeCallbacks(showSkeleton);
        if (on) {
            if (shown.isEmpty()) ui.postDelayed(showSkeleton, 150);
        } else if (skeleton != null) {
            headers.remove(skeleton);
            skeleton = null;
        }
    }

    // ------------------------------------------------------------------ locations

    private File appDir() {
        File d = getExternalFilesDir(null);
        if (d == null) d = getFilesDir();
        return d;
    }

    private File defaultRoot() {
        return Perms.hasAllFiles(this) ? Environment.getExternalStorageDirectory() : appDir();
    }

    private List<File> sdRoots() {
        return Volumes.roots(this);
    }


    private final Runnable tipRun = () -> Assistant.suggest(this, new Assistant.Host() {
        @Override
        public void openStorage() {
            startActivity(new Intent(FileManagerActivity.this, StorageActivity.class));
        }

        @Override
        public void openCategory(String key) {
            clearSelectionQuiet();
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

    private void scheduleTip(long delay) {
        ui.removeCallbacks(tipRun);
        if (Assistant.enabled(this)) ui.postDelayed(tipRun, delay);
    }

    private android.content.BroadcastReceiver volWatch;

    private void volumesChanged() {
        if (isFinishing() || isDestroyed()) return;
        buildFoldersTab();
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

    private void navigate(File dir) {
        navigate(dir, true);
    }

    private void navigate(File dir, boolean forward) {
        if (rv != null && mode == M_DIR && cur != null && !dir.equals(cur)) Motion.pageIn(rv, forward);
        if (!pick) clearSelectionQuiet();   // picking several files: the choice survives moving between folders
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

    /** A tab switch brought this screen back to the front: only the search state changes; folder and scroll stay. */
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

    /** The system back preview (live screen transition) is only blocked while this screen has something of its own to undo. */
    private File backFor;
    private boolean backOk;

    @Override
    protected void syncBack() {
        try {
            if (fmBack == null) return;
            boolean busy = !(pick || pickDir || saveName != null)
                    || drawerRoot.isDrawerOpen(placesPanel) || searchOpen || searchView.hasFocus()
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
        if (drawerRoot.isDrawerOpen(placesPanel)) {
            drawerRoot.closeDrawer(placesPanel);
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
                searchView.clearFocus();   // restores the bottom bar
                return;
            }
            searchView.clearFocus();
        }
        if (!selected.isEmpty()) {
            clearSelection();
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

    // ------------------------------------------------------------------ loading

    private String crumbKey, storageKey;
    private long storageAt = 0;

    private void refresh() {
        refresh(false);
    }

    private void refresh(boolean silent) {
        quiet = silent;
        storageAt = 0;   // file operations end in a refresh: re-read free space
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
                    out.add(unchanged ? old : ne);   // unchanged: keep it, no thumbnail or count work again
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
            // instant answers first: the system's media index and our own, then the walk adds what they miss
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

    /** Names that match, from the system's file database: answers in milliseconds, without touching the folders. */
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

    /** Walks the folders with four readers, nearest folders first, and shows matches while it is still running. */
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

    /** "Searching": a radar in the middle while nothing has turned up yet, a small spinning badge once rows arrive. */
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

    /** True when another app asked for this kind of file (folders always pass so they can be opened). */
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
        // another folder, category or query: replace the rows outright (no item animations) and start at the top
        String key = mode + "|" + (cur == null ? "" : cur.getAbsolutePath()) + "|" + (mode == M_CAT ? catKey : "")
                + "|" + (mode == M_SEARCH ? query : "");
        if (!key.equals(shownKey)) {
            shownKey = key;
            hardReplace = true;
        }
        shown.clear();
        shown.addAll(list);
        // drop selections that no longer exist
        Set<String> alive = new LinkedHashSet<>();
        for (Entry e : shown) alive.add(e.path());
        if (!pick) selected.retainAll(alive);
        updateChrome();   // submits the rows once
        updateEmptyView();
        requestKids();
    }

    private void styleAnimator() {
        animator.setAddDuration(Fx.dur(this, 180));
        animator.setRemoveDuration(Fx.dur(this, 180));
        animator.setMoveDuration(Fx.dur(this, 220));
        animator.setChangeDuration(Fx.dur(this, 120));
    }

    private void restoreAnimator() {
        final android.view.ViewTreeObserver vto = rv.getViewTreeObserver();
        if (!vto.isAlive()) {
            rv.setItemAnimator(animator);
            return;
        }
        vto.addOnPreDrawListener(new android.view.ViewTreeObserver.OnPreDrawListener() {
            @Override
            public boolean onPreDraw() {
                android.view.ViewTreeObserver o = rv.getViewTreeObserver();
                if (o.isAlive()) o.removeOnPreDrawListener(this);
                rv.setItemAnimator(animator);
                return true;
            }
        });
    }

    /** Builds a fresh snapshot list from the shown entries and submits it; DiffUtil animates whatever changed. */
    private void pushList() {
        if (adapter == null || rv == null) return;
        boolean m = Fx.motion(this);
        if (m != animOn) {
            animOn = m;
            styleAnimator();
        }
        Set<String> pins = pinSet();
        Set<String> favSet = favSet();
        boolean parent = mode != M_DIR;
        List<Entry> out = new ArrayList<>(shown.size());
        java.util.HashMap<String, Entry> next = new java.util.HashMap<>(shown.size() * 2 + 1);
        for (Entry e : shown) {
            String p = e.path();
            boolean sel = selected.contains(p);
            boolean pin = pins.contains(p);
            boolean fav = favSet.contains(p);
            Entry sn = snaps.get(p);
            if (sn == null || !sn.sameState(e, sel, pin, fav, parent)) sn = e.snap(sel, pin, fav, parent);
            out.add(sn);
            next.put(p, sn);
        }
        snaps.clear();
        snaps.putAll(next);
        final boolean hard = hardReplace;
        hardReplace = false;
        if (hard) {
            rv.setItemAnimator(null);
            hlPath = null;
        }
        adapter.submit(out, () -> {
            if (hard) {
                rv.scrollToPosition(0);
                restoreAnimator();
            }
            tryHighlight();
        });
    }

    private volatile String hlPath;
    private volatile long hlAt;

    /** Marks a row to scroll to and flash once it shows up in the list (create, rename, paste). */
    private void flagNew(String path) {
        hlAt = android.os.SystemClock.uptimeMillis();
        hlPath = path;
    }

    private void tryHighlight() {
        String p = hlPath;
        if (p == null || adapter == null) return;
        if (android.os.SystemClock.uptimeMillis() - hlAt > 6000) {
            hlPath = null;
            return;
        }
        if (adapter.highlight(p)) hlPath = null;
    }

    /** Asks for the counts of the rows on screen once the list has settled (debounced). */
    private void requestKids() {
        ui.removeCallbacks(kidsVisible);
        ui.postDelayed(kidsVisible, 120);
    }

    /** Counts the items of the folders currently on screen, off the main thread, and refreshes the rows as numbers arrive. */
    private void scheduleKids() {
        if (scrolling || rv == null || isFinishing() || isDestroyed()) return;
        final List<Entry> todo = new ArrayList<>();
        for (int i = 0; i < rv.getChildCount(); i++) {
            RecyclerView.ViewHolder vh = rv.getChildViewHolder(rv.getChildAt(i));
            if (!(vh instanceof FileAdapter.VH)) continue;
            Entry e = adapter.entryAt(vh.getBindingAdapterPosition());
            if (e != null && e.dir && e.kids == KIDS_UNKNOWN) todo.add(e);
        }
        if (todo.isEmpty()) return;
        final long my = ++kidsGen;
        try {
            kidsIo.execute(() -> {
                for (Entry e : todo) {
                    if (my != kidsGen) return;
                    String[] l = e.f.list();
                    e.kids = l == null ? -1 : l.length;
                    cacheKids(e.f.getAbsolutePath(), e.mod, e.kids);
                    ui.removeCallbacks(kidsNotify);
                    ui.postDelayed(kidsNotify, 200);
                }
            });
        } catch (Exception ignored) {
        }
    }

    private void updateEmptyView() {
        boolean empty = shown.isEmpty();
        emptyView.setVisibility(empty ? View.VISIBLE : View.GONE);
        if (empty) {
            int msg;
            if (mode == M_SEARCH) msg = R.string.fm_no_results;
            else if (mode == M_FAV) msg = R.string.fm_no_favs;
            else if (mode == M_CAT) msg = R.string.fm_empty_cat;
            else if (listDenied) msg = R.string.fm_denied;
            else msg = R.string.fm_empty;
            emptyView.setText(msg);
        }
    }

    // ------------------------------------------------------------------ header / chrome

    private String folderLabel(File f) {
        if (f.equals(Environment.getExternalStorageDirectory())) return getString(R.string.fm_internal);
        String n = f.getName();
        return n.isEmpty() ? "/" : n;
    }

    private void updateChrome() {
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
                backCrumb.setVisibility(View.INVISIBLE);   // keeps the actions at the end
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
        if (adapter != null) adapter.setSelectionMode(sel);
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
        updatePasteBar();
        pushList();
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

    private void updatePasteBar() {
        boolean show = !clip.isEmpty() && selected.isEmpty();
        pasteBar.setVisibility(show ? View.VISIBLE : View.GONE);
        if (show) {
            pasteText.setText(getResources().getQuantityString(clipCut ? R.plurals.fm_clip_cut_n : R.plurals.fm_clip_copy_n, clip.size(), clip.size()));
            findViewById(R.id.pasteGo).setEnabled(mode == M_DIR);
        }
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

    /** home > drive > folders, like a classic file manager path bar. */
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
        // shallow folders are already covered by the back line; the path shows once it adds something
        crumbScroll.setVisibility(chain.size() > 3 ? View.VISIBLE : View.INVISIBLE);
        crumbScroll.post(() -> ((HorizontalScrollView) crumbScroll).fullScroll(Ui.isRtl(this) ? View.FOCUS_LEFT : View.FOCUS_RIGHT));
    }

    /** The "NN% used" pill next to the path; it opens the storage analysis. */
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

    // ------------------------------------------------------------------ places drawer

    /** Switches the drawer's visible tab and restyles the 3 tab buttons (icon tint + indicator). */
    private void selectPlacesTab(int tab) {
        placesTab = tab;
        scrollFolders.setVisibility(tab == 0 ? View.VISIBLE : View.GONE);
        tabFavContent.setVisibility(tab == 1 ? View.VISIBLE : View.GONE);
        tabHistoryContent.setVisibility(tab == 2 ? View.VISIBLE : View.GONE);
        int on = Ui.color(this, R.color.accent_text);
        int off = Ui.color(this, R.color.text_hint);
        iconTabFolders.setImageTintList(ColorStateList.valueOf(tab == 0 ? on : off));
        iconTabFav.setImageTintList(ColorStateList.valueOf(tab == 1 ? on : off));
        iconTabHistory.setImageTintList(ColorStateList.valueOf(tab == 2 ? on : off));
        indFolders.setVisibility(tab == 0 ? View.VISIBLE : View.INVISIBLE);
        indFav.setVisibility(tab == 1 ? View.VISIBLE : View.INVISIBLE);
        indHistory.setVisibility(tab == 2 ? View.VISIBLE : View.INVISIBLE);
    }

    /** One short page, rebuilt each time the drawer opens so usage, favorites and history stay current. */
    private void refreshPlacesDrawer() {
        selectPlacesTab(0);
        buildFoldersTab();
    }

    private void clearGlass(ViewGroup g) {
        float big = Ui.dp(this, 18);
        for (int i = 0; i < g.getChildCount(); i++) {
            View v = g.getChildAt(i);
            View card = v.findViewById(R.id.card);
            if (card == null && v.getBackground() == null) continue;
            boolean first = card == null || i == 0 || g.getChildAt(i - 1).findViewById(R.id.card) == null;
            boolean last = card == null || i == g.getChildCount() - 1 || g.getChildAt(i + 1).findViewById(R.id.card) == null;
            android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable();
            d.setColor(Glass.inset(this));
            float t = first ? big : 0f, b = last ? big : 0f;
            d.setCornerRadii(new float[]{t, t, t, t, b, b, b, b});
            (card == null ? v : card).setBackground(d);
        }
    }

    private void drawerGo(File dir) {
        drawerRoot.closeDrawer(placesPanel);
        navigate(dir);
    }

    /** Storage, a small grid of the places people actually open, then favorites, recent folders and two tools. */
    private void buildFoldersTab() {
        listFolders.removeAllViews();
        TextView head = new TextView(this);
        head.setText(R.string.places_title);
        head.setTextSize(28);
        head.setTypeface(android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD));
        head.setTextColor(Ui.color(this, R.color.text_primary));
        head.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        head.setPadding(Ui.dp(this, 20), Ui.dp(this, 14), Ui.dp(this, 20), Ui.dp(this, 10));
        listFolders.addView(head);

        volumeRow(Environment.getExternalStorageDirectory(), getString(R.string.fm_internal));
        for (File sd : sdRoots()) volumeRow(sd, Volumes.labelOf(this, sd));
        Ui.group(this, listFolders);

        LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        grid.setBackgroundResource(R.drawable.bg_card);
        grid.setPadding(Ui.dp(this, 4), Ui.dp(this, 8), Ui.dp(this, 4), Ui.dp(this, 4));
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        gp.setMargins(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12), 0);
        LinearLayout row1 = new LinearLayout(this);
        row1.addView(placeTile(R.drawable.ic_download, getString(R.string.fm_downloads),
                () -> drawerGo(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS))), tileParams());
        row1.addView(placeTile(R.drawable.ic_image, getString(Cats.titleOf(Cats.IMG)), () -> drawerCategory(Cats.IMG)), tileParams());
        row1.addView(placeTile(R.drawable.ic_video, getString(Cats.titleOf(Cats.VID)), () -> drawerCategory(Cats.VID)), tileParams());
        row1.addView(placeTile(R.drawable.ic_music, getString(Cats.titleOf(Cats.AUD)), () -> drawerCategory(Cats.AUD)), tileParams());
        LinearLayout row2 = new LinearLayout(this);
        row2.addView(placeTile(R.drawable.ic_file_text, getString(Cats.titleOf(Cats.DOC)), () -> drawerCategory(Cats.DOC)), tileParams());
        row2.addView(placeTile(R.drawable.ic_package, getString(Cats.titleOf(Cats.APK)), () -> drawerCategory(Cats.APK)), tileParams());
        row2.addView(placeTile(R.drawable.ic_archive, getString(Cats.titleOf(Cats.ARC)), () -> drawerCategory(Cats.ARC)), tileParams());
        row2.addView(placeTile(R.drawable.ic_clock, getString(Cats.titleOf(Cats.RECENT)), () -> drawerCategory(Cats.RECENT)), tileParams());
        grid.addView(row1);
        grid.addView(row2);
        listFolders.addView(grid, gp);

        int shownFavs = 0;
        for (String p : Store.favorites(this)) {
            File fav = new File(p);
            if (!fav.exists()) continue;
            if (shownFavs == 0) listFolders.addView(Ui.sectionTitle(this, getString(Cats.titleOf(Cats.FAV))));
            listFolders.addView(Ui.rowView(this, listFolders, new Row(R.drawable.ic_star, false, fav.getName(), null, false, false),
                    v -> drawerGo(fav.isDirectory() ? fav : fav.getParentFile())));
            if (++shownFavs == 5) break;
        }
        int shownRecent = 0;
        for (String p : Store.recentPlaces(this)) {
            File dir = new File(p);
            if (!dir.isDirectory() || dir.equals(cur)) continue;
            if (shownRecent == 0) listFolders.addView(Ui.sectionTitle(this, getString(R.string.places_recent_folders)));
            listFolders.addView(Ui.rowView(this, listFolders, new Row(R.drawable.ic_folder, false, dir.getName(), null, false, false),
                    v -> drawerGo(dir)));
            if (++shownRecent == 3) break;
        }

        listFolders.addView(Ui.sectionTitle(this, getString(R.string.home_tools)));
        listFolders.addView(Ui.rowView(this, listFolders,
                new Row(R.drawable.ic_chart, false, getString(R.string.home_analysis), null, false, false),
                v -> {
                    drawerRoot.closeDrawer(placesPanel);
                    startActivity(new Intent(this, StorageActivity.class));
                }));
        listFolders.addView(Ui.rowView(this, listFolders,
                new Row(R.drawable.ic_archive, false, getString(R.string.fm_largest), null, false, false),
                v -> {
                    drawerRoot.closeDrawer(placesPanel);
                    clearSelectionQuiet();
                    mode = M_LARGEST;
                    refresh();
                }));
        Ui.group(this, listFolders);
        clearGlass(listFolders);
    }

    private LinearLayout.LayoutParams tileParams() {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    }

    /** One square shortcut: an accent glyph on a soft rounded tile with a short name under it. */
    private View placeTile(int icon, String label, final Runnable open) {
        LinearLayout tile = new LinearLayout(this);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER_HORIZONTAL);
        tile.setPadding(Ui.dp(this, 2), Ui.dp(this, 4), Ui.dp(this, 2), Ui.dp(this, 8));
        ImageView iv = new ImageView(this);
        iv.setImageResource(icon);
        iv.setImageTintList(android.content.res.ColorStateList.valueOf(Ui.color(this, R.color.accent_text)));
        iv.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        iv.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        int pad = Ui.dp(this, 12);
        iv.setPadding(pad, pad, pad, pad);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Ui.color(this, R.color.accent_soft));
        bg.setCornerRadius(Ui.dp(this, 14));
        iv.setBackground(bg);
        tile.addView(iv, new LinearLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 48)));
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextSize(11.5f);
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.setGravity(Gravity.CENTER);
        t.setTextColor(Ui.color(this, R.color.text_primary));
        t.setPadding(0, Ui.dp(this, 5), 0, 0);
        tile.addView(t, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        Ui.press(this, tile);
        tile.setOnClickListener(v -> open.run());
        return tile;
    }

    private void drawerCategory(String key) {
        drawerRoot.closeDrawer(placesPanel);
        clearSelectionQuiet();
        mode = M_CAT;
        catKey = key;
        cur = defaultRoot();
        refresh();
    }

    /** One storage volume with its live "NN% used" badge (same wording as the path pill and the home tiles). */
    private void volumeRow(final File root, String label) {
        Row r = new Row(R.drawable.ic_drive, false, label, null, false, false);
        try {
            StatFs st = new StatFs(root.getAbsolutePath());
            long total = st.getTotalBytes();
            long used = Math.max(0, total - st.getAvailableBytes());
            if (total <= 0) throw new IllegalStateException();
            int pct = (int) Math.round(used * 100.0 / total);
            r.badge(getString(R.string.home_used_pct, pct), Ui.color(this, pct > 90 ? R.color.bad : R.color.accent_text));
        } catch (Exception ignored) {
        }
        listFolders.addView(Ui.rowView(this, listFolders, r, v -> drawerGo(root)));
    }

    private void shortcutRow(int icon, String label, final File dir) {
        if (dir == null || !dir.exists()) return;
        listFolders.addView(Ui.rowView(this, listFolders, new Row(icon, false, label, null, false, false),
                v -> drawerGo(dir)));
    }

    /** Starred files/folders, each a direct shortcut; "Edit" drops into the full favorites view to add/remove. */
    private void buildFavTab() {
        final List<String> paths = new ArrayList<>(Store.favorites(this));
        final long my = ++favGen;
        io.execute(() -> {
            final List<Entry> favs = new ArrayList<>();
            for (String p : paths) {
                File f = new File(p);
                if (f.exists()) favs.add(new Entry(f));
            }
            post(() -> {
                if (my != favGen || isFinishing() || isDestroyed()) return;
                fillFavTab(favs);
            });
        });
    }

    private void fillFavTab(List<Entry> favs) {
        listFav.removeAllViews();
        if (favs.isEmpty()) {
            listFav.addView(Ui.body(this, getString(R.string.places_no_favs), 14, R.color.text_hint));
            return;
        }
        for (final Entry e : favs) {
            int t = typeOf(e);
            listFav.addView(Ui.rowView(this, listFav,
                    new Row(iconFor(t), false, e.name, e.f.getParent(), false, false).tint(Ui.color(this, colorFor(t))),
                    v -> drawerGo(e.dir ? e.f : e.f.getParentFile())));
        }
        Ui.group(this, listFav);
    }

    /** Recently visited folders (newest first); "Clear" empties the stored list. */
    private void buildHistoryTab() {
        listHistory.removeAllViews();
        List<String> recent = Store.recentPlaces(this);
        if (recent.isEmpty()) {
            listHistory.addView(Ui.body(this, getString(R.string.places_no_history), 14, R.color.text_hint));
            return;
        }
        for (final String p : recent) {
            File f = new File(p);
            if (!f.isDirectory()) continue;
            listHistory.addView(Ui.rowView(this, listHistory,
                    new Row(R.drawable.ic_folder, false, f.getName(), f.getParent(), false, false),
                    v -> drawerGo(f)));
        }
        Ui.group(this, listHistory);
    }

    // ------------------------------------------------------------------ menus: more

    private void overflowMenu(View anchor) {
        GlassMenu.with(this)
                .row(R.drawable.ic_refresh, getString(R.string.refresh), this::refresh)
                .row(R.drawable.ic_add, getString(R.string.fm_new), this::newMenu)
                .row(R.drawable.ic_check_circle, getString(R.string.fm_select_all), this::selectAll)
                .row(R.drawable.ic_chart, getString(R.string.home_analysis),
                        () -> startActivity(new Intent(this, StorageActivity.class)))
                .show(anchor);
    }

    // ------------------------------------------------------------------ types / icons

    private static String extOf(String name) {
        return Cats.extOf(name);
    }

    private static boolean isLink(File f) {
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

    /** Chip fill for a file type: always one of the iOS system colours (never the user's accent palette). */
    static int chipColorFor(int t) {
        int c = Cats.colorFor(t);
        return c == R.color.accent_text ? R.color.info : c == R.color.text_secondary ? R.color.text_hint : c;
    }

    private static String mimeOf(File f) {
        return Cats.mimeOf(f);
    }

    private Set<String> favCache;

    /** A fresh copy the caller may modify; the cached read-only view is rebuilt afterwards. */
    private Set<String> favs() {
        favCache = null;
        return Store.favorites(this);
    }

    private Set<String> pinCache;

    private Set<String> pinSet() {
        if (pinCache == null) pinCache = Store.pins(this);
        return pinCache;
    }

    private void togglePin(List<File> files, boolean remove) {
        Set<String> s = Store.pins(this);
        if (remove) s.removeAll(paths(files));
        else s.addAll(paths(files));
        Store.setPins(this, s);
        pinCache = null;
        clearSelection();
        refresh();
        toast(remove ? R.string.fm_unpinned : R.string.fm_pinned);
    }

    private Set<String> favSet() {
        if (favCache == null) favCache = Store.favorites(this);
        return favCache;
    }

    // ------------------------------------------------------------------ list adapter

    /** Drops the queued or running decode of a row view whose holder was recycled or rebound. */
    private void cancelThumb(ImageView thumb) {
        Object job = thumb.getTag(R.id.tag_thumb_job);
        if (job instanceof java.util.concurrent.Future) {
            ((java.util.concurrent.Future<?>) job).cancel(true);
            thumbIo.remove((Runnable) job);
        }
        thumb.setTag(R.id.tag_thumb_job, null);
    }

    /** After the list stops scrolling: starts the thumbnails of the rows on screen that still show their icon. */
    private void loadVisibleThumbs() {
        if (rv == null) return;
        for (int i = 0; i < rv.getChildCount(); i++) {
            RecyclerView.ViewHolder vh = rv.getChildViewHolder(rv.getChildAt(i));
            if (!(vh instanceof FileAdapter.VH)) continue;
            FileAdapter.VH h = (FileAdapter.VH) vh;
            Entry e = adapter.entryAt(vh.getBindingAdapterPosition());
            if (e == null || e.dir || h.thumb.getVisibility() == View.VISIBLE) continue;
            int type = typeOf(e);
            if (type != T_IMG && type != T_APK && type != T_VID) continue;
            if (!e.path().equals(h.thumb.getTag())) continue;
            if (e.thumbKey == null) e.thumbKey = e.path() + "|" + e.mod;
            Bitmap b = thumbs.get(e.thumbKey);
            if (b != null) {
                h.thumb.setImageBitmap(b);
                h.thumb.setVisibility(View.VISIBLE);
                h.icon.setVisibility(View.INVISIBLE);
            } else if (h.thumb.getTag(R.id.tag_thumb_job) == null) {
                loadThumb(e, type, h.thumb, h.icon);
            }
        }
    }

    private void loadThumb(final Entry e, final int type, final ImageView thumb, final ImageView icon) {
        final String path = e.f.getAbsolutePath();
        final String key = path + "|" + e.mod;
        cancelThumb(thumb);
        java.util.concurrent.FutureTask<Void> task = new java.util.concurrent.FutureTask<Void>(() -> {
            if (!path.equals(thumb.getTag())) return;   // scrolled away before we got to it
            Bitmap b = thumbs.get(key);   // an earlier duplicate request may have finished already
            try {
                if (b != null) {
                    // nothing to decode
                } else if (type == T_IMG) {
                    BitmapFactory.Options o = new BitmapFactory.Options();
                    o.inJustDecodeBounds = true;
                    BitmapFactory.decodeFile(path, o);
                    int s = 1;
                    int max = Math.max(o.outWidth, o.outHeight);
                    while (max / s > 192) s *= 2;
                    BitmapFactory.Options o2 = new BitmapFactory.Options();
                    o2.inSampleSize = Math.max(1, s);
                    b = BitmapFactory.decodeFile(path, o2);
                } else if (type == T_VID) {
                    android.media.MediaMetadataRetriever mmr = new android.media.MediaMetadataRetriever();
                    try {
                        mmr.setDataSource(path);
                        Bitmap frame = mmr.getFrameAtTime(1000000L, android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                        if (frame != null) {
                            int max = Math.max(frame.getWidth(), frame.getHeight());
                            b = max > 192
                                    ? Bitmap.createScaledBitmap(frame, Math.max(1, frame.getWidth() * 192 / max),
                                    Math.max(1, frame.getHeight() * 192 / max), true)
                                    : frame;
                            if (b != frame) frame.recycle();
                        }
                    } finally {
                        try {
                            mmr.release();
                        } catch (Exception ignored) {
                        }
                    }
                } else {
                    PackageManager pm = getPackageManager();
                    PackageInfo pi = pm.getPackageArchiveInfo(path, 0);
                    if (pi != null && pi.applicationInfo != null) {
                        ApplicationInfo ai = pi.applicationInfo;
                        ai.sourceDir = path;
                        ai.publicSourceDir = path;
                        Drawable d = ai.loadIcon(pm);
                        int w = Math.max(1, d.getIntrinsicWidth());
                        int h = Math.max(1, d.getIntrinsicHeight());
                        b = Bitmap.createBitmap(Math.min(w, 192), Math.min(h, 192), Bitmap.Config.ARGB_8888);
                        Canvas c = new Canvas(b);
                        d.setBounds(0, 0, c.getWidth(), c.getHeight());
                        d.draw(c);
                    }
                }
            } catch (Throwable ignored) {
            }
            if (b == null) return;
            final Bitmap fb = b;
            thumbs.put(key, fb);
            post(() -> {
                if (path.equals(thumb.getTag())) {
                    thumb.setImageBitmap(fb);
                    thumb.setVisibility(View.VISIBLE);
                    icon.setVisibility(View.INVISIBLE);
                    Fx.fadeIn(thumb, 120);
                }
            });
        }, null);
        thumb.setTag(R.id.tag_thumb_job, task);
        try {
            thumbIo.execute(task);
        } catch (java.util.concurrent.RejectedExecutionException ignored) {
        }
    }

    // ------------------------------------------------------------------ selection

    private void onItemClick(Entry e) {
        if (!selected.isEmpty() && !(pick && e.dir)) {
            toggleSelect(e);
            return;
        }
        if (e.dir) {
            fromCat = false;
            navigate(e.f);
        } else {
            openFile(e);
        }
    }

    /** Swipe a file row toward the end to share it, with the action colour revealed. Deleting is never a swipe. */
    private androidx.recyclerview.widget.ItemTouchHelper.SimpleCallback swipeCallback() {
        final android.graphics.Paint paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        final Drawable send = androidx.core.content.ContextCompat.getDrawable(this, R.drawable.ic_share).mutate();
        send.setTint(0xFFFFFFFF);
        final int pad = Ui.dp(this, 28);
        final int half = Ui.dp(this, 11);
        return new androidx.recyclerview.widget.ItemTouchHelper.SimpleCallback(0,
                androidx.recyclerview.widget.ItemTouchHelper.END) {
            @Override
            public boolean onMove(RecyclerView r, RecyclerView.ViewHolder a, RecyclerView.ViewHolder b) {
                return false;
            }

            @Override
            public int getSwipeDirs(RecyclerView r, RecyclerView.ViewHolder vh) {
                if (vh.getBindingAdapter() != adapter || pick || pickDir || saveName != null || !selected.isEmpty()) return 0;
                Entry e = adapter.entryAt(vh.getBindingAdapterPosition());
                if (e == null || e.dir) return 0;
                return androidx.recyclerview.widget.ItemTouchHelper.END;
            }

            @Override
            public float getSwipeThreshold(RecyclerView.ViewHolder vh) {
                return 0.35f;
            }

            @Override
            public void onSwiped(RecyclerView.ViewHolder vh, int direction) {
                int pos = vh.getBindingAdapterPosition();
                Entry e = pos < 0 ? null : adapter.entryAt(pos);
                if (pos >= 0) adapter.notifyItemChanged(pos);   // the row snaps back; the action asks or opens its own sheet
                if (e != null) share(java.util.Collections.singletonList(e.f));
            }

            @Override
            public void onChildDraw(Canvas c, RecyclerView r, RecyclerView.ViewHolder vh, float dX, float dY,
                                    int state, boolean active) {
                if (state == androidx.recyclerview.widget.ItemTouchHelper.ACTION_STATE_SWIPE && dX != 0f) {
                    View v = vh.itemView;
                    paint.setColor(Ui.color(FileManagerActivity.this, R.color.accent));
                    View card = v.findViewById(R.id.card);
                    float left = v.getLeft() + (card == null ? v.getPaddingLeft() : card.getLeft());
                    float right = card == null ? v.getRight() - v.getPaddingRight() : v.getLeft() + card.getRight();
                    float top = v.getTop() + (card == null ? 0 : card.getTop());
                    float bottom = card == null ? v.getBottom() : v.getTop() + card.getBottom();
                    float l = dX > 0 ? left : Math.max(left, right + dX);
                    float rt = dX > 0 ? Math.min(right, left + dX) : right;
                    if (rt > l) {
                        c.drawRect(l, top, rt, bottom, paint);
                        if (rt - l > Ui.dp(FileManagerActivity.this, 56)) {
                            Drawable d = send;
                            int cx = Math.round(dX > 0 ? l + pad : rt - pad);
                            int cy = (v.getTop() + v.getBottom()) / 2;
                            d.setBounds(cx - half, cy - half, cx + half, cy + half);
                            d.draw(c);
                        }
                    }
                }
                super.onChildDraw(c, r, vh, dX, dY, state, active);
            }
        };
    }

    private void toggleSelect(Entry e) {
        String p = e.path();
        if (!selected.remove(p)) selected.add(p);
        Fx.light(rv);
        updateChrome();
    }

    private void selectAll() {
        if (selected.size() == shown.size()) {
            selected.clear();
        } else {
            for (Entry e : shown) selected.add(e.f.getAbsolutePath());
        }
        updateChrome();
    }

    private void clearSelection() {
        selected.clear();
        updateChrome();
    }

    private void clearSelectionQuiet() {
        selected.clear();
    }

    private List<File> selectedFiles() {
        List<File> out = new ArrayList<>();
        for (Entry e : shown) if (selected.contains(e.f.getAbsolutePath())) out.add(e.f);
        return out;
    }

    /** Returns the open folder to PickActivity (folder pick and save-as modes). */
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

    /** Returns every selected file to PickActivity (folders in the selection are skipped). */
    private void finishPick() {
        ArrayList<String> paths = new ArrayList<>();
        // by path, not by what is on screen: the choice may span several folders
        for (String p : selected) {
            File f = new File(p);
            if (f.isFile() || (pickMulti && f.isDirectory())) paths.add(p);
        }
        if (paths.isEmpty()) return;
        setResult(RESULT_OK, new Intent().putStringArrayListExtra("picked_all", paths));
        finish();
    }

    private void toClipboard(boolean cut) {
        List<File> files = selectedFiles();
        if (files.isEmpty()) return;
        clip.clear();
        clip.addAll(files);
        clipCut = cut;
        selected.clear();
        updateChrome();
        toast(R.string.fm_clip_hint);
    }

    // ------------------------------------------------------------------ opening

    private void openFile(Entry e) {
        if (pickDir || saveName != null) {
            toast(pickDir ? R.string.pick_dir_hint : R.string.pick_save_hint);
            return;
        }
        if (pick) {
            if (pickMulti) {   // picking several: every tap adds / removes, the check button confirms
                String key = e.f.getAbsolutePath();
                if (!selected.remove(key)) selected.add(key);
                Fx.light(rv);
                updateChrome();
            } else {   // a plain tap picks the file and returns at once, no confirm button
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
        Opener.open(this, e.f, rowScaleUp(e));
    }

    /** The viewer grows out of the tapped row; null when there is no motion or the row is not on screen. */
    private android.os.Bundle rowScaleUp(Entry e) {
        try {
            if (!Fx.motion(this)) return null;
            FileAdapter.VH h = adapter.holderFor(rv, e.path());
            if (h == null || !h.itemView.isShown() || h.itemView.getWidth() == 0) return null;
            return android.app.ActivityOptions.makeScaleUpAnimation(h.itemView, 0, 0,
                    h.itemView.getWidth(), h.itemView.getHeight()).toBundle();
        } catch (Throwable t) {
            return null;
        }
    }

    private void openExternal(File f, boolean chooser) {
        Opener.external(this, f, chooser);
    }

    private void zipMenu(final File zip) {
        ActionSheet.with(this).title(zip.getName())
                .row(R.drawable.ic_archive, getString(R.string.fm_zip_view), () -> listZip(zip))
                .row(R.drawable.ic_extract, getString(R.string.fm_extract_here), () -> extract(zip, false))
                .row(R.drawable.ic_extract_folder, getString(R.string.fm_extract_folder), () -> extract(zip, true))
                .row(R.drawable.ic_open, getString(R.string.fm_open_with), () -> openExternal(zip, true))
                .show();
    }

    private void listZip(final File zip) {
        loading(true);
        io.execute(() -> {
            final StringBuilder sb = new StringBuilder();
            String err = null;
            try (Arc arc = Arc.open(zip)) {
                int n = 0;
                int total = arc.items.size();
                for (Arc.Item ze : arc.items) {
                    if (n >= 300) break;
                    sb.append(ze.dir ? "▸ " : "• ").append(ze.name);
                    if (!ze.dir && ze.size >= 0) sb.append("  (").append(Fmt.size(ze.size)).append(")");
                    sb.append('\n');
                    n++;
                }
                if (total > n) sb.append("…  +").append(total - n);
            } catch (Arc.Unsupported ex) {
                err = getString(ex.encrypted ? R.string.zip_encrypted : R.string.zip_unsupported);
            } catch (Exception ex) {
                err = String.valueOf(ex.getMessage());
            }
            final String e2 = err;
            post(() -> {
                loading(false);
                info(zip.getName(), e2 != null ? e2 : sb.toString());
            });
        });
    }

    private void info(String title, String msg) {
        new Dlg(this).setTitle(title).setMessage(msg)
                .setPositiveButton(android.R.string.ok, null).show();
    }

    // ------------------------------------------------------------------ menus

    private void saveSort() {
        prefs.edit().putInt("sort", sortMode).putBoolean("desc", sortDesc)
                .putBoolean("hidden", showHidden).apply();
        refresh();
    }

    /** A new order needs no disk access: the rows already loaded are sorted again. */
    private void applySort() {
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

    private void sortMenu() {
        int[] names = {R.string.fm_sort_name, R.string.fm_sort_date, R.string.fm_sort_size, R.string.fm_sort_type};
        int[] icons = {R.drawable.ic_sort, R.drawable.ic_clock, R.drawable.ic_chart, R.drawable.ic_file};
        ActionSheet.Builder b = ActionSheet.with(this).title(getString(R.string.fm_sort))
                .section(R.string.as_sort_by);
        for (int i = 0; i < names.length; i++) {
            final int which = i;
            b.row(new ActionSheet.Row(icons[i], getString(names[i])).checked(i == sortMode).onClick(() -> {
                sortMode = which;
                applySort();
            }));
        }
        b.section(R.string.as_order);
        b.segment(new CharSequence[]{getString(R.string.as_asc), getString(R.string.as_desc)}, sortDesc ? 1 : 0, i -> {
            sortDesc = i == 1;
            applySort();
        });
        b.section(R.string.as_view);
        b.row(new ActionSheet.Row(R.drawable.ic_eye, getString(R.string.fm_show_hidden)).toggle(showHidden, on -> {
            showHidden = on;
            saveSort();
        }));
        b.show();
    }

    private View navBar;
    private android.widget.ImageButton fab;
    private View headerView;

    /** Floating "+" (new folder / file / import) in thumb reach. */
    private void buildFab() {
        if (!pickDir && saveName == null) {   // everyday browsing: "+" lives in the header and covers no file
            fab = headerView.findViewById(R.id.btnNew);
            fab.setOnClickListener(v -> newMenu());
            fab.setVisibility(mode == M_DIR && selected.isEmpty() ? View.VISIBLE : View.GONE);
            return;
        }
        if (!(rv.getParent() instanceof FrameLayout)) return;
        fab = new android.widget.ImageButton(this);
        fab.setImageResource(R.drawable.ic_add);
        fab.setImageTintList(android.content.res.ColorStateList.valueOf(Ui.color(this, R.color.on_accent)));
        fab.setBackgroundResource(R.drawable.bg_fab);
        fab.setElevation(Ui.dp(this, 8));
        fab.setScaleType(android.widget.ImageView.ScaleType.CENTER);
        fab.setContentDescription(getString(R.string.fm_new));
        fab.setElevation(Ui.dp(this, 6));
        Ui.press(this, fab);
        fab.setOnClickListener(v -> newMenu());
        if (pickDir || saveName != null) {
            // choosing a folder (or a place to save) for another app: the button confirms the open folder
            fab.setImageResource(R.drawable.ic_check);
            fab.setContentDescription(getString(R.string.pick_this_folder));
            fab.setOnClickListener(v -> finishDir());
        }
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Ui.dp(this, 58), Ui.dp(this, 58),
                android.view.Gravity.BOTTOM | android.view.Gravity.END);
        lp.setMargins(Ui.dp(this, 18), Ui.dp(this, 18), Ui.dp(this, 18), Ui.dp(this, 18));
        ((FrameLayout) rv.getParent()).addView(fab, lp);
        // the bottom bars float over the list: keep the button above them
        rv.addOnLayoutChangeListener((lv, x1, y1, x2, y2, x3, y3, x4, y4) ->
                fab.setTranslationY(-Math.max(0, lv.getPaddingBottom() - Ui.dp(FileManagerActivity.this, 24))));
        fab.setVisibility(mode == M_DIR && selected.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void newMenu() {
        ActionSheet.with(this).title(getString(R.string.fm_new))
                .row(R.drawable.ic_folder, getString(R.string.fm_new_folder), () -> {
                    if (mode != M_DIR) toast(R.string.fm_open_folder_first);
                    else newItemDialog(true);
                })
                .row(R.drawable.ic_file_text, getString(R.string.fm_new_file), () -> {
                    if (mode != M_DIR) toast(R.string.fm_open_folder_first);
                    else newItemDialog(false);
                })
                .row(R.drawable.ic_download, getString(R.string.fm_import_files), () -> {
                    if (mode != M_DIR) toast(R.string.fm_open_folder_first);
                    else importLauncher.launch("*/*");
                })
                .show();
    }

    private void newItemDialog(final boolean folder) {
        LinearLayout box = Ui.box(this);
        final EditText name = Ui.edit(this, getString(R.string.fm_name_hint), null);
        box.addView(name);
        new Dlg(this)
                .setTitle(folder ? R.string.fm_new_folder : R.string.fm_new_file)
                .setView(box)
                .validate(() -> {
                    String n = name.getText().toString().trim();
                    if (!validName(n)) return R.string.fm_bad_name;
                    return new File(cur, n).exists() ? R.string.fm_exists : 0;
                })
                .setPositiveButton(R.string.create, (d, w) -> {
                    String n = name.getText().toString().trim();
                    if (!validName(n)) {
                        toast(R.string.fm_bad_name);
                        return;
                    }
                    File t = new File(cur, n);
                    if (t.exists()) {
                        toast(R.string.fm_exists);
                        return;
                    }
                    final File dir = cur;
                    io.execute(() -> {
                        boolean made;
                        try {
                            made = folder ? t.mkdirs() : t.createNewFile();
                        } catch (IOException ex) {
                            made = false;
                        }
                        final boolean ok = made;
                        final Entry ne = ok ? new Entry(t) : null;
                        if (ok) rescan(new String[]{t.getAbsolutePath()});
                        post(() -> {
                            if (!ok) {
                                toast(R.string.fm_create_failed);
                                return;
                            }
                            if (mode == M_DIR && dir != null && dir.equals(cur)) {
                                flagNew(t.getAbsolutePath());
                                Map<String, Entry> upd = new LinkedHashMap<>();
                                upd.put(t.getAbsolutePath(), ne);
                                applyDelta(upd);
                            } else {
                                refresh(true);
                            }
                            if (!folder && !isFinishing() && !isDestroyed()) Opener.open(this, t, true, true);
                        });
                    });
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private static boolean validName(String n) {
        return !n.isEmpty() && !n.contains("/") && !n.equals(".") && !n.equals("..") && n.length() <= 200;
    }

    private void moreMenu() {
        if (selectedFiles().isEmpty()) return;
        SelectionSheet.show(this, new SelectionSheet.Host() {
            @Override
            public List<File> files() {
                return selectedFiles();
            }

            @Override
            public void onShare() {
                FileManagerActivity.this.share(selectedFiles());
            }

            @Override
            public void onCopy() {
                FileManagerActivity.this.toClipboard(false);
            }

            @Override
            public void onDetails() {
                showDetails(selectedFiles());
            }

            @Override
            public void onMove() {
                FileManagerActivity.this.toClipboard(true);
            }

            @Override
            public void onCompress() {
                FileManagerActivity.this.compress(selectedFiles());
            }

            @Override
            public void onDelete() {
                FileManagerActivity.this.deleteSelected();
            }

            @Override
            public void onSelectAll() {
                FileManagerActivity.this.selectAll();
            }

            @Override
            public void onMore() {
                FileManagerActivity.this.moreActions();
            }
        });
    }

    /** The full list of per-selection actions, in groups: open and edit, organize, and a last danger card. */
    private void moreActions() {
        final List<File> files = selectedFiles();
        if (files.isEmpty()) return;
        final boolean single = files.size() == 1;
        final File one = files.get(0);
        final boolean isFile = single && !one.isDirectory();
        final boolean isZip = isFile && Arc.browsable(one.getName());
        final boolean anyFile = hasFile(files);
        final boolean allFav = favs().containsAll(paths(files));
        final boolean allPinned = Store.pins(this).containsAll(paths(files));

        ActionSheet.Builder b = ActionSheet.with(this)
                .title(single ? one.getName() : getString(R.string.fm_selected_n, files.size()));
        if (single) {
            b.subtitle(one.isDirectory() ? Fmt.date(one.lastModified())
                    : Fmt.size(one.length()) + "  \u00B7  " + Fmt.date(one.lastModified()));
        }

        if (isFile || single) {
            b.section(R.string.as_open_edit);
            if (isFile) b.row(R.drawable.ic_open, getString(R.string.fm_open_with), () -> openExternal(one, true));
            if (isFile && isOfficeEditable(one)) {
                b.row(R.drawable.ic_edit, getString(R.string.de_edit), () -> DocEditActivity.open(this, one));
            }
            if (single) b.row(R.drawable.ic_rename, getString(R.string.fm_rename), () -> renameDialog(one));
            if (isFile && PdfConvert.canConvert(Cats.extOf(one.getName()))) {
                b.row(R.drawable.ic_pdf_out, getString(R.string.pdf_convert), () -> PdfConvert.file(this, one, null));
            }
        }

        b.section(R.string.as_organize);
        b.row(R.drawable.ic_archive, getString(R.string.fm_compress), () -> compress(files));
        if (isZip) {
            b.row(R.drawable.ic_extract, getString(R.string.fm_extract_here), () -> extract(one, false));
            b.row(R.drawable.ic_extract_folder, getString(R.string.fm_extract_folder), () -> extract(one, true));
        }
        b.row(R.drawable.ic_pin, getString(allPinned ? R.string.fm_unpin : R.string.fm_pin),
                () -> togglePin(files, allPinned));
        b.row(R.drawable.ic_star, getString(allFav ? R.string.fm_unfavorite : R.string.fm_favorite),
                () -> toggleFav(files, allFav));
        if (anyFile) b.row(R.drawable.ic_share, getString(R.string.share), () -> share(files));
        b.row(R.drawable.ic_info, getString(R.string.fm_details), () -> showDetails(files));
        if (single) b.row(R.drawable.ic_link, getString(R.string.fm_copy_path), () -> copyText(one.getAbsolutePath()));
        if (anyFile && Store.vaultBtn(this)) {
            b.row(R.drawable.ic_lock, getString(R.string.v_menu_protect), () -> VaultActivity.protect(this, files, () -> {
                clearSelection();
                refresh();
            }));
        }

        b.section((CharSequence) null);
        b.row(new ActionSheet.Row(R.drawable.ic_shred, getString(R.string.sd_menu)).danger()
                .onClick(this::secureDeleteSelected));
        b.show();
    }

    /** Word (docx) and Excel (xlsx) files can be opened in the built-in editor. */
    private static boolean isOfficeEditable(File f) {
        String e = Cats.extOf(f.getName());
        return e.equals("docx") || e.equals("xlsx");
    }

    private static boolean hasFile(List<File> files) {
        for (File f : files) if (f.isFile()) return true;
        return false;
    }

    private static List<String> paths(List<File> files) {
        List<String> out = new ArrayList<>();
        for (File f : files) out.add(f.getAbsolutePath());
        return out;
    }

    private void toggleFav(List<File> files, boolean remove) {
        Set<String> s = favs();
        if (remove) s.removeAll(paths(files));
        else s.addAll(paths(files));
        Store.setFavorites(this, s);
        clearSelection();
        if (mode == M_FAV) refresh();
        toast(remove ? R.string.fm_unfavorited : R.string.fm_favorited);
    }

    private void copyText(String text) {
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText("path", text));
            Flash.ok(this, R.string.copied);
        }
    }

    // ------------------------------------------------------------------ operations

    private void error(Exception e) {
        if (e instanceof Cancel) {
            toast(R.string.fm_cancelled);
            return;
        }
        String m = e.getMessage() == null ? e.toString() : e.getMessage();
        info(getString(R.string.error), m);
    }

    private void showBusy(String text) {
        hideBusy();
        cancelled = false;
        LinearLayout box = Ui.box(this);
        box.setPadding(Ui.dp(this, 22), Ui.dp(this, 14), Ui.dp(this, 22), Ui.dp(this, 8));
        busyBox = new BusyBox(this, text);
        busyText = busyBox.text;
        bgHidden = false;
        endOp(null);   // a window replaced by a newer one must not leave its notification behind
        opToken = OpService.begin(this, text, () -> cancelled = true);
        busy = new Dlg(this).setTitle(R.string.working).setView(busyBox.view)
                .setCancelable(false)
                .setNegativeButton(R.string.cancel, (d, w) -> cancelled = true)
                .setNeutralButton(R.string.op_hide, (d, w) -> {
                    bgHidden = true;
                    busy = null;
                    busyText = null;
                    busyBox = null;
                    if (Build.VERSION.SDK_INT >= 33 && !Notifs.allowed(this)) {
                        requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 71);
                    }
                    toast(R.string.op_hidden);
                })
                .create();
        busy.show();
        Flash.busy(this, text);
    }

    private volatile boolean bgHidden;
    private volatile int opToken;
    private String pendingBusy;
    private final Runnable busyPending = () -> {
        String t = pendingBusy;
        pendingBusy = null;
        if (t != null && !isFinishing() && !isDestroyed()) showBusy(t);
    };

    /** Quick operations finish before the progress window would have appeared, so it only shows for slow ones. */
    private void showBusyLater(String text) {
        cancelled = false;
        pendingBusy = text;
        ui.removeCallbacks(busyPending);
        ui.postDelayed(busyPending, 450);
    }

    /** Ends the background notification; when the progress window was hidden the result is announced there. */
    private void opDone(String message) {
        endOp(bgHidden && message != null ? message : null);
        bgHidden = false;
    }

    /** Thread-safe and idempotent: may run on a worker even after the screen is gone, so the notification can never be stranded. */
    private synchronized void endOp(String doneText) {
        int t = opToken;
        opToken = 0;
        if (t != 0) OpService.end(t, doneText);
    }

    private volatile long lastBusyPost;

    private void setBusy(final String t) {
        long now = android.os.SystemClock.uptimeMillis();
        if (now - lastBusyPost < 150) return;   // thousands of small files used to flood the UI thread with updates
        lastBusyPost = now;
        OpService.update(t, -1);
        post(() -> {
            if (busyText != null) busyText.setText(t);
        });
    }

    private void hideBusy() {
        pendingBusy = null;
        ui.removeCallbacks(busyPending);
        if (busy != null) {
            try {
                busy.dismiss();
            } catch (Exception ignored) {
            }
            busy = null;
        }
        busyText = null;
        busyBox = null;
    }

    private void setBusyPercent(final int pct) {
        OpService.update(null, pct);
        post(() -> {
            if (busyBox != null) busyBox.setPercent(pct);
        });
    }

    private void opBegin(long total) {
        opDone.set(0);
        opTotal = total;
        opT0 = android.os.SystemClock.uptimeMillis();
        opLastUi = 0;
    }

    /** Bytes copied so far: drives the percentage and the transfer speed of the progress window. */
    private void opAdd(long n) {
        long total = opTotal;
        if (total <= 0) return;
        long d = opDone.addAndGet(n);
        long now = android.os.SystemClock.uptimeMillis();
        if (now - opLastUi < 120) return;
        opLastUi = now;
        final int pct = (int) Math.min(99, d * 100 / total);
        final long bps = d * 1000L / Math.max(1L, now - opT0);
        OpService.update(null, pct);
        post(() -> {
            if (busyBox != null) busyBox.setProgress(pct, bps);
        });
    }

    /** Patches only the touched names of the open folder; falls back to one quiet refresh when nothing is known. */
    private void settleList() {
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

    private void runTask(String text, final Work w) {
        showBusyLater(text);
        io.execute(() -> {
            String msg = null;
            Exception err = null;
            try {
                msg = w.run();
            } catch (Exception e) {
                err = e;
            } catch (Throwable t) {
                err = new IOException(String.valueOf(t));
            }
            final String m = msg;
            final Exception er = err;
            opDone(er != null ? (er instanceof Cancel ? null : getString(R.string.error)) : m);
            post(() -> {
                final Runnable fin = () -> {
                    if (er != null) {
                        if (er instanceof Cancel) Flash.hide();
                        else Flash.err(this, R.string.error);
                        error(er);
                    } else {
                        if (m != null) Flash.ok(this, m);
                        else Flash.hide();
                        Fx.done(rv);
                    }
                    opTotal = 0;
                    settleList();
                };
                if (er == null && busy != null && busy.isShowing() && busyBox != null && Fx.motion(this)) {
                    busyBox.pulse();   // a gentle pulse, then the window goes away
                    ui.postDelayed(() -> {
                        hideBusy();
                        fin.run();
                    }, 260);
                } else {
                    hideBusy();
                    fin.run();
                }
            });
        });
    }

    private static File unique(File dir, String name) {
        File f = new File(dir, name);
        if (!f.exists()) return f;
        String base = name;
        String ext = "";
        int i = name.lastIndexOf('.');
        if (i > 0) {
            base = name.substring(0, i);
            ext = name.substring(i);
        }
        int n = 1;
        while (true) {
            File c = new File(dir, base + " (" + n + ")" + ext);
            if (!c.exists()) return c;
            n++;
        }
    }

    private static String stripExt(String n) {
        int i = n.lastIndexOf('.');
        return i > 0 ? n.substring(0, i) : n;
    }

    private static final long BIG_FILE = 8L << 20;

    private void copyTree(File src, File dst) throws IOException {
        final List<File[]> jobs = new ArrayList<>();
        planCopy(src, dst, jobs, 0);
        if (jobs.isEmpty()) return;
        final List<File[]> small = new ArrayList<>();
        final List<File[]> big = new ArrayList<>();
        for (File[] j : jobs) (j[0].length() >= BIG_FILE ? big : small).add(j);
        // large files one after another on this thread (the disk is the limit), small ones side by side
        for (File[] j : big) copyOne(j[0], j[1]);
        if (small.size() < 4) {
            for (File[] j : small) copyOne(j[0], j[1]);
            return;
        }
        final java.util.concurrent.atomic.AtomicInteger next = new java.util.concurrent.atomic.AtomicInteger();
        final java.util.concurrent.atomic.AtomicReference<Throwable> fail = new java.util.concurrent.atomic.AtomicReference<>();
        final int n = Math.min(4, Math.max(2, Runtime.getRuntime().availableProcessors() / 2));
        final java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(n);
        for (int k = 0; k < n; k++) {
            Thread w = new Thread(() -> {
                try {
                    int i;
                    while (fail.get() == null && (i = next.getAndIncrement()) < small.size()) {
                        File[] j = small.get(i);
                        copyOne(j[0], j[1]);
                    }
                } catch (Throwable ex) {
                    fail.compareAndSet(null, ex);
                } finally {
                    done.countDown();
                }
            }, "copy-" + k);
            w.start();
        }
        try {
            done.await();
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            fail.compareAndSet(null, ie);
        }
        Throwable f = fail.get();
        if (f instanceof IOException) throw (IOException) f;
        if (f instanceof RuntimeException) throw (RuntimeException) f;
        if (f != null) throw new IOException(String.valueOf(f.getMessage()));
    }

    /** Creates the folders (cheap) and lists the files to copy, so the copying itself can run on several threads. */
    private void planCopy(File src, File dst, List<File[]> jobs, int depth) throws IOException {
        if (cancelled) throw new Cancel();
        if (depth > 200) throw new IOException(src.getName());
        if (src.isDirectory()) {
            if (!dst.exists() && !dst.mkdirs()) {
                throw new IOException(getString(R.string.fm_err_mkdir, dst.getName()));
            }
            File[] kids = src.listFiles();
            if (kids != null) for (File k : kids) planCopy(k, new File(dst, k.getName()), jobs, depth + 1);
        } else {
            jobs.add(new File[]{src, dst});
        }
    }

    private void copyOne(File src, File dst) throws IOException {
        if (cancelled) throw new Cancel();
        setBusy(src.getName());
        try (java.nio.channels.FileChannel in = new FileInputStream(src).getChannel();
             java.nio.channels.FileChannel out = new FileOutputStream(dst).getChannel()) {
            long size = in.size();
            long pos = 0;
            while (pos < size) {
                if (cancelled) throw new Cancel();
                long w = in.transferTo(pos, Math.min(8L << 20, size - pos), out);
                if (w <= 0) break;
                pos += w;
                opAdd(w);
            }
        }
        //noinspection ResultOfMethodCallIgnored
        dst.setLastModified(src.lastModified());
    }

    /** Several threads unpack a zip side by side; progress follows the bytes written. */
    private int fastZip(Arc arc, File dest, long room, final long total) throws IOException {
        if (arc.items.size() > Arc.MAX_ENTRIES) throw new IOException(getString(R.string.fm_err_zip_unsafe));
        final java.util.concurrent.atomic.AtomicLong written = new java.util.concurrent.atomic.AtomicLong();
        final int[] last = {-1};
        return FastExtract.zip(arc, dest, room, new FastExtract.Host() {
            @Override
            public boolean cancelled() {
                return FileManagerActivity.this.cancelled;
            }

            @Override
            public void name(String name) {
                setBusy(name);
            }

            @Override
            public void bytes(long n) {
                long d = written.addAndGet(n);
                if (total > 0) {
                    int pct = (int) Math.min(99, d * 100 / total);
                    if (pct != last[0]) {
                        last[0] = pct;
                        setBusyPercent(pct);
                    }
                }
            }
        });
    }

    private void copyOrClean(File src, File dst) throws IOException {
        try {
            copyTree(src, dst);
        } catch (IOException | RuntimeException e) {
            Wipe.delete(java.util.Collections.singletonList(dst), new java.util.concurrent.atomic.AtomicBoolean(), null);
            throw e;
        }
    }

    private void paste() {
        if (clip.isEmpty() || mode != M_DIR) return;
        final File dest = cur;
        if (!dest.canWrite()) {
            toast(R.string.fm_usb_ro);
            return;
        }
        final boolean cut = clipCut;
        final List<File> src = new ArrayList<>(clip);
        clip.clear();
        updatePasteBar();
        final String[] firstTarget = new String[1];
        runTask(getString(cut ? R.string.fm_moving : R.string.fm_copying), () -> {
            long sum = 0;
            if (!cut) for (File f : src) sum += treeBytes(f, null, new int[]{200000});
            opBegin(sum);
            int ok = 0;
            for (File f : src) {
                if (cancelled) throw new Cancel();
                if (!f.exists()) continue;
                if (f.isDirectory() && isInside(dest, f)) throw new IOException(getString(R.string.fm_err_into_self));
                if (cut && dest.equals(f.getParentFile())) continue;
                File target = unique(dest, f.getName());
                touched.add(target.getAbsolutePath());
                if (firstTarget[0] == null) firstTarget[0] = target.getAbsolutePath();
                if (cut) {
                    if (f.renameTo(target)) {   // same volume: instant
                        moveMarks(f, target);
                    } else {   // another volume: copy with transferTo, then remove the source
                        opBegin(treeBytes(f, null, new int[]{200000}));
                        copyOrClean(f, target);
                        Wipe.delete(java.util.Collections.singletonList(f), new java.util.concurrent.atomic.AtomicBoolean(), null);
                        moveMarks(f, target);
                    }
                    Habits.learn(this, f, target);
                    File sp = f.getParentFile();
                    if (sp != null) touched.add(f.getAbsolutePath());
                    rescan(new String[]{f.getAbsolutePath(), target.getAbsolutePath()});
                } else {
                    copyOrClean(f, target);
                    rescan(new String[]{target.getAbsolutePath()});
                }
                ok++;
            }
            if (firstTarget[0] != null) flagNew(firstTarget[0]);
            return getString(R.string.fm_done_n, ok);
        });
    }

    private void deleteSelected() {
        final List<File> files = selectedFiles();
        if (files.isEmpty()) return;
        String msg = files.size() == 1
                ? getString(R.string.delete_msg_local, files.get(0).getName())
                : getResources().getQuantityString(R.plurals.delete_msg_local_n, (int) (files.size()), files.size());
        new Dlg(this).setTitle(R.string.delete_title).setMessage(msg)
                .setPositiveButton(R.string.delete, (d, w) -> {
                    selected.clear();
                    Assistant.log(this, "delete", files.size(), "");
                    final Set<String> gone = new java.util.HashSet<>(paths(files));
                    for (java.util.Iterator<Entry> it = shown.iterator(); it.hasNext(); ) {
                        if (gone.contains(it.next().f.getAbsolutePath())) it.remove();
                    }
                    updateEmptyView();
                    updateChrome();
                    deleteFast(files);
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    /**
     * Optional permanent delete in three stages (corrupt, overwrite, delete), with an options dialog first and a
     * progress screen while it runs. Nothing goes to the trash, so there is no undo.
     */
    private void secureDeleteSelected() {
        final List<File> files = selectedFiles();
        if (files.isEmpty()) return;
        final Set<String> gone = new java.util.HashSet<>(paths(files));
        SecureDeleteSheet.show(this, files, io, r -> {
            if (isFinishing() || isDestroyed()) return;
            selected.clear();
            Assistant.log(this, "secure_delete", files.size(), "");
            for (java.util.Iterator<Entry> it = shown.iterator(); it.hasNext(); ) {
                Entry e = it.next();
                if (gone.contains(e.f.getAbsolutePath()) && !Wipe.exists(e.f)) it.remove();
            }
            updateEmptyView();
            updateChrome();
            favCache = null;
            pinCache = null;
            io.execute(() -> rescan(gone.toArray(new String[0])));
            refresh(true);
        });
    }

    /** Deleting moves the items into the in-app trash at once; the data is freed after the 5 second undo window. */
    private void deleteFast(final List<File> files) {
        io.execute(() -> {
            final Wipe.Stash st = Wipe.stash(this, files);
            Wipe.Result r = null;
            if (!st.direct.isEmpty()) r = Wipe.delete(new ArrayList<>(st.direct), new java.util.concurrent.atomic.AtomicBoolean(), null);
            List<String> removed = new ArrayList<>();
            for (File f : files) removed.add(f.getAbsolutePath());
            rescan(removed.toArray(new String[0]));
            final Wipe.Result res = r;
            post(() -> {
                scheduleTip(4000);
                Fx.done(rv);
                if (res != null && !res.failed.isEmpty()) {
                    info(getString(R.string.error), getResources().getQuantityString(R.plurals.fm_del_failed_n, (int) (res.failed.size()), res.failed.size())
                            + "\n" + android.text.TextUtils.join("\n", res.failed.subList(0, Math.min(8, res.failed.size()))));
                    refresh(true);
                }
                if (st.hidden.isEmpty()) return;
                undoBar.show(getResources().getQuantityString(R.plurals.fm_deleted_n, (int) (st.hidden.size()), st.hidden.size()), () -> undoDelete(st),
                        () -> commitDelete(st, removed));
            });
        });
    }

    private void undoDelete(final Wipe.Stash st) {
        io.execute(() -> {
            final List<File> back = TrashBin.restore(this, st);
            List<String> ps = new ArrayList<>();
            for (File f : back) {
                ps.add(f.getAbsolutePath());
                touched.add(f.getAbsolutePath());
            }
            rescan(ps.toArray(new String[0]));
            post(() -> {
                Fx.done(rv);
                settleList();
            });
        });
    }

    private void commitDelete(Wipe.Stash st, List<String> removed) {
        Set<String> fv = favs();
        if (fv.removeAll(removed)) Store.setFavorites(this, fv);
        Set<String> pv = Store.pins(this);
        if (pv.removeAll(removed)) {
            Store.setPins(this, pv);
            pinCache = null;
        }
        favCache = null;
        TrashBin.purge(this, st, null);
    }

    /** Tells the media database that these paths changed, so the gallery and music apps drop or pick them up. */
    private void rescan(String[] paths) {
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

    private void moveMarks(File from, File to) {
        String a = from.getAbsolutePath();
        String b = to.getAbsolutePath();
        Set<String> fv = favs();
        Set<String> nf = new java.util.LinkedHashSet<>();
        boolean fc = false;
        for (String x : fv) {
            if (x.equals(a) || x.startsWith(a + "/")) {
                nf.add(b + x.substring(a.length()));
                fc = true;
            } else nf.add(x);
        }
        if (fc) {
            Store.setFavorites(this, nf);
            favCache = null;
        }
        Set<String> pv = Store.pins(this);
        Set<String> np = new java.util.LinkedHashSet<>();
        boolean pc = false;
        for (String x : pv) {
            if (x.equals(a) || x.startsWith(a + "/")) {
                np.add(b + x.substring(a.length()));
                pc = true;
            } else np.add(x);
        }
        if (pc) {
            Store.setPins(this, np);
            pinCache = null;
        }
    }

    private void renameDialog(final File f) {
        LinearLayout box = Ui.box(this);
        final EditText name = Ui.edit(this, getString(R.string.fm_name_hint), f.getName());
        box.addView(name);
        new Dlg(this).setTitle(R.string.fm_rename).setView(box)
                .validate(() -> {
                    String n = name.getText().toString().trim();
                    if (!validName(n)) return R.string.fm_bad_name;
                    if (n.equals(f.getName())) return 0;
                    return new File(f.getParentFile(), n).exists() ? R.string.fm_exists : 0;
                })
                .setPositiveButton(R.string.save, (d, w) -> {
                    String n = name.getText().toString().trim();
                    if (!validName(n)) {
                        toast(R.string.fm_bad_name);
                        return;
                    }
                    if (n.equals(f.getName())) return;
                    final File t = new File(f.getParentFile(), n);
                    if (t.exists()) {
                        toast(R.string.fm_exists);
                        return;
                    }
                    clearSelection();
                    final File dir = cur;
                    io.execute(() -> {
                        boolean ok = f.renameTo(t);
                        Entry fresh0 = null;
                        if (ok) {
                            moveMarks(f, t);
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
                                flagNew(t.getAbsolutePath());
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

    private void compress(final List<File> files) {
        String def = files.size() == 1 ? stripExt(files.get(0).getName()) : getString(R.string.fm_archive_name);
        LinearLayout box = Ui.box(this);
        final EditText name = Ui.edit(this, getString(R.string.fm_name_hint), def + ".zip");
        box.addView(name);
        final CheckBox fast = Ui.check(this, R.string.fm_zip_fast, false);
        box.addView(fast);
        new Dlg(this).setTitle(R.string.fm_compress).setView(box)
                .validate(() -> validName(name.getText().toString().trim()) ? 0 : R.string.fm_bad_name)
                .setPositiveButton(R.string.create, (d, w) -> {
                    String n = name.getText().toString().trim();
                    if (!validName(n)) {
                        toast(R.string.fm_bad_name);
                        return;
                    }
                    if (!n.toLowerCase(Locale.ROOT).endsWith(".zip")) n = n + ".zip";
                    File parent = files.get(0).getParentFile();
                    if (parent == null) parent = cur;
                    doCompress(files, unique(parent, n), fast.isChecked());
                })
                .setNegativeButton(R.string.cancel, null).show();
    }

    /** Adds up the size of everything that will be packed, so the dialog can show a real percentage. */
    private static long treeBytes(File f, File skip, int[] budget) {
        if (f.equals(skip) || budget[0]-- <= 0) return 0;
        if (!f.isDirectory()) return f.length();
        if (isLink(f)) return 0;
        long t = 0;
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) t += treeBytes(k, skip, budget);
        return t;
    }

    private void doCompress(final List<File> files, final File out, final boolean fast) {
        selected.clear();
        runTask(getString(R.string.fm_compressing), () -> {
            long sum = 1;
            for (File f : files) sum += treeBytes(f, out, new int[]{200000});
            final long total = sum;
            final long[] done = {0};
            final int[] last = {-1};
            final ZipWriter.Sink sink = new ZipWriter.Sink() {
                @Override
                public void bytes(long n) {
                    done[0] += n;
                    int pct = (int) Math.min(99, done[0] * 100 / total);
                    if (pct != last[0]) {
                        last[0] = pct;
                        setBusyPercent(pct);
                    }
                }

                @Override
                public boolean cancelled() {
                    return cancelled;
                }
            };
            boolean ok = false;
            ZipWriter zw = new ZipWriter(out, sink);
            try {
                zw.setLevel(fast ? 1 : java.util.zip.Deflater.DEFAULT_COMPRESSION);
                for (File f : files) addToZip(zw, f, f.getName(), out);
                zw.close();
                ok = true;
            } catch (ZipWriter.Cancelled c) {
                throw new Cancel();
            } finally {
                if (!ok) {
                    try {
                        zw.close();
                    } catch (IOException ignored) {
                    }
                    //noinspection ResultOfMethodCallIgnored
                    out.delete();
                }
            }
            return getString(R.string.fm_created_name, out.getName());
        });
    }

    private void addToZip(ZipWriter zw, File f, String entry, File outFile) throws IOException {
        if (cancelled) throw new Cancel();
        if (f.equals(outFile)) return;
        if (isLink(f)) return;                       // never follow links out of the folder being packed
        if (f.isDirectory()) {
            zw.addDirectory(entry, f.lastModified());
            File[] kids = f.listFiles();
            if (kids != null) for (File k : kids) addToZip(zw, k, entry + "/" + k.getName(), outFile);
        } else if (f.canRead()) {
            setBusy(f.getName());
            zw.addFile(entry, f);
        }
    }

    /** Name of an archive without its extension; knows the double ones (.tar.gz, .tar.bz2, .tar.xz). */
    private static String archiveBase(String n) {
        String l = n.toLowerCase(Locale.ROOT);
        for (String d : new String[]{".tar.gz", ".tar.bz2", ".tar.xz"}) {
            if (l.endsWith(d) && n.length() > d.length()) return n.substring(0, n.length() - d.length());
        }
        for (String d : new String[]{".tgz", ".tbz2", ".txz"}) {
            if (l.endsWith(d) && n.length() > d.length()) return n.substring(0, n.length() - d.length());
        }
        return stripExt(n);
    }

    private void extract(final File zip, final boolean intoFolder) {
        Assistant.log(this, "extract", 1, zip.getName());
        selected.clear();
        File parent = SaveTarget.extractBase(this, zip);
        if (parent == null) parent = cur;
        final File dest = intoFolder ? unique(parent, archiveBase(zip.getName())) : parent;
        runTask(getString(R.string.fm_extracting), () -> {
            if (!dest.exists() && !dest.mkdirs()) throw new IOException(getString(R.string.fm_err_mkdir, dest.getName()));
            final String root = dest.getCanonicalPath() + File.separator;
            final int[] count = {0};
            final long[] written = {0};
            final int[] lastPct = {-1};
            try (Arc arc = Arc.open(zip)) {
                long total = 0;
                for (Arc.Item it : arc.items) if (!it.dir && it.size > 0) total += it.size;
                final long fTotal = total;
                final long room = Math.max(0L, dest.getUsableSpace() - 64L * 1024 * 1024);
                if (total > room) throw new IOException(getString(R.string.zip_no_space, Fmt.size(total), Fmt.size(room)));
                try {
                    if (arc.isZip() && arc.items.size() > 1) {
                        count[0] = fastZip(arc, dest, room, fTotal);
                    } else arc.walk(it -> true, (it, in) -> {
                        if (cancelled) throw new Cancel();
                        if (count[0] > Arc.MAX_ENTRIES) throw new IOException(getString(R.string.fm_err_zip_unsafe));
                        File out = new File(dest, it.name);
                        if (!out.getCanonicalPath().startsWith(root)) throw new IOException(getString(R.string.fm_err_zip_unsafe));
                        File p = out.getParentFile();
                        if (p != null) p.mkdirs();
                        setBusy(it.name);
                        final long base = written[0];
                        long t = Arc.copy(in, out, Math.max(0, room - base), new ZipWriter.Sink() {
                            long mine;

                            @Override
                            public void bytes(long n) {
                                mine += n;
                                if (fTotal > 0) {
                                    int pct = (int) Math.min(99, (base + mine) * 100 / fTotal);
                                    if (pct != lastPct[0]) {
                                        lastPct[0] = pct;
                                        setBusyPercent(pct);
                                    }
                                }
                            }

                            @Override
                            public boolean cancelled() {
                                return cancelled;
                            }
                        });
                        written[0] = base + t;
                        if (it.time > 0) //noinspection ResultOfMethodCallIgnored
                            out.setLastModified(it.time);
                        count[0]++;
                    });
                } catch (Arc.Unsupported u) {
                    throw new IOException(getString(u.encrypted ? R.string.zip_encrypted : R.string.zip_unsupported));
                } catch (ZipWriter.Cancelled c) {
                    throw new Cancel();
                }
                for (Arc.Item di : arc.items) {   // empty folders too
                    if (!di.dir) continue;
                    File d = new File(dest, di.name);
                    if (d.getCanonicalPath().startsWith(root)) //noinspection ResultOfMethodCallIgnored
                        d.mkdirs();
                }
            }
            return getResources().getQuantityString(R.plurals.fm_extracted_n, (int) (count[0]), count[0]);
        });
    }

    private void importUris(final List<Uri> uris) {
        final File dest = cur;
        runTask(getString(R.string.fm_importing), () -> {
            int ok = 0;
            for (Uri u : uris) {
                if (cancelled) throw new Cancel();
                String n = Cats.displayName(getContentResolver(), u);
                if (n == null || !validName(n)) n = "file-" + System.currentTimeMillis();
                File t = unique(dest, n);
                setBusy(t.getName());
                try (InputStream in = getContentResolver().openInputStream(u);
                     OutputStream out = new FileOutputStream(t)) {
                    if (in == null) throw new IOException(n);
                    byte[] buf = new byte[64 * 1024];
                    int r;
                    while ((r = in.read(buf)) != -1) {
                        if (cancelled) {
                            out.close();
                            t.delete();
                            throw new Cancel();
                        }
                        out.write(buf, 0, r);
                    }
                }
                ok++;
            }
            return getString(R.string.fm_done_n, ok);
        });
    }

    private void share(List<File> files) {
        try {
            ArrayList<Uri> uris = new ArrayList<>();
            for (File f : files) {
                if (f.isFile() && Safe.mayExpose(this, f)) uris.add(FileProvider.getUriForFile(this, getPackageName() + ".files", f));
            }
            if (uris.isEmpty()) return;
            Intent i;
            if (uris.size() == 1) {
                i = new Intent(Intent.ACTION_SEND);
                i.setType(mimeOf(files.get(0)));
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
            clearSelection();
        } catch (Exception e) {
            toast(R.string.fm_no_app);
        }
    }

    private void showDetails(final List<File> files) {
        showBusy(getString(R.string.fm_calculating));
        io.execute(() -> {
            long[] tot = new long[3]; // size, files, folders
            for (File f : files) sizeOf(f, tot);
            String hash = null;
            if (files.size() == 1 && files.get(0).isFile() && files.get(0).length() <= 200L * 1024 * 1024) {
                hash = sha256(files.get(0));
            }
            final List<String[]> info = new ArrayList<>();
            if (files.size() == 1) {
                File f = files.get(0);
                info.add(new String[]{getString(R.string.fm_d_path), f.getAbsolutePath()});
                info.add(new String[]{getString(R.string.fm_d_type),
                        f.isDirectory() ? getString(R.string.fm_folder) : mimeOf(f)});
                info.add(new String[]{getString(R.string.fm_d_modified), Fmt.date(f.lastModified())});
                info.add(new String[]{getString(R.string.fm_d_access), (f.canRead() ? "r" : "-")
                        + (f.canWrite() ? "w" : "-") + (f.canExecute() ? "x" : "-")});
            } else {
                info.add(new String[]{getString(R.string.fm_details), getString(R.string.fm_selected_n, files.size())});
            }
            info.add(new String[]{getString(R.string.fm_d_size), Fmt.size(tot[0]) + " ("
                    + String.format(Locale.US, "%,d", tot[0]) + " B)"});
            if (files.size() > 1 || files.get(0).isDirectory()) {
                info.add(new String[]{getString(R.string.fm_d_contents), getString(R.string.fm_d_contents_v, tot[1], tot[2])});
            }
            if (hash != null) info.add(new String[]{"SHA-256", hash});
            final String title = files.size() == 1 ? files.get(0).getName() : getString(R.string.fm_details);
            final String copy = files.size() == 1 ? files.get(0).getAbsolutePath() : null;
            final int typeForIcon = files.size() == 1 ? typeOf(new Entry(files.get(0))) : T_DIR;
            opDone(null);
            post(() -> {
                hideBusy();
                Flash.hide();
                final AlertDialog[] ref = new AlertDialog[1];
                LinearLayout box = new LinearLayout(this);
                box.setOrientation(LinearLayout.VERTICAL);
                box.setGravity(android.view.Gravity.CENTER_HORIZONTAL);
                box.setPadding(Ui.dp(this, 16), Ui.dp(this, 20), Ui.dp(this, 16), Ui.dp(this, 12));
                ImageView big = new ImageView(this);
                big.setImageResource(iconFor(typeForIcon));
                int bp = Ui.dp(this, 20);
                big.setImageTintList(ColorStateList.valueOf(0xFFFFFFFF));
                GradientDrawable bgc = new GradientDrawable();
                bgc.setCornerRadius(Ui.dp(this, 17));
                bgc.setColor(Ui.color(this, files.size() == 1 && !files.get(0).isDirectory()
                        ? chipColorFor(typeForIcon) : R.color.info));
                big.setBackground(bgc);
                big.setPadding(bp, bp, bp, bp);
                box.addView(big, new LinearLayout.LayoutParams(Ui.dp(this, 72), Ui.dp(this, 72)));
                TextView tt = new TextView(this);
                tt.setText(title);
                tt.setTextSize(17);
                tt.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
                tt.setGravity(android.view.Gravity.CENTER);
                tt.setMaxLines(2);
                tt.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
                tt.setTextColor(Ui.color(this, R.color.text_primary));
                LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
                tlp.topMargin = Ui.dp(this, 10);
                box.addView(tt, tlp);
                LinearLayout list = new LinearLayout(this);
                list.setOrientation(LinearLayout.VERTICAL);
                GradientDrawable lbg = new GradientDrawable();
                lbg.setColor(Ui.color(this, R.color.field));
                lbg.setCornerRadius(Ui.dp(this, 12));
                list.setBackground(lbg);
                for (int k = 0; k < info.size(); k++) {
                    LinearLayout r = new LinearLayout(this);
                    r.setOrientation(LinearLayout.VERTICAL);
                    r.setPadding(Ui.dp(this, 14), Ui.dp(this, 8), Ui.dp(this, 14), Ui.dp(this, 8));
                    TextView l = new TextView(this);
                    l.setText(info.get(k)[0]);
                    l.setTextSize(11);
                    l.setTextColor(Ui.color(this, R.color.text_secondary));
                    l.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
                    TextView v = new TextView(this);
                    v.setText(info.get(k)[1]);
                    v.setTextSize(13.5f);
                    v.setTextIsSelectable(true);
                    v.setTextColor(Ui.color(this, R.color.text_primary));
                    v.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
                    r.addView(l);
                    r.addView(v);
                    list.addView(r);
                    if (k < info.size() - 1) {
                        View line = new View(this);
                        line.setBackgroundColor(Ui.color(this, R.color.stroke));
                        LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                Math.max(1, Ui.dp(this, 1) / 2));
                        ll.setMarginStart(Ui.dp(this, 14));
                        list.addView(line, ll);
                    }
                }
                android.widget.ScrollView sv = new android.widget.ScrollView(this);
                sv.setVerticalScrollBarEnabled(false);
                sv.addView(list);
                LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
                slp.topMargin = Ui.dp(this, 14);
                box.addView(sv, slp);
                LinearLayout btns = new LinearLayout(this);
                btns.setOrientation(LinearLayout.HORIZONTAL);
                btns.addView(detailButton(getString(R.string.fm_copy_path), false, copy == null ? null : x -> {
                    if (ref[0] != null) ref[0].dismiss();
                    copyText(copy);
                }), new LinearLayout.LayoutParams(0, Ui.dp(this, 46), 1f));
                btns.addView(detailButton(getString(R.string.share), false, x -> {
                    if (ref[0] != null) ref[0].dismiss();
                    share(files);
                }), detailLp());
                btns.addView(detailButton(getString(android.R.string.ok), true, x -> {
                    if (ref[0] != null) ref[0].dismiss();
                }), detailLp());
                LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
                blp.topMargin = Ui.dp(this, 14);
                box.addView(btns, blp);
                ref[0] = new Dlg(this).setView(box).show();
            });
        });
    }

    private LinearLayout.LayoutParams detailLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(this, 46), 1f);
        lp.setMarginStart(Ui.dp(this, 8));
        return lp;
    }

    private TextView detailButton(String text, boolean primary, View.OnClickListener click) {
        TextView b = new TextView(this);
        b.setText(text);
        b.setTextSize(14);
        b.setSingleLine(true);
        b.setGravity(android.view.Gravity.CENTER);
        b.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        b.setBackgroundResource(primary ? R.drawable.btn_primary : R.drawable.btn_secondary);
        b.setTextColor(Ui.color(this, primary ? R.color.on_accent : R.color.text_primary));
        if (click == null) {
            b.setAlpha(0.4f);
        } else {
            Ui.press(this, b);
            b.setOnClickListener(click);
        }
        return b;
    }

    private void sizeOf(File f, long[] tot) {
        if (cancelled) return;
        if (f.isDirectory()) {
            tot[2]++;
            if (isLink(f)) return;
            File[] kids = f.listFiles();
            if (kids != null) for (File k : kids) sizeOf(k, tot);
        } else {
            tot[0] += f.length();
            tot[1]++;
        }
    }

    private String sha256(File f) {
        try (InputStream in = new FileInputStream(f)) {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = in.read(buf)) != -1) md.update(buf, 0, n);
            StringBuilder sb = new StringBuilder();
            for (byte b : md.digest()) sb.append(String.format(Locale.US, "%02x", b));
            return sb.toString();
        } catch (Exception e) {
            return null;
        }
    }
}
