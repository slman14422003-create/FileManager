package com.fileman.app;

import android.Manifest;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.MimeTypeMap;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.FileProvider;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public class ShareSendActivity extends BaseActivity {
    private static final class Group {
        String key = "";
        String label;
        List<ShareItem> items = new ArrayList<>();
        long size;
    }

    private final ExecutorService io = Bg.single("fm-bg");
    private final ExecutorService iconIo = Bg.single("fm-icons");
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final List<Group> groups = new ArrayList<>();
    private final ShareNet.Hotspot hotspot = new ShareNet.Hotspot();
    private final ShareNet.Locks locks = new ShareNet.Locks();

    private LinearLayout content;
    private View loading;
    private TextView titleView, subtitleView;
    private volatile boolean destroyed;
    private boolean live;
    private static final int M_HOTSPOT = 0;
    private static final int M_DIRECT = 1;
    private static final int M_NETWORK = 2;

    private final ShareNet.P2p p2p = new ShareNet.P2p();
    private int method = M_HOTSPOT;
    private String lastIps = "";
    private int tickCount;
    private ShareServer server;
    private String token;
    private String deviceName;
    private File receiveDir;
    private ShareLink link;
    private int ipTries;

    private TextView liveStatus, liveSpeed, liveRate;
    private SharePeers livePeers;
    private LinearLayout liveSummary;
    private ProgressBar liveBar;
    private long lastBytes;
    private long lastTick;
    private double speed;

    private ActivityResultLauncher<Intent> pickFiles;
    private ActivityResultLauncher<Intent> pickDir;
    private ActivityResultLauncher<Intent> pickCat;
    private ActivityResultLauncher<String[]> permLauncher;
    private Runnable afterPerm;
    private boolean quickFirst;
    private boolean composeEntered;
    private List<ShareSmart.Pick> smartPicks;
    private boolean smartLoading;
    private LinearLayout smartHost;
    private long activeMs;
    private boolean recorded;
    private AirView liveAir;
    private boolean airShown;
    private long lastRecv;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Perms.requestLocalNetwork(this);
        setContentView(R.layout.activity_detail);
        useGroupedBackground();
        titleView = findViewById(R.id.title);
        subtitleView = findViewById(R.id.subtitle);
        loading = findViewById(R.id.loading);
        content = findViewById(R.id.content);
        findViewById(R.id.btnRefresh).setVisibility(View.GONE);
        findViewById(R.id.btnBack).setOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());
        Ui.autoGroup(this, content);
        deviceName = ShareActivity.deviceName(this);
        receiveDir = ShareActivity.receiveDir(this);
        quickFirst = getIntent() != null && getIntent().getBooleanExtra("quick", false);

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (live) confirmStop();
                else finish();
            }
        });

        pickFiles = registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), r -> {
            Intent d = r.getData();
            if (r.getResultCode() != RESULT_OK || d == null) return;
            List<String> paths = new ArrayList<>();
            List<String> many = d.getStringArrayListExtra("picked_all");
            if (many != null) paths.addAll(many);
            String one = d.getStringExtra("picked");
            if (one != null) paths.add(one);
            addPaths(paths, false);
        });
        pickCat = registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), r -> {
            Intent d = r.getData();
            if (r.getResultCode() != RESULT_OK || d == null) return;
            List<String> many = d.getStringArrayListExtra("picked_all");
            String k = d.getStringExtra(SharePickActivity.EXTRA_KEY);
            String l = d.getStringExtra(SharePickActivity.EXTRA_LABEL);
            if (many != null && !many.isEmpty()) addPicked(k == null ? "" : k, l == null ? "" : l, many);
        });
        pickDir = registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), r -> {
            Intent d = r.getData();
            if (r.getResultCode() != RESULT_OK || d == null) return;
            String dir = d.getStringExtra("picked_dir");
            if (dir != null) addPaths(Collections.singletonList(dir), true);
        });
        permLauncher = registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(), r -> {
            Runnable a = afterPerm;
            afterPerm = null;
            if (a != null) a.run();
        });
        showCompose();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        destroyed = true;
        ui.removeCallbacksAndMessages(null);
        if (livePulse != null) livePulse.stop();
        stopAll();
        io.shutdownNow();
        iconIo.shutdownNow();
    }

    private void stopAll() {
        TapShare.setLink(null);
        if (server != null) server.stop();
        server = null;
        hotspot.stop();
        p2p.stop();
        locks.release();
        getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    private void header(CharSequence sub) {
        titleView.setText(R.string.sh_send_title);
        subtitleView.setText(sub);
        subtitleView.setVisibility(sub == null || sub.length() == 0 ? View.GONE : View.VISIBLE);
    }

    private View row(int icon, String title, String sub, View.OnClickListener click) {
        return Ui.rowView(this, content, new Row(icon, false, title, sub, false, click != null), click);
    }

    private View button(int res, boolean primary, View.OnClickListener l) {
        if (primary) return ShareUi.action(this, res, ShareUi.SEND, l);
        Button b = Ui.button(this, res, primary);
        b.setOnClickListener(l);
        return Ui.block(this, b);
    }

    private long totalSize() {
        long t = 0;
        for (Group g : groups) t += g.size;
        return t;
    }

    private int totalCount() {
        int n = 0;
        for (Group g : groups) n += g.items.size();
        return n;
    }

    private volatile boolean scanCancel;
    private View scanCard;
    private TextView scanText, scanCount;
    private final Runnable scanTick = new Runnable() {
        @Override
        public void run() {
            if (scanCard == null || scanCard.getVisibility() != View.VISIBLE || destroyed) return;
            scanCount.setText(getResources().getQuantityString(R.plurals.sx3_found, (int) (scanFound), scanFound));
            ui.postDelayed(this, 250);
        }
    };
    private volatile int scanFound;

    private void scanStart(String label) {
        scanCancel = false;
        scanFound = 0;
        if (scanCard != null) {
            scanText.setText(getString(R.string.sx3_scanning, label));
            scanCount.setText(getResources().getQuantityString(R.plurals.sx3_found, (int) (0), 0));
            scanCard.setVisibility(View.VISIBLE);
            ui.removeCallbacks(scanTick);
            ui.postDelayed(scanTick, 250);
        }
        busy(true);
    }

    private void scanEnd() {
        ui.removeCallbacks(scanTick);
        if (scanCard != null) scanCard.setVisibility(View.GONE);
        busy(false);
    }

    private View scanCardView() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(Ui.dp(this, 16), Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14));
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setColor(Ui.color(this, R.color.accent_soft));
        bg.setCornerRadius(Ui.dp(this, 22));
        card.setBackground(bg);
        SpinnerView sp = new SpinnerView(this);
        card.addView(sp, new LinearLayout.LayoutParams(Ui.dp(this, 26), Ui.dp(this, 26)));
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        scanText = new TextView(this);
        scanText.setTextSize(15);
        scanText.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        scanText.setTextColor(Ui.color(this, R.color.accent_text));
        scanText.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        scanCount = new TextView(this);
        scanCount.setTextSize(12);
        scanCount.setTextColor(Ui.color(this, R.color.text_secondary));
        scanCount.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        col.addView(scanText);
        col.addView(scanCount);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        cp.setMarginStart(Ui.dp(this, 14));
        cp.setMarginEnd(Ui.dp(this, 8));
        card.addView(col, cp);
        TextView stop = new TextView(this);
        stop.setText(R.string.sx3_stop);
        stop.setTextSize(13);
        stop.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        stop.setTextColor(Ui.color(this, R.color.on_accent));
        android.graphics.drawable.GradientDrawable pill = new android.graphics.drawable.GradientDrawable();
        pill.setColor(Ui.color(this, R.color.accent));
        pill.setCornerRadius(Ui.dp(this, 100));
        stop.setBackground(pill);
        stop.setPadding(Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 16), Ui.dp(this, 8));
        Ui.press(this, stop);
        stop.setOnClickListener(v -> scanCancel = true);
        card.addView(stop);
        card.setVisibility(View.GONE);
        scanCard = card;
        return Ui.block(this, card);
    }

    private int countOf(String key) {
        for (Group g : groups) if (key.equals(g.key)) return g.items.size();
        return 0;
    }

    private View source(String key, int icon, int titleRes, int subRes, View.OnClickListener click) {
        Row r = new Row(icon, true, getString(titleRes), getString(subRes), false, true);
        int n = countOf(key);
        if (n > 0) r.badge(getString(R.string.sx3_added, n), Ui.color(this, R.color.ok));
        return Ui.rowView(this, content, r, v -> {
            Fx.light(v);
            click.onClick(v);
        });
    }

    private void showCompose() {
        live = false;
        header(getString(R.string.sx_pick_hint));
        loading.setVisibility(View.INVISIBLE);
        content.removeAllViews();
        content.addView(scanCardView());
        tapRefresh();

        if (!groups.isEmpty()) content.addView(composeHero());

        smartHost = new LinearLayout(this);
        smartHost.setOrientation(LinearLayout.VERTICAL);
        content.addView(smartHost);
        if (smartPicks != null) fillSmart();
        else loadSmart();

        if (!groups.isEmpty()) {
            content.addView(Ui.sectionTitle(this, getString(R.string.sh_selected)));
            LinearLayout list = new LinearLayout(this);
            list.setOrientation(LinearLayout.VERTICAL);
            for (final Group g : groups) {
                list.addView(Ui.rowView(this, list, new Row(R.drawable.ic_check_circle, false, g.label,
                        getResources().getQuantityString(R.plurals.sh_group_sub, (int) (g.items.size()), g.items.size(), Fmt.size(g.size)), false, true)
                        .tint(Ui.color(this, R.color.ok)), v -> {
                    groups.remove(g);
                    showCompose();
                }));
            }
            Ui.group(this, list);
            content.addView(list);
            content.addView(Ui.footer(this, getString(R.string.sh_tap_remove)));
        }

        content.addView(Ui.sectionTitle(this, getString(R.string.sx3_media)));
        LinearLayout media = new LinearLayout(this);
        media.setOrientation(LinearLayout.VERTICAL);
        media.addView(source("img", R.drawable.ic_image, R.string.cat_images, R.string.sx3_images_sub,
                v -> addCategory("img", Cats.IMG, getString(R.string.cat_images))));
        media.addView(source("vid", R.drawable.ic_video, R.string.cat_videos, R.string.sx3_videos_sub,
                v -> addCategory("vid", Cats.VID, getString(R.string.cat_videos))));
        media.addView(source("aud", R.drawable.ic_music, R.string.cat_audio, R.string.sx3_audio_sub,
                v -> addCategory("aud", Cats.AUD, getString(R.string.cat_audio))));
        Ui.group(this, media);
        content.addView(media);

        content.addView(Ui.sectionTitle(this, getString(R.string.sx3_files)));
        LinearLayout files = new LinearLayout(this);
        files.setOrientation(LinearLayout.VERTICAL);
        files.addView(source("files", R.drawable.ic_file, R.string.sx_t_files, R.string.sx3_files_sub, v -> openPicker(false)));
        files.addView(source("folder", R.drawable.ic_folder, R.string.sx_t_folder, R.string.sx3_folder_sub, v -> openPicker(true)));
        files.addView(source("doc", R.drawable.ic_file_text, R.string.cat_docs, R.string.sx3_docs_sub,
                v -> addCategory("doc", Cats.DOC, getString(R.string.cat_docs))));
        files.addView(source("arc", R.drawable.ic_archive, R.string.cat_archives, R.string.sx3_arc_sub,
                v -> addCategory("arc", Cats.ARC, getString(R.string.cat_archives))));
        files.addView(source("all", R.drawable.ic_drive, R.string.sx_t_all, R.string.sx3_all_sub, v -> addEverything()));
        Ui.group(this, files);
        content.addView(files);

        content.addView(Ui.sectionTitle(this, getString(R.string.sx3_other)));
        LinearLayout other = new LinearLayout(this);
        other.setOrientation(LinearLayout.VERTICAL);
        other.addView(source("apps", R.drawable.ic_package, R.string.sx_t_apps, R.string.sx3_apps_sub, v -> pickApps()));
        other.addView(source("contacts", R.drawable.ic_contact, R.string.sx_t_contacts, R.string.sx3_contacts_sub, v -> pickContacts()));
        other.addView(source("text", R.drawable.ic_clipboard, R.string.sx_t_text, R.string.sx3_text_sub, v -> pickText()));
        Ui.group(this, other);
        content.addView(other);
        if (!groups.isEmpty()) content.addView(button(R.string.sx_next, true, v -> askMethod()));
        if (!composeEntered) {
            composeEntered = true;
            for (int k = 0; k < Math.min(content.getChildCount(), 8); k++) Ui.enter(content.getChildAt(k), k);
        }
    }

    private View composeHero() {
        LinearLayout col = ShareUi.column(this, 16);
        AirView av = new AirView(this);
        av.palette(0xFFFFFFFF, 0x38FFFFFF, 0xFFFFFFFF);
        av.disc(0.34f);
        av.icon(R.drawable.ic_send_up);
        av.setMode(AirView.IDLE);
        col.addView(av, new LinearLayout.LayoutParams(Ui.dp(this, 112), Ui.dp(this, 112)));
        av.start();
        LinearLayout stats = new LinearLayout(this);
        stats.setOrientation(LinearLayout.HORIZONTAL);
        stats.setGravity(Gravity.CENTER);
        stats.addView(ShareUi.stat(this, String.valueOf(totalCount()), getString(R.string.sm_files)),
                new LinearLayout.LayoutParams(0, -2, 1f));
        stats.addView(ShareUi.stat(this, Fmt.size(totalSize()), getString(R.string.sm_size)),
                new LinearLayout.LayoutParams(0, -2, 1f));
        String eta = ShareSmart.eta(this, totalSize());
        if (eta != null) {
            stats.addView(ShareUi.stat(this, eta, getString(R.string.sm_eta_label)),
                    new LinearLayout.LayoutParams(0, -2, 1f));
        }
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-1, -2);
        sl.topMargin = Ui.dp(this, 6);
        col.addView(stats, sl);
        col.addView(ShareUi.action(this, R.string.sx_next, ShareUi.LIGHT, 0xFF0A1A3A, v -> askMethod()));
        return ShareUi.stage(this, ShareUi.SEND, col);
    }

    private void loadSmart() {
        if (smartPicks != null || smartLoading || !Perms.hasAllFiles(this)) return;
        smartLoading = true;
        io.execute(() -> {
            final List<ShareSmart.Pick> r = ShareSmart.picks();
            ui.post(() -> {
                smartLoading = false;
                if (destroyed) return;
                smartPicks = r;
                fillSmart();
            });
        });
    }

    private void fillSmart() {
        if (smartHost == null || smartPicks == null) return;
        smartHost.removeAllViews();
        List<ShareSmart.Pick> show = new ArrayList<>();
        for (ShareSmart.Pick pk : smartPicks) if (countOf(pk.key) == 0) show.add(pk);
        if (show.isEmpty()) {
            smartHost.setVisibility(View.GONE);
            return;
        }
        smartHost.setVisibility(View.VISIBLE);
        smartHost.addView(Ui.sectionTitle(this, getString(R.string.share_smart_title)));
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        for (final ShareSmart.Pick pk : show) {
            String sub = getResources().getQuantityString(R.plurals.sh_group_sub, pk.paths.size(), pk.paths.size(), Fmt.size(pk.size));
            Row r = new Row(pk.icon, true, getString(pk.label), sub, false, true).badge(getString(R.string.sm_badge), Ui.color(this, R.color.accent));
            list.addView(Ui.rowView(this, list, r, v -> {
                Fx.light(v);
                addPicked(pk.key, getString(pk.label), pk.paths);
            }));
        }
        Ui.group(this, list);
        smartHost.addView(list);
    }

    private boolean needFiles() {
        if (Perms.hasAllFiles(this)) return false;
        new Dlg(this).setTitle(R.string.sh_perm_files_title)
                .setMessage(R.string.sh_perm_files)
                .setPositiveButton(R.string.perm_open_settings, (d, w) -> Perms.requestAllFiles(this))
                .setNegativeButton(R.string.cancel, null)
                .show();
        return true;
    }

    private void openPicker(boolean dir) {
        if (needFiles()) return;
        Intent i = new Intent(this, FileManagerActivity.class);
        if (dir) {
            i.putExtra("pick_dir", true);
            pickDir.launch(i);
        } else {
            i.putExtra("pick", true).putExtra("pick_multi", true);
            pickFiles.launch(i);
        }
    }

    private void busy(boolean on) {
        loading.setVisibility(on ? View.VISIBLE : View.INVISIBLE);
    }

    private void walk(File dir, String prefix, String cat, List<ShareItem> out, int depth) {
        if (destroyed || scanCancel || depth > 30 || out.size() >= ShareProto.MAX_ITEMS) return;
        File[] arr = dir.listFiles();
        if (arr == null) return;
        for (File f : arr) {
            if (destroyed || scanCancel || out.size() >= ShareProto.MAX_ITEMS) return;
            String n = f.getName();
            if (n.endsWith(".fmpart")) continue;
            if (f.isDirectory()) {
                if (Cats.isLink(f)) continue;
                if (depth == 0 && prefix.isEmpty() && n.equals("Android")) continue;
                walk(f, prefix + n + "/", cat, out, depth + 1);
            } else if (f.isFile() && f.canRead()) {
                if (cat != null && !Cats.matches(cat, Cats.extOf(n))) continue;
                out.add(ShareItem.of(f, prefix + n));
                scanFound = out.size();
            }
        }
    }

    private String pendingKey = "";

    private void commit(String label, List<ShareItem> items) {
        if (scanCancel && !items.isEmpty()) scanCancel = false;
        if (items.isEmpty()) {
            Flash.auto(this, R.string.sh_nothing_found);
            return;
        }
        Group g = new Group();
        g.key = pendingKey;
        pendingKey = "";
        for (int i = groups.size() - 1; i >= 0; i--) if (!g.key.isEmpty() && g.key.equals(groups.get(i).key)) groups.remove(i);
        g.label = label;
        g.items = items;
        java.util.Set<String> have = new java.util.HashSet<>();
        for (Group og : groups) for (ShareItem oi : og.items) if (oi.file != null) have.add(oi.file.getAbsolutePath());
        final List<ShareItem> fresh = new ArrayList<>();
        for (ShareItem i : items) if (i.file == null || have.add(i.file.getAbsolutePath())) fresh.add(i);
        if (fresh.isEmpty()) return;
        items = fresh;
        g.items = items;
        for (ShareItem i : items) g.size += Math.max(0, i.size);
        if (live && server != null) {
            server.addItems(items);
            Flash.auto(this, R.plurals.sh_added_live, getResources().getQuantityString(R.plurals.sh_added_live, (int) (items.size()), items.size()));
            return;
        }
        groups.add(g);
        showCompose();
    }

    private void addPaths(final List<String> paths, final boolean dirMode) {
        pendingKey = "";
        scanStart(getString(dirMode ? R.string.sx_t_folder : R.string.sx_t_files));
        io.execute(() -> {
            List<ShareItem> out = new ArrayList<>();
            String label = "";
            for (String p : paths) {
                File f = new File(p);
                if (f.isDirectory()) {
                    walk(f, f.getName() + "/", null, out, 1);
                    label = f.getName();
                } else if (f.isFile()) {
                    out.add(ShareItem.of(f, f.getName()));
                    if (label.isEmpty()) label = f.getName();
                }
            }
            final String fl = paths.size() > 1 && !dirMode ? getResources().getQuantityString(R.plurals.sh_n_files, (int) (paths.size()), paths.size()) : label;
            ui.post(() -> {
                if (destroyed) return;
                scanEnd();
                commit(fl, out);
            });
        });
    }

    private void addCategory(final String key, final String cat, final String label) {
        if (needFiles()) return;
        pickCat.launch(new Intent(this, SharePickActivity.class)
                .putExtra(SharePickActivity.EXTRA_CAT, cat)
                .putExtra(SharePickActivity.EXTRA_KEY, key)
                .putExtra(SharePickActivity.EXTRA_LABEL, label));
    }

    private void addPicked(final String key, final String label, final List<String> paths) {
        pendingKey = key;
        scanStart(label);
        io.execute(() -> {
            List<ShareItem> out = new ArrayList<>();
            for (String p : paths) {
                File f = new File(p);
                if (f.isFile() && f.canRead()) out.add(ShareItem.of(f, label + "/" + f.getName()));
            }
            ui.post(() -> {
                if (destroyed) return;
                scanEnd();
                commit(label + " (" + out.size() + ")", out);
            });
        });
    }

    private void addEverything() {
        if (needFiles()) return;
        pendingKey = "all";
        scanStart(getString(R.string.sh_everything));
        io.execute(() -> {
            List<ShareItem> out = new ArrayList<>();
            walk(Environment.getExternalStorageDirectory(), "", null, out, 0);
            ui.post(() -> {
                if (destroyed) return;
                scanEnd();
                commit(getString(R.string.sh_everything), out);
            });
        });
    }

    private void pickContacts() {
        if (checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            afterPerm = () -> {
                if (checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED) pickContacts();
                else Flash.auto(this, R.string.sx_c_perm);
            };
            permLauncher.launch(new String[]{Manifest.permission.READ_CONTACTS});
            return;
        }
        busy(true);
        io.execute(() -> {
            final List<ShareContacts.Person> all = ShareContacts.list(this);
            ui.post(() -> {
                if (destroyed) return;
                busy(false);
                showContactDialog(all);
            });
        });
    }

    private void showContactDialog(final List<ShareContacts.Person> all) {
        if (all.isEmpty()) {
            Flash.auto(this, R.string.sx_c_empty);
            return;
        }
        final Set<String> chosen = new HashSet<>();
        final List<ShareContacts.Person> shown = new ArrayList<>(all);
        final TextView count = Ui.body(this, getString(R.string.sx_c_count, 0), 14, R.color.text_secondary);
        final EditText search = Ui.edit(this, getString(R.string.sx_c_search), "");
        final ListView lv = new ListView(this);
        lv.setDivider(null);
        final BaseAdapter ad = new BaseAdapter() {
            @Override
            public int getCount() {
                return shown.size();
            }

            @Override
            public Object getItem(int i) {
                return shown.get(i);
            }

            @Override
            public long getItemId(int i) {
                return i;
            }

            @Override
            public View getView(int i, View v, ViewGroup parent) {
                final ShareContacts.Person ps = shown.get(i);
                PickRow row = v instanceof PickRow ? (PickRow) v : new PickRow(ShareSendActivity.this, false);
                row.bind(ps.name, null, chosen.contains(ps.key));
                return row;
            }
        };
        lv.setAdapter(ad);
        lv.setOnItemClickListener((p, view, pos, id) -> {
            if (pos < 0 || pos >= shown.size()) return;
            String k = shown.get(pos).key;
            boolean on = chosen.add(k);
            if (!on) chosen.remove(k);
            if (view instanceof PickRow) ((PickRow) view).setOn(on);
            count.setText(getString(R.string.sx_c_count, chosen.size()));
        });
        search.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence cs, int a, int b, int c) {
            }

            @Override
            public void onTextChanged(CharSequence cs, int a, int b, int c) {
            }

            @Override
            public void afterTextChanged(Editable e) {
                String q = e.toString().trim().toLowerCase(Locale.ROOT);
                shown.clear();
                for (ShareContacts.Person ps : all) if (q.isEmpty() || ps.name.toLowerCase(Locale.ROOT).contains(q)) shown.add(ps);
                ad.notifyDataSetChanged();
            }
        });
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        TextView allChip = Ui.chip(this, getString(R.string.sx_c_all), false);
        allChip.setOnClickListener(v -> {
            for (ShareContacts.Person ps : shown) chosen.add(ps.key);
            count.setText(getString(R.string.sx_c_count, chosen.size()));
            ad.notifyDataSetChanged();
        });
        TextView noneChip = Ui.chip(this, getString(R.string.sx_c_none), false);
        noneChip.setOnClickListener(v -> {
            chosen.clear();
            count.setText(getString(R.string.sx_c_count, 0));
            ad.notifyDataSetChanged();
        });
        bar.addView(allChip);
        bar.addView(noneChip);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 16), 0);
        box.addView(search);
        box.addView(bar);
        box.addView(count);
        box.addView(lv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                (int) (getResources().getDisplayMetrics().heightPixels * 0.4f)));
        new Dlg(this).setTitle(R.string.sx_c_title).setView(box)
                .setPositiveButton(R.string.sh_add, (d, w) -> {
                    List<ShareContacts.Person> sel = new ArrayList<>();
                    for (ShareContacts.Person ps : all) if (chosen.contains(ps.key)) sel.add(ps);
                    if (!sel.isEmpty()) buildContacts(sel);
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void buildContacts(final List<ShareContacts.Person> sel) {
        busy(true);
        io.execute(() -> {
            List<ShareItem> out = new ArrayList<>();
            try {
                File dir = new File(getCacheDir(), "incoming/share-contacts/" + System.currentTimeMillis());
                File f = ShareContacts.export(this, sel, dir);
                if (f.length() > 0) out.add(ShareItem.of(f, "Contacts/" + f.getName()));
            } catch (Throwable ignored) {
            }
            ui.post(() -> {
                if (destroyed) return;
                busy(false);
                pendingKey = "contacts";
                commit(getString(R.string.sx_t_contacts) + " (" + sel.size() + ")", out);
            });
        });
    }

    private void pickText() {
        String clip = "";
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cm != null && cm.hasPrimaryClip() && cm.getPrimaryClip() != null && cm.getPrimaryClip().getItemCount() > 0) {
                CharSequence t = cm.getPrimaryClip().getItemAt(0).coerceToText(this);
                if (t != null) clip = t.toString();
            }
        } catch (Throwable ignored) {
        }
        final EditText e = Ui.editMulti(this, getString(R.string.sx_x_hint), clip, 5);
        new Dlg(this).setTitle(R.string.sx_x_title).setView(Ui.block(this, e))
                .setPositiveButton(R.string.sh_add, (d, w) -> {
                    String t = e.getText().toString();
                    if (!t.trim().isEmpty()) buildText(t);
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void buildText(final String text) {
        busy(true);
        io.execute(() -> {
            List<ShareItem> out = new ArrayList<>();
            try {
                String first = text.trim().split("\\r?\\n")[0];
                String base = ShareContacts.safeName(first.length() > 24 ? first.substring(0, 24) : first);
                File dir = new File(getCacheDir(), "incoming/share-text/" + System.currentTimeMillis());
                if (dir.mkdirs() || dir.isDirectory()) {
                    File f = new File(dir, base + ".txt");
                    try (FileOutputStream o = new FileOutputStream(f)) {
                        o.write(text.getBytes("UTF-8"));
                    }
                    out.add(ShareItem.of(f, "Notes/" + f.getName()));
                }
            } catch (Throwable ignored) {
            }
            ui.post(() -> {
                if (destroyed) return;
                busy(false);
                pendingKey = "text";
                commit(getString(R.string.sx_t_text), out);
            });
        });
    }

    private void pickApps() {
        busy(true);
        io.execute(() -> {
            PackageManager pm = getPackageManager();
            final List<String[]> apps = new ArrayList<>();
            try {
                for (PackageInfo pi : pm.getInstalledPackages(0)) {
                    ApplicationInfo ai = pi.applicationInfo;
                    if (ai == null || ai.sourceDir == null) continue;
                    boolean sys = (ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0;
                    if (sys && pm.getLaunchIntentForPackage(pi.packageName) == null) continue;
                    if (pi.packageName.equals(getPackageName())) continue;
                    apps.add(new String[]{String.valueOf(ai.loadLabel(pm)), pi.packageName,
                            pi.versionName == null ? "" : pi.versionName});
                }
            } catch (Throwable ignored) {
            }
            Collections.sort(apps, (a, b) -> a[0].compareToIgnoreCase(b[0]));
            ui.post(() -> {
                if (destroyed) return;
                busy(false);
                showAppDialog(apps);
            });
        });
    }

    private void showAppDialog(final List<String[]> apps) {
        if (apps.isEmpty()) {
            Flash.auto(this, R.string.sh_nothing_found);
            return;
        }
        final Set<String> chosen = new HashSet<>();
        final List<String[]> shown = new ArrayList<>(apps);
        final PackageManager pm = getPackageManager();
        final java.util.Map<String, android.graphics.drawable.Drawable> icons = new java.util.HashMap<>();
        final Set<String> iconPending = new HashSet<>();
        final TextView count = Ui.body(this, getString(R.string.sx_a_count, 0), 14, R.color.text_secondary);
        final EditText search = Ui.edit(this, getString(R.string.sx_c_search), "");
        final ListView lv = new ListView(this);
        lv.setDivider(null);
        final int isz = Ui.dp(this, 40);
        final BaseAdapter ad = new BaseAdapter() {
            @Override
            public int getCount() {
                return shown.size();
            }

            @Override
            public Object getItem(int i) {
                return shown.get(i);
            }

            @Override
            public long getItemId(int i) {
                return i;
            }

            @Override
            public View getView(int i, View v, ViewGroup parent) {
                final String[] a = shown.get(i);
                final PickRow row = v instanceof PickRow ? (PickRow) v : new PickRow(ShareSendActivity.this, true);
                final String key = a[1];
                row.iconKey = key;
                android.graphics.drawable.Drawable d = icons.get(key);
                if (d != null) {
                    row.bind(a[0], PickRow.copyOf(d), chosen.contains(key));
                } else {
                    row.bind(a[0], null, chosen.contains(key));
                    if (iconPending.add(key)) {
                        iconIo.execute(() -> {
                            android.graphics.drawable.Drawable ld = null;
                            try {
                                ld = pm.getApplicationIcon(key);
                            } catch (Throwable ignored) {
                            }
                            final android.graphics.drawable.Drawable fd = ld;
                            ui.post(() -> {
                                iconPending.remove(key);
                                if (fd == null || destroyed) return;
                                icons.put(key, fd);
                                if (key.equals(row.iconKey)) row.setIcon(PickRow.copyOf(fd));
                            });
                        });
                    }
                }
                return row;
            }
        };
        lv.setAdapter(ad);
        lv.setOnItemClickListener((p, view, pos, id) -> {
            if (pos < 0 || pos >= shown.size()) return;
            String k = shown.get(pos)[1];
            boolean on = chosen.add(k);
            if (!on) chosen.remove(k);
            if (view instanceof PickRow) ((PickRow) view).setOn(on);
            count.setText(getString(R.string.sx_a_count, chosen.size()));
        });
        search.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence cs, int a, int b, int c) {
            }

            @Override
            public void onTextChanged(CharSequence cs, int a, int b, int c) {
            }

            @Override
            public void afterTextChanged(Editable e) {
                String q = e.toString().trim().toLowerCase(Locale.ROOT);
                shown.clear();
                for (String[] a : apps) if (q.isEmpty() || a[0].toLowerCase(Locale.ROOT).contains(q) || a[1].toLowerCase(Locale.ROOT).contains(q)) shown.add(a);
                ad.notifyDataSetChanged();
            }
        });
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        TextView allChip = Ui.chip(this, getString(R.string.sx_c_all), false);
        allChip.setOnClickListener(v -> {
            for (String[] a : shown) chosen.add(a[1]);
            count.setText(getString(R.string.sx_a_count, chosen.size()));
            ad.notifyDataSetChanged();
        });
        TextView noneChip = Ui.chip(this, getString(R.string.sx_c_none), false);
        noneChip.setOnClickListener(v -> {
            chosen.clear();
            count.setText(getString(R.string.sx_a_count, 0));
            ad.notifyDataSetChanged();
        });
        bar.addView(allChip);
        bar.addView(noneChip);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Ui.dp(this, 16), Ui.dp(this, 8), Ui.dp(this, 16), 0);
        box.addView(search);
        box.addView(bar);
        box.addView(count);
        box.addView(lv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                (int) (getResources().getDisplayMetrics().heightPixels * 0.45f)));
        new Dlg(this).setTitle(getString(R.string.sh_add_apps)).setView(box)
                .setPositiveButton(R.string.sh_add, (d, w) -> {
                    List<String[]> sel = new ArrayList<>();
                    for (String[] a : apps) if (chosen.contains(a[1])) sel.add(a);
                    if (!sel.isEmpty()) buildApps(sel);
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void buildApps(final List<String[]> chosen) {
        busy(true);
        io.execute(() -> {
            List<ShareItem> out = new ArrayList<>();
            PackageManager pm = getPackageManager();
            File dir = new File(getCacheDir(), "share-apps");
            dir.mkdirs();
            for (String[] a : chosen) {
                try {
                    ApplicationInfo ai = pm.getApplicationInfo(a[1], 0);
                    String name = ApkConverter.safeName(a[0], a[2]);
                    if (ai.splitSourceDirs == null || ai.splitSourceDirs.length == 0) {
                        out.add(ShareItem.of(new File(ai.sourceDir), "Apps/" + name + ".apk"));
                    } else {
                        File z = new File(dir, name + ".apks");
                        try (ZipOutputStream zo = new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(z)))) {
                            zo.setLevel(Deflater.NO_COMPRESSION);
                            put(zo, "splits/base.apk", ai.sourceDir);
                            for (String s : ai.splitSourceDirs) put(zo, "splits/" + new File(s).getName(), s);
                        }
                        out.add(ShareItem.of(z, "Apps/" + name + ".apks"));
                    }
                } catch (Throwable ignored) {
                }
            }
            ui.post(() -> {
                if (destroyed) return;
                busy(false);
                pendingKey = "apps";
                commit(getString(R.string.sh_add_apps), out);
            });
        });
    }

    private static void put(ZipOutputStream zo, String name, String path) throws java.io.IOException {
        zo.putNextEntry(new ZipEntry(name));
        try (FileInputStream in = new FileInputStream(path)) {
            byte[] buf = new byte[1 << 16];
            int r;
            while ((r = in.read(buf)) > 0) zo.write(buf, 0, r);
        }
        zo.closeEntry();
    }

    private void askMethod() {
        if (groups.isEmpty()) {
            Flash.auto(this, R.string.sh_need_items);
            return;
        }
        if (quickFirst) {
            shareViaSystem(true);
            return;
        }
        chooseMethod(false);
    }

    private View methodRow(int icon, int title, int sub, boolean rec, final AlertDialog[] ref, final Runnable act) {
        Row r = new Row(icon, true, getString(title), getString(sub), false, true);
        if (rec) r.badge(getString(R.string.sx_m_rec), Ui.color(this, R.color.ok));
        return Ui.rowView(this, content, r, v -> {
            if (ref[0] != null) ref[0].dismiss();
            act.run();
        });
    }

    private void chooseMethod(final boolean switching) {
        final LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        final AlertDialog[] ref = new AlertDialog[1];
        list.addView(methodRow(R.drawable.ic_wifi, R.string.sx_m_hotspot, R.string.sx_m_hotspot_sub, true, ref,
                () -> pickMethod(M_HOTSPOT, switching)));
        list.addView(methodRow(R.drawable.ic_phone, R.string.sx_m_direct, R.string.sx_m_direct_sub, false, ref,
                () -> pickMethod(M_DIRECT, switching)));
        list.addView(methodRow(R.drawable.ic_qr, R.string.sx_m_network, R.string.sx_m_network_sub, false, ref,
                () -> pickMethod(M_NETWORK, switching)));
        if (!switching) {
            list.addView(methodRow(R.drawable.ic_quick_share, R.string.sx_m_quick, R.string.sx_m_quick_sub, false, ref,
                    () -> shareViaSystem(true)));
            list.addView(methodRow(R.drawable.ic_share, R.string.sx_m_system, R.string.sx_m_system_sub, false, ref,
                    () -> shareViaSystem(false)));
        }
        Ui.group(this, list);
        ref[0] = new Dlg(this).setTitle(R.string.sx_m_title).setView(list)
                .setNegativeButton(R.string.cancel, null).show();
    }

    private void pickMethod(int m, boolean switching) {
        if (switching) switchTo(m);
        else beginLive(m);
    }

    private boolean radioReady(final Runnable again) {
        final String[] perms = Build.VERSION.SDK_INT >= 33
                ? new String[]{"android.permission.NEARBY_WIFI_DEVICES"}
                : new String[]{Manifest.permission.ACCESS_FINE_LOCATION};
        if (checkSelfPermission(perms[0]) != PackageManager.PERMISSION_GRANTED) {
            afterPerm = () -> {
                if (checkSelfPermission(perms[0]) == PackageManager.PERMISSION_GRANTED) again.run();
                else Flash.auto(this, R.string.sh_perm_denied);
            };
            permLauncher.launch(perms);
            return false;
        }
        if (Build.VERSION.SDK_INT < 33 && !locationOn()) {
            new Dlg(this).setTitle(R.string.sh_loc_title).setMessage(R.string.sh_loc_msg)
                    .setPositiveButton(R.string.perm_open_settings, (d, w) -> {
                        try {
                            startActivity(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS));
                        } catch (Exception ignored) {
                        }
                    })
                    .setNegativeButton(R.string.cancel, null)
                    .show();
            return false;
        }
        return true;
    }

    private boolean radioChecks(int m, Runnable again) {
        if (m == M_NETWORK) return true;
        if (!radioReady(again)) return false;
        if (m == M_DIRECT && !ShareNet.wifiEnabled(this)) {
            new Dlg(this).setTitle(R.string.sx_wifi_off_title).setMessage(R.string.sx_wifi_off_send)
                    .setPositiveButton(R.string.sx_open_wifi, (d, w) -> ShareNet.openWifi(this))
                    .setNegativeButton(R.string.cancel, null)
                    .show();
            return false;
        }
        return true;
    }

    private void networkNeeded(final boolean fresh) {
        final Runnable go = fresh ? this::launchNetwork : () -> startTransport(M_NETWORK);
        new Dlg(this).setTitle(R.string.sx_net_none_title).setMessage(R.string.sx_net_none_msg)
                .setPositiveButton(R.string.sx_open_hotspot, (d, w) -> {
                    ShareNet.openTether(this);
                    go.run();
                })
                .setNeutralButton(R.string.sx_open_wifi, (d, w) -> {
                    ShareNet.openWifi(this);
                    go.run();
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void launchNetwork() {
        method = M_NETWORK;
        if (!startServer()) return;
        showLive();
        startTransport(M_NETWORK);
    }

    private void beginLive(final int m) {
        method = m;
        if (!radioChecks(m, () -> beginLive(m))) return;
        if (m == M_NETWORK && ShareNet.localIps().isEmpty()) {
            networkNeeded(true);
            return;
        }
        if (!startServer()) return;
        showLive();
        startTransport(m);
    }

    private void switchTo(final int m) {
        if (!radioChecks(m, () -> switchTo(m))) return;
        if (m == M_NETWORK && ShareNet.localIps().isEmpty()) {
            method = M_NETWORK;
            showLive();
            networkNeeded(false);
            return;
        }
        method = m;
        showLive();
        startTransport(m);
    }

    private void startTransport(int m) {
        if (destroyed || server == null || link == null) return;
        method = m;
        hotspot.stop();
        p2p.stop();
        link.ssid = "";
        link.pass = "";
        link.sec = 1;
        lastIps = "";
        ipTries = 0;
        qrView.setVisibility(View.GONE);
        credsView.setText("");
        if (m == M_HOTSPOT) {
            liveStatus.setText(R.string.sh_starting);
            hotspot.start(this, new ShareNet.Hotspot.Cb() {
                @Override
                public void started() {
                    if (destroyed || method != M_HOTSPOT) return;
                    ipTries = 0;
                    publish();
                }

                @Override
                public void failed(int reason) {
                    if (destroyed || method != M_HOTSPOT) return;
                    hotspotFailed(reason);
                }
            });
        } else if (m == M_DIRECT) {
            liveStatus.setText(R.string.sh_starting);
            p2p.start(this, new ShareNet.P2p.Cb() {
                @Override
                public void started() {
                    if (destroyed || method != M_DIRECT) return;
                    ipTries = 0;
                    publish();
                }

                @Override
                public void failed(int reason) {
                    if (destroyed || method != M_DIRECT) return;
                    p2pFailed(reason);
                }
            });
        } else {
            publish();
        }
    }

    private boolean locationOn() {
        try {
            android.location.LocationManager lm = (android.location.LocationManager) getSystemService(LOCATION_SERVICE);
            if (lm == null) return true;
            if (Build.VERSION.SDK_INT >= 28) return lm.isLocationEnabled();
            return lm.isProviderEnabled(android.location.LocationManager.GPS_PROVIDER)
                    || lm.isProviderEnabled(android.location.LocationManager.NETWORK_PROVIDER);
        } catch (Throwable t) {
            return true;
        }
    }

    private void hotspotFailed(int reason) {
        if (destroyed) return;
        new Dlg(this).setTitle(R.string.sx_fail_title).setMessage(ShareNet.hotspotReasonText(reason))
                .setPositiveButton(R.string.sx_fail_direct, (d, w) -> switchTo(M_DIRECT))
                .setNeutralButton(R.string.sx_fail_net, (d, w) -> switchTo(M_NETWORK))
                .setNegativeButton(R.string.cancel, (d, w) -> {
                    stopAll();
                    showCompose();
                })
                .show();
    }

    private void p2pFailed(int reason) {
        if (destroyed) return;
        new Dlg(this).setTitle(R.string.sx_fail_title).setMessage(ShareNet.p2pReasonText(reason))
                .setPositiveButton(R.string.sx_fail_hotspot, (d, w) -> switchTo(M_HOTSPOT))
                .setNeutralButton(R.string.sx_fail_net, (d, w) -> switchTo(M_NETWORK))
                .setNegativeButton(R.string.cancel, (d, w) -> {
                    stopAll();
                    showCompose();
                })
                .show();
    }

    private void shareViaSystem(final boolean quick) {
        if (totalCount() > 250) {
            Flash.auto(this, R.string.sx_sys_many);
            return;
        }
        ArrayList<Uri> uris = new ArrayList<>();
        File first = null;
        for (Group g : groups) {
            for (ShareItem i : g.items) {
                if (i.file == null || !Safe.mayExpose(this, i.file)) continue;
                try {
                    uris.add(FileProvider.getUriForFile(this, getPackageName() + ".files", i.file));
                    if (first == null) first = i.file;
                } catch (Throwable ignored) {
                }
            }
        }
        if (uris.isEmpty() || first == null) {
            Flash.auto(this, R.string.sx_sys_none);
            return;
        }
        try {
            Intent in;
            if (uris.size() == 1) {
                String name = first.getName();
                int dot = name.lastIndexOf('.');
                String mime = dot < 0 ? null : MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substring(dot + 1).toLowerCase(Locale.ROOT));
                in = new Intent(Intent.ACTION_SEND);
                in.setType(mime == null ? "*/*" : mime);
                in.putExtra(Intent.EXTRA_STREAM, uris.get(0));
                in.setClipData(ClipData.newRawUri("", uris.get(0)));
            } else {
                in = new Intent(Intent.ACTION_SEND_MULTIPLE);
                in.setType("*/*");
                in.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
                ClipData cd = ClipData.newRawUri("", uris.get(0));
                for (int k = 1; k < uris.size(); k++) cd.addItem(new ClipData.Item(uris.get(k)));
                in.setClipData(cd);
            }
            in.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            if (quick) {
                if (QuickShare.launch(this, in)) return;
                Flash.auto(this, R.string.sx_quick_missing);
            }
            startActivity(Intent.createChooser(in, getString(R.string.share)));
        } catch (Exception e) {
            Flash.auto(this, R.string.fm_no_app);
        }
    }

    private boolean startServer() {
        try {
            token = ShareProto.newToken();
            server = new ShareServer(this, deviceName, token, receiveDir);
            List<ShareItem> all = new ArrayList<>();
            for (Group g : groups) all.addAll(g.items);
            server.addItems(all);
            server.listener = new ShareServer.Listener() {
                @Override
                public void onPeers() {
                }

                @Override
                public void onReceived(File f) {
                }
            };
            int port = server.start();
            link = new ShareLink();
            link.port = port;
            link.token = token;
            link.name = deviceName;
            locks.acquire(this);
            getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            return true;
        } catch (Throwable e) {
            Flash.auto(this, R.string.sh_server_fail);
            stopAll();
            return false;
        }
    }

    private ImageView qrView;
    private TextView credsView;
    private PulseView livePulse;

    private void showLive() {
        live = true;
        header(getString(R.string.sh_live_sub));
        content.removeAllViews();
        liveStatus = Ui.body(this, getString(R.string.sh_starting), 15, R.color.text_primary);
        content.addView(liveStatus);

        android.widget.FrameLayout qrWrap = new android.widget.FrameLayout(this);
        int qrCap = getResources().getDimensionPixelSize(R.dimen.share_qr_max);
        int side = Math.min(Layout.contentWidth(this) - Ui.dp(this, 80), qrCap);
        LinearLayout.LayoutParams wrapLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        wrapLp.gravity = Gravity.CENTER_HORIZONTAL;
        wrapLp.topMargin = Ui.dp(this, 10);
        LinearLayout qrCol = ShareUi.column(this, 18);
        qrCol.addView(qrWrap, wrapLp);
        liveRate = Ui.body(this, "", 20, R.color.text_primary);
        liveRate.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        liveRate.setGravity(Gravity.CENTER_HORIZONTAL);
        liveRate.setVisibility(View.GONE);
        qrCol.addView(liveRate, new LinearLayout.LayoutParams(-1, -2));
        content.addView(ShareUi.stage(this, ShareUi.SEND, qrCol));

        livePulse = new PulseView(this);
        livePulse.useAccent(this);
        int pulseSide = side + getResources().getDimensionPixelSize(R.dimen.share_pulse_margin);
        qrWrap.addView(livePulse, new android.widget.FrameLayout.LayoutParams(pulseSide, pulseSide, Gravity.CENTER));
        livePulse.start();

        qrView = new ImageView(this);
        qrView.setBackgroundResource(R.drawable.bg_qr_card);
        qrView.setClipToOutline(true);
        qrView.setElevation(Ui.dpf(this, 4f));
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            qrView.setOutlineAmbientShadowColor(Ui.color(this, R.color.shadow));
            qrView.setOutlineSpotShadowColor(Ui.color(this, R.color.shadow));
        }
        qrView.setPadding(Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 14), Ui.dp(this, 14));
        qrView.setVisibility(View.GONE);
        qrWrap.addView(qrView, new android.widget.FrameLayout.LayoutParams(side, side, Gravity.CENTER));

        airShown = false;
        lastRecv = 0;
        liveAir = new AirView(this);
        liveAir.icon(R.drawable.ic_wifi);
        liveAir.palette(0xFFFFFFFF, 0x38FFFFFF, 0xFFFFFFFF);
        liveAir.setMode(AirView.IDLE);
        liveAir.setVisibility(View.GONE);
        qrWrap.addView(liveAir, new android.widget.FrameLayout.LayoutParams(pulseSide, pulseSide, Gravity.CENTER));

        credsView = Ui.body(this, "", 14, R.color.text_secondary);
        credsView.setGravity(Gravity.CENTER_HORIZONTAL);
        content.addView(credsView);

        content.addView(Ui.noteCard(this, getString(R.string.sx_live_steps), R.color.info));

        content.addView(Ui.sectionTitle(this, getString(R.string.sh_activity)));
        livePeers = new SharePeers(this);
        content.addView(livePeers);
        liveSummary = new LinearLayout(this);
        liveSummary.setOrientation(LinearLayout.VERTICAL);
        liveSummary.setVisibility(View.GONE);
        content.addView(liveSummary);
        liveSpeed = Ui.body(this, "", 14, R.color.text_secondary);
        content.addView(liveSpeed);
        liveBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        Ui.tintRounded(this, liveBar);
        liveBar.setMax(1000);
        content.addView(Ui.block(this, liveBar));

        content.addView(row(R.drawable.ic_add, getString(R.string.sh_add_more), null, v -> addMoreLive()));
        if (method == M_NETWORK) {
            content.addView(row(R.drawable.ic_wifi, getString(R.string.sx_open_hotspot), null, v -> ShareNet.openTether(this)));
            content.addView(row(R.drawable.ic_wifi, getString(R.string.sx_open_wifi), null, v -> ShareNet.openWifi(this)));
        }
        content.addView(row(R.drawable.ic_refresh, getString(R.string.sx_switch), getString(R.string.sx_switch_sub), v -> chooseMethod(true)));
        content.addView(button(R.string.sh_copy_code, false, v -> copyCode()));
        content.addView(button(R.string.sh_stop, true, v -> confirmStop()));
        lastTick = System.currentTimeMillis();
        lastBytes = 0;
        ui.removeCallbacks(ticker);
        ui.postDelayed(ticker, 500);
        for (int k = 0; k < Math.min(content.getChildCount(), 9); k++) Ui.enter(content.getChildAt(k), k);
        tapRefresh();
    }

    private void showAir(final boolean on) {
        if (liveAir == null || qrView == null) return;
        airShown = on;
        if (liveRate != null) {
            liveRate.setText("");
            liveRate.setVisibility(on ? View.VISIBLE : View.GONE);
        }
        if (on) {
            if (livePulse != null) livePulse.stop();
            qrView.animate().alpha(0f).scaleX(0.8f).scaleY(0.8f).setDuration(Fx.dur(this, 220)).withEndAction(() -> {
                if (airShown) qrView.setVisibility(View.GONE);
                qrView.setAlpha(1f);
                qrView.setScaleX(1f);
                qrView.setScaleY(1f);
            }).start();
            if (livePulse != null) livePulse.setVisibility(View.GONE);
            liveAir.setVisibility(View.VISIBLE);
            liveAir.clearProgress();
            liveAir.setMode(AirView.IDLE);
            liveAir.popIn();
            liveAir.start();
            Fx.done(liveAir);
        } else {
            liveAir.stop();
            liveAir.setVisibility(View.GONE);
            if (livePulse != null) {
                livePulse.setVisibility(View.VISIBLE);
                livePulse.start();
            }
            if (link != null && (!link.ips.isEmpty() || !link.ssid.isEmpty())) {
                qrView.setVisibility(View.VISIBLE);
                Ui.successPop(qrView);
            }
        }
    }

    @Override
    protected int tapMode() {
        return live && server != null ? TapShare.SERVE : TapShare.AUTO;
    }

    @Override
    protected void onTapPeer() {
        TapShare.ripple(this);
        Fx.done(content);
    }

    @Override
    protected void onTapLink(String code) {
    }

    private void addMoreLive() {
        String[] items = {getString(R.string.sh_add_files), getString(R.string.sh_add_folder),
                getString(R.string.sx_t_contacts), getString(R.string.sx_t_text)};
        new Dlg(this).setTitle(getString(R.string.sh_add_more)).setItems(items, (d, w) -> {
            if (w == 0) openPicker(false);
            else if (w == 1) openPicker(true);
            else if (w == 2) pickContacts();
            else pickText();
        }).show();
    }

    private void copyCode() {
        if (link == null) return;
        try {
            Safe.copySensitive(this, "fmshare", link.encode());
            Flash.ok(this, R.string.copied);
        } catch (Throwable ignored) {
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (live) refreshNet();
    }

    private static String joinIps(List<String> ips) {
        StringBuilder sb = new StringBuilder();
        for (String ip : ips) {
            if (sb.length() > 0) sb.append(',');
            sb.append(ip);
        }
        return sb.toString();
    }

    private String currentSsid() {
        if (method == M_HOTSPOT && hotspot.active) return hotspot.ssid;
        if (method == M_DIRECT && p2p.active) return p2p.ssid;
        return "";
    }

    private void refreshNet() {
        if (destroyed || !live || server == null || link == null || qrView == null) return;
        if ((method == M_HOTSPOT && !hotspot.active) || (method == M_DIRECT && !p2p.active)) return;
        List<String> ips = ShareNet.localIps();
        String key = joinIps(ips) + "|" + currentSsid();
        if (!key.equals(lastIps)) applyLink(ips);
    }

    private void publish() {
        if (destroyed || server == null) return;
        List<String> ips = ShareNet.localIps();
        if (ips.isEmpty() && ipTries < 24 && method != M_NETWORK) {
            ipTries++;
            liveStatus.setText(R.string.sh_live_wait_ip);
            ui.postDelayed(this::publish, 600);
            return;
        }
        applyLink(ips);
    }

    private void applyLink(List<String> ips) {
        if (destroyed || server == null || link == null) return;
        link.ips = ips;
        if (method == M_HOTSPOT && hotspot.active) {
            link.ssid = hotspot.ssid;
            link.pass = hotspot.pass;
            link.sec = hotspot.sec;
        } else if (method == M_DIRECT && p2p.active) {
            link.ssid = p2p.ssid;
            link.pass = p2p.pass;
            link.sec = 1;
        } else {
            link.ssid = "";
            link.pass = "";
        }
        lastIps = joinIps(ips) + "|" + link.ssid;
        TapShare.setLink(ips.isEmpty() && link.ssid.isEmpty() ? null : link.encode());
        boolean usable = !ips.isEmpty() || !link.ssid.isEmpty();
        if (usable) {
            try {
                Bitmap bm = ShareQr.make(link.encode(), 720);
                qrView.setImageBitmap(bm);
                if (qrView.getVisibility() != View.VISIBLE && !airShown) {
                    qrView.setVisibility(View.VISIBLE);
                    Ui.successPop(qrView);
                }
            } catch (Throwable e) {
                qrView.setVisibility(View.GONE);
            }
        } else {
            qrView.setVisibility(View.GONE);
        }
        liveStatus.setText(!usable ? R.string.sx_live_wait_net
                : (link.ssid.isEmpty() ? R.string.sh_live_ready_manual : R.string.sh_live_ready));
        StringBuilder sb = new StringBuilder();
        if (!link.ssid.isEmpty()) {
            sb.append(getString(R.string.sh_ssid, link.ssid)).append('\n');
            sb.append(getString(R.string.sh_pass, link.pass.isEmpty() ? "-" : link.pass)).append('\n');
        }
        if (!ips.isEmpty()) {
            StringBuilder a = new StringBuilder();
            for (String ip : ips) {
                if (a.length() > 0) a.append("  |  ");
                a.append(ip);
            }
            sb.append(getString(R.string.sh_addr, a + ":" + link.port));
        }
        credsView.setText(sb.toString());
    }

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            if (destroyed || !live || server == null) return;
            long now = System.currentTimeMillis();
            long bytes = server.sent.get() + server.received.get();
            long dt = Math.max(1, now - lastTick);
            double inst = (bytes - lastBytes) * 1000.0 / dt;
            speed = speed == 0 ? inst : speed * 0.6 + inst * 0.4;
            if (inst >= 1024) activeMs += dt;
            lastTick = now;
            lastBytes = bytes;
            List<String> peers = server.peers();
            livePeers.update(peers, inst >= 1024 && server.received.get() <= lastRecv);
            if (peers.isEmpty()) {
                if (airShown && liveAir != null && liveAir.mode() != AirView.DONE) showAir(false);
                if (livePulse != null && !airShown) livePulse.start();
            } else if (!airShown) {
                showAir(true);
            }
            if (airShown && liveAir != null) {
                long tot = Math.max(1, server.total());
                long snt = server.sent.get();
                long rcv = server.received.get();
                boolean allSent = server.total() > 0 && snt >= server.total() && inst < 1024 && rcv == lastRecv;
                if (allSent && !recorded) {
                    recorded = true;
                    ShareSmart.record(ShareSendActivity.this, true, snt, activeMs, (int) server.count());
                }
                if (allSent) liveAir.setMode(AirView.DONE);
                else if (rcv > lastRecv && inst >= 1024) liveAir.setMode(AirView.RECEIVE);
                else if (inst >= 1024 || snt < server.total()) liveAir.setMode(AirView.SEND);
                else liveAir.setMode(AirView.IDLE);
                lastRecv = rcv;
                if (snt > 0 || allSent) liveAir.setProgress(Math.min(1f, snt / (float) tot));
                liveRate.setText((int) Math.min(100, snt * 100 / tot) + "%  \u00B7  " + Fmt.size((long) speed) + "/s");
                showSummary(allSent);
            }
            long total = Math.max(1, server.total());
            liveSpeed.setText(getString(R.string.sh_live_stats, Fmt.size(server.sent.get()), Fmt.size(server.received.get()),
                    Fmt.size((long) speed) + "/s", server.count()));
            Ui.animateProgress(liveBar, (int) Math.min(1000, server.sent.get() * 1000 / total));
            if (++tickCount % 6 == 0) refreshNet();
            ui.postDelayed(this, 500);
        }
    };

    private void showSummary(boolean on) {
        if (!on) {
            liveSummary.setVisibility(View.GONE);
            return;
        }
        if (liveSummary.getVisibility() == View.VISIBLE) return;
        liveSummary.removeAllViews();
        LinearLayout stats = new LinearLayout(this);
        stats.addView(ShareUi.stat(this, String.valueOf(server.count()), getString(R.string.sm_files)),
                new LinearLayout.LayoutParams(0, -2, 1f));
        stats.addView(ShareUi.stat(this, Fmt.size(server.sent.get()), getString(R.string.sm_size)),
                new LinearLayout.LayoutParams(0, -2, 1f));
        liveSummary.addView(Ui.block(this, stats));
        List<String> names = new ArrayList<>();
        for (Group g : groups) for (ShareItem i : g.items) names.add(i.rel.substring(i.rel.lastIndexOf('/') + 1));
        int shown = Math.min(names.size(), 8);
        for (int i = 0; i < shown; i++) {
            TextView t = Ui.body(this, names.get(i), 14, R.color.text_secondary);
            t.setSingleLine(true);
            t.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
            liveSummary.addView(t);
        }
        if (names.size() > shown) liveSummary.addView(Ui.footer(this, getString(R.string.sh_offer_more, names.size() - shown)));
        liveSummary.setVisibility(View.VISIBLE);
        for (int i = 0; i < liveSummary.getChildCount(); i++) Ui.enter(liveSummary.getChildAt(i), i);
    }

    private void confirmStop() {
        new Dlg(this).setTitle(R.string.sh_stop)
                .setMessage(R.string.sh_stop_q)
                .setPositiveButton(R.string.sh_stop, (d, w) -> finish())
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private static final class PickRow extends LinearLayout {
        private final android.widget.ImageView mark;
        private final android.widget.ImageView icon;
        private final TextView label;

        PickRow(Context c, boolean withIcon) {
            super(c);
            setOrientation(HORIZONTAL);
            setGravity(android.view.Gravity.CENTER_VERTICAL);
            setPaddingRelative(Ui.dp(c, 4), 0, Ui.dp(c, 8), 0);
            android.util.TypedValue tv = new android.util.TypedValue();
            if (c.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tv, true) && tv.resourceId != 0) {
                setBackgroundResource(tv.resourceId);
            }
            setLayoutParams(new AbsListView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(c, withIcon ? 58 : 52)));
            mark = new android.widget.ImageView(c);
            mark.setImageResource(R.drawable.bg_check);
            mark.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            LayoutParams mp = new LayoutParams(Ui.dp(c, 24), Ui.dp(c, 24));
            mp.setMarginEnd(Ui.dp(c, 14));
            addView(mark, mp);
            icon = new android.widget.ImageView(c);
            if (withIcon) {
                LayoutParams ip = new LayoutParams(Ui.dp(c, 40), Ui.dp(c, 40));
                ip.setMarginEnd(Ui.dp(c, 12));
                addView(icon, ip);
            }
            label = new TextView(c);
            label.setTextColor(Ui.color(c, R.color.text_primary));
            label.setTextSize(15);
            label.setSingleLine(true);
            label.setEllipsize(android.text.TextUtils.TruncateAt.END);
            label.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
            addView(label, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }

        String iconKey;

        static android.graphics.drawable.Drawable copyOf(android.graphics.drawable.Drawable d) {
            if (d != null && d.getConstantState() != null) return d.getConstantState().newDrawable().mutate();
            return d;
        }

        void bind(CharSequence text, android.graphics.drawable.Drawable ic, boolean on) {
            label.setText(text);
            icon.animate().cancel();
            icon.setAlpha(1f);
            if (icon.getParent() != null) icon.setImageDrawable(ic);
            setOn(on);
        }

        void setIcon(android.graphics.drawable.Drawable ic) {
            if (icon.getParent() == null) return;
            icon.setImageDrawable(ic);
            if (Fx.motion(getContext())) {
                icon.setAlpha(0f);
                icon.animate().alpha(1f).setDuration(Fx.dur(getContext(), Motion.NORMAL)).start();
            }
        }

        void setOn(boolean on) {
            mark.setSelected(on);
        }

        @Override
        public void setSelected(boolean selected) {
        }
    }
}
