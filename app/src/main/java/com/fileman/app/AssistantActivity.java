package com.fileman.app;

import android.content.Intent;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.LinearLayout;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;

public class AssistantActivity extends BaseActivity {
    private final ExecutorService io = Bg.single("fm-bg");
    private final Handler ui = new Handler(Looper.getMainLooper());
    private volatile boolean destroyed;
    private volatile int gen;
    private LinearLayout content;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_detail);
        useGroupedBackground();
        ((android.widget.TextView) findViewById(R.id.title)).setText(R.string.sm_title);
        findViewById(R.id.subtitle).setVisibility(View.GONE);
        findViewById(R.id.btnBack).setOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());
        findViewById(R.id.btnRefresh).setOnClickListener(v -> render());
        content = findViewById(R.id.content);
    }

    @Override
    protected void onResume() {
        super.onResume();
        render();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        destroyed = true;
        io.shutdownNow();
    }

    private void open(String mode) {
        startActivity(new Intent(this, SmartActivity.class).putExtra(SmartActivity.EXTRA, mode));
    }

    private View row(LinearLayout box, int icon, int color, String title, String sub, View.OnClickListener click) {
        return Ui.rowView(this, box, new Row(icon, false, title, sub, false, true).tint(Ui.color(this, color)), click);
    }

    private LinearLayout card() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        return box;
    }

    private View tile(int icon, int color, int title, String mode) {
        return Ui.tile(this, icon, color, getString(title), null, v -> open(mode));
    }

    private void render() {
        content.removeAllViews();
        if (!Perms.hasAllFiles(this)) {
            content.addView(Ui.noteCard(this, getString(R.string.sm_need_files), R.color.warn));
            android.widget.Button grant = Ui.block(this, Ui.button(this, R.string.fm_perm_grant, true));
            grant.setOnClickListener(v -> Perms.requestAllFiles(this));
            content.addView(grant);
            return;
        }
        final LinearLayout attention = card();
        content.addView(attention);

        content.addView(Ui.sectionTitle(this, getString(R.string.home_tools)));
        List<View> tiles = new ArrayList<>();
        tiles.add(tile(R.drawable.ic_copy, R.color.violet, R.string.ver_title, SmartActivity.M_VERSIONS));
        tiles.add(tile(R.drawable.ic_folder, R.color.info, R.string.sm_org, SmartActivity.M_ORG));
        tiles.add(tile(R.drawable.ic_sort, R.color.lime, R.string.sm_auto, SmartActivity.M_AUTO));
        tiles.add(tile(R.drawable.ic_rename, R.color.warn, R.string.sm_name, SmartActivity.M_NAME));
        tiles.add(tile(R.drawable.ic_delete, R.color.ok, R.string.sm_clean, SmartActivity.M_CLEAN));
        tiles.add(tile(R.drawable.ic_search, R.color.info, R.string.sm_find, SmartActivity.M_FIND));
        tiles.add(tile(R.drawable.ic_shield, R.color.bad, R.string.sm_guard, SmartActivity.M_GUARD));
        tiles.add(tile(R.drawable.ic_delete, R.color.bad, R.string.bin_title, SmartActivity.M_BIN));
        content.addView(Ui.grid(this, tiles));

        content.addView(Ui.sectionTitle(this, getString(R.string.as_auto_section)));
        LinearLayout auto = card();
        Ui.Toggle sort = Ui.toggle(this, auto, R.string.as_auto_sort, R.string.as_auto_sort_sub,
                AutoOrganize.autoDownloads(this));
        sort.onChange((b, on) -> AutoOrganize.setAutoDownloads(this, on));
        auto.addView(sort.view);
        Ui.Toggle versions = Ui.toggle(this, auto, R.string.as_auto_ver, R.string.as_auto_ver_sub, Versions.auto(this));
        versions.onChange((b, on) -> Versions.setAuto(this, on));
        auto.addView(versions.view);
        Ui.Toggle learn = Ui.toggle(this, auto, R.string.as_learn, R.string.as_learn_sub, Assistant.enabled(this));
        learn.onChange((b, on) -> Assistant.setEnabled(this, on));
        auto.addView(learn.view);
        Ui.group(this, auto);
        content.addView(auto);

        content.addView(Ui.sectionTitle(this, getString(R.string.as_rules)));
        List<Habits.Rule> rules = Habits.active(this);
        if (rules.isEmpty()) {
            content.addView(Ui.footer(this, getString(R.string.as_rules_none)));
        } else {
            LinearLayout box = card();
            String root = Environment.getExternalStorageDirectory().getAbsolutePath();
            for (final Habits.Rule r : rules) {
                String title = r.byName() ? getString(R.string.as_rule_name, r.subject())
                        : getString(R.string.as_rule_ext, r.subject());
                String dir = r.dir.startsWith(root) ? r.dir.substring(root.length()) : r.dir;
                box.addView(row(box, R.drawable.ic_folder, R.color.info, title, dir, v -> new Dlg(this)
                        .setTitle(R.string.as_rule_forget)
                        .setMessage(title + "\n" + dir)
                        .setPositiveButton(R.string.delete, (d, w) -> {
                            Habits.forget(this, r);
                            render();
                        })
                        .setNegativeButton(R.string.cancel, null)
                        .show()));
            }
            Ui.group(this, box);
            content.addView(box);
        }
        final int due = ++gen;
        ui.postDelayed(() -> {
            if (!destroyed && due == gen) count(attention);
        }, Motion.SLOW + 80);
    }

    private void count(final LinearLayout box) {
        final int my = ++gen;
        io.execute(() -> {
            final List<Versions.Group> groups = Versions.scan(this, Environment.getExternalStorageDirectory(),
                    () -> destroyed || my != gen);
            final int loose = SmartPlan.organize(this, SmartPlan.downloads(), () -> destroyed || my != gen).size();
            final int guard = SmartGuard.pending(this);
            ui.post(() -> {
                if (destroyed || my != gen) return;
                int old = 0;
                long bytes = 0;
                for (Versions.Group g : groups) {
                    old += g.older.size();
                    bytes += Versions.bytes(g);
                }
                if (old > 0) {
                    box.addView(row(box, R.drawable.ic_copy, R.color.violet, getString(R.string.ver_title),
                            getString(R.string.ver_found, old, Fmt.size(bytes)), v -> open(SmartActivity.M_VERSIONS)));
                }
                if (loose > 0) {
                    box.addView(row(box, R.drawable.ic_folder, R.color.info, getString(R.string.sm_org),
                            getString(R.string.as_loose, loose), v -> open(SmartActivity.M_ORG)));
                }
                if (guard > 0) {
                    box.addView(row(box, R.drawable.ic_shield, R.color.bad, getString(R.string.sm_guard),
                            getString(R.string.as_guard_m, guard), v -> open(SmartActivity.M_GUARD)));
                }
                if (box.getChildCount() == 0) {
                    box.addView(Ui.noteCard(this, getString(R.string.as_all_good), R.color.ok));
                } else {
                    box.addView(Ui.sectionTitle(this, getString(R.string.as_attention)), 0);
                    Ui.group(this, box);
                }
            });
        });
    }
}
