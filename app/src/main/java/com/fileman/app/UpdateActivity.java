package com.fileman.app;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import java.io.File;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Checks the app's GitHub Releases for a newer APK, downloads it and starts the installer. */
public class UpdateActivity extends BaseActivity {
    private final ExecutorService io = Bg.single("fm-bg");
    private final Handler ui = new Handler(Looper.getMainLooper());

    private LinearLayout content;
    private View loading;
    private Updater.Info info;
    private String errorText;
    private boolean checked = false;
    private boolean autostart = false;
    private boolean busy = false;

    private AlertDialog progressDialog;
    private ProgressBar progressBar;
    private TextView progressText;
    private final boolean[] cancel = {false};

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_detail);
        useGroupedBackground();
        ((TextView) findViewById(R.id.title)).setText(R.string.upd_title);
        updateSubtitle();
        findViewById(R.id.btnBack).setOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());
        findViewById(R.id.btnRefresh).setOnClickListener(v -> check());
        loading = findViewById(R.id.loading);
        if (loading instanceof ProgressBar) Ui.tint(this, (ProgressBar) loading);
        content = findViewById(R.id.content);
        autostart = getIntent().getBooleanExtra("autostart", false);
        render();
        check();
    }

    private void updateSubtitle() {
        String repo = Store.updateRepo(this);
        ((TextView) findViewById(R.id.subtitle)).setText(repo.isEmpty() ? getString(R.string.upd_no_source_short) : repo);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        cancel[0] = true;
        ui.removeCallbacksAndMessages(null);
        io.shutdownNow();
        hideProgress();
    }

    private void post(Runnable r) {
        ui.post(() -> {
            if (!isFinishing() && !isDestroyed()) r.run();
        });
    }

    private void check() {
        final String[] src = Updater.split(Store.updateRepo(this));
        if (src == null) {
            loading.setVisibility(View.INVISIBLE);
            checked = true;
            info = null;
            errorText = getString(R.string.upd_no_source);
            render();
            return;
        }
        loading.setVisibility(View.VISIBLE);
        errorText = null;
        final boolean pre = Store.updatePre(this);
        io.execute(() -> {
            try {
                final Updater.Info in = Updater.check(this, src[0], src[1], pre);
                Store.setLastUpdateCheck(this, System.currentTimeMillis());
                post(() -> {
                    loading.setVisibility(View.INVISIBLE);
                    info = in;
                    checked = true;
                    render();
                    if (autostart && in != null && in.newer) {
                        autostart = false;
                        download();
                    }
                });
            } catch (Exception e) {
                final boolean notFound = e instanceof Updater.ApiException && ((Updater.ApiException) e).code == 404;
                final String raw = e.getMessage() == null ? e.toString() : e.getMessage();
                post(() -> {
                    loading.setVisibility(View.INVISIBLE);
                    checked = true;
                    info = null;
                    errorText = notFound ? getString(R.string.upd_repo_404, src[0] + "/" + src[1])
                            : getString(R.string.upd_error, raw);
                    render();
                });
            }
        });
    }

    /** Big status card at the top: what is going on with updates, in one glance. */
    private View hero() {
        int iconRes;
        String title;
        String sub = Updater.installedName(this) + " (" + Updater.installedCode(this) + ")";
        if (!checked) {
            iconRes = R.drawable.ic_refresh;
            title = getString(R.string.upd_checking);
        } else if (info != null && info.newer) {
            iconRes = R.drawable.ic_download;
            title = getString(R.string.upd_available);
            sub = getString(R.string.upd_prompt_msg, info.tag, Updater.installedName(this));
        } else if (info != null && errorText == null) {
            iconRes = R.drawable.ic_check_circle;
            title = getString(R.string.upd_up_to_date);
        } else {
            iconRes = R.drawable.ic_info;
            title = getString(R.string.upd_check);
        }
        final int gutter = getResources().getDimensionPixelSize(R.dimen.gutter);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(android.view.Gravity.CENTER_HORIZONTAL);
        card.setPadding(Ui.dp(this, 18), Ui.dp(this, 20), Ui.dp(this, 18), Ui.dp(this, 18));
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setColor(Ui.color(this, R.color.surface));
        bg.setCornerRadius(Ui.dp(this, 22));
        card.setBackground(bg);

        android.widget.ImageView badge = new android.widget.ImageView(this);
        badge.setImageResource(iconRes);
        badge.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
        badge.setPadding(Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16));
        boolean good = checked && info != null && info.newer;
        badge.setImageTintList(android.content.res.ColorStateList.valueOf(
                Ui.color(this, good ? R.color.on_accent : R.color.accent_text)));
        android.graphics.drawable.GradientDrawable bb = new android.graphics.drawable.GradientDrawable();
        bb.setColor(Ui.color(this, good ? R.color.accent : R.color.accent_soft));
        bb.setCornerRadius(Ui.dp(this, 20));
        badge.setBackground(bb);
        card.addView(badge, new LinearLayout.LayoutParams(Ui.dp(this, 64), Ui.dp(this, 64)));

        TextView t = new TextView(this);
        t.setText(title);
        t.setTextSize(18);
        t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        t.setGravity(android.view.Gravity.CENTER);
        t.setTextColor(Ui.color(this, R.color.text_primary));
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(-1, -2);
        tp.topMargin = Ui.dp(this, 12);
        card.addView(t, tp);

        TextView st = new TextView(this);
        st.setText(sub);
        st.setTextSize(13);
        st.setGravity(android.view.Gravity.CENTER);
        st.setTextColor(Ui.color(this, R.color.text_secondary));
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, -2);
        sp.topMargin = Ui.dp(this, 4);
        card.addView(st, sp);

        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-1, -2);
        cp.setMargins(gutter, Ui.dp(this, 8), gutter, 0);
        card.setLayoutParams(cp);
        return card;
    }

    private void render() {
        content.removeAllViews();

        // 1 - status, and the one button that matters
        content.addView(hero());
        if (checked && errorText != null) {
            content.addView(Ui.noteCard(this, errorText, R.color.bad));
        } else if (checked && info == null) {
            content.addView(Ui.noteCard(this, getString(R.string.upd_none_found), R.color.text_secondary));
        }
        if (info != null) {
            Button install = Ui.block(this, Ui.button(this,
                    info.newer ? R.string.upd_download_install : R.string.upd_reinstall, info.newer));
            ((LinearLayout.LayoutParams) install.getLayoutParams()).topMargin = Ui.dp(this, 12);
            install.setOnClickListener(v -> download());
            content.addView(install);

            // 2 - what changed
            String notes = Updater.cleanNotes(info.body);
            if (!notes.isEmpty()) {
                content.addView(Ui.sectionTitle(this, getString(R.string.upd_notes)));
                content.addView(Ui.noteCard(this, notes, R.color.text_primary));
            }
        }

        // 3 - versions and release actions
        content.addView(Ui.sectionTitle(this, getString(R.string.upd_version_section)));
        LinearLayout group = new LinearLayout(this);
        group.setOrientation(LinearLayout.VERTICAL);
        group.addView(Ui.rowView(this, content, new Row(R.drawable.ic_package, true, getString(R.string.upd_current),
                Updater.installedName(this) + " (" + Updater.installedCode(this) + ")", false, false), null));
        if (!checked) {
            group.addView(Ui.rowView(this, content, new Row(R.drawable.ic_refresh, true, getString(R.string.upd_latest),
                    getString(R.string.upd_checking), false, false), null));
        } else if (info != null) {
            String title = info.name.isEmpty() ? info.tag : info.name;
            if (!info.name.isEmpty() && !info.name.equals(info.tag)) title = title + "  (" + info.tag + ")";
            StringBuilder sub = new StringBuilder(Fmt.size(info.assetSize));
            String ago = Fmt.ago(info.publishedAt);
            if (!ago.isEmpty()) sub.append(" \u00b7 ").append(getString(R.string.upd_published, ago));
            if (info.assetName.toLowerCase(Locale.US).contains("debug")) {
                sub.append(" \u00b7 ").append(getString(R.string.upd_debug_note));
            }
            Row latest = new Row(R.drawable.ic_download, true, title, sub.toString(), false, false);
            if (info.newer) latest.badge(getString(R.string.upd_badge_new), Ui.color(this, R.color.accent_text));
            else latest.badge(getString(R.string.upd_badge_current), Ui.color(this, R.color.ok));
            group.addView(Ui.rowView(this, content, latest, null));
        }
        if (info != null && !info.htmlUrl.isEmpty()) {
            group.addView(Ui.rowView(this, content, new Row(R.drawable.ic_open, false,
                    getString(R.string.upd_view_release), null, false, true), v -> openUrl(info.htmlUrl)));
        }
        if (info != null && info.newer) {
            group.addView(Ui.rowView(this, content, new Row(R.drawable.ic_clock, false,
                    getString(R.string.upd_skip_version), info.tag, false, false), v -> {
                Store.setSkippedVersion(this, info.tag);
                Toast.makeText(this, getString(R.string.upd_skipped, info.tag), Toast.LENGTH_SHORT).show();
            }));
        }
        Ui.group(this, group);
        content.addView(group);

        // 4 - settings
        content.addView(Ui.sectionTitle(this, getString(R.string.upd_settings)));
        LinearLayout opts = new LinearLayout(this);
        opts.setOrientation(LinearLayout.VERTICAL);
        String repo = Store.updateRepo(this);
        opts.addView(Ui.rowView(this, content, new Row(R.drawable.ic_info, false, getString(R.string.upd_source),
                repo.isEmpty() ? getString(R.string.upd_no_source_short) : repo, false, true), v -> editSource()));
        final Ui.Toggle auto = Ui.toggle(this, opts, R.string.upd_auto, 0, Store.autoUpdate(this));
        auto.withIcon(R.drawable.ic_refresh);
        auto.onChange((b, on) -> Store.setAutoUpdate(this, on));
        opts.addView(auto.view);
        final Ui.Toggle pre = Ui.toggle(this, opts, R.string.upd_pre, 0, Store.updatePre(this));
        pre.withIcon(R.drawable.ic_code);
        pre.onChange((b, on) -> {
            Store.setUpdatePre(this, on);
            check();
        });
        opts.addView(pre.view);
        Ui.group(this, opts);
        content.addView(opts);

        // 5 - the other apps of the family
        content.addView(Ui.sectionTitle(this, getString(R.string.eco_title)));
        LinearLayout eco = new LinearLayout(this);
        eco.setOrientation(LinearLayout.VERTICAL);
        for (final Semo.Sibling sib : Semo.siblings(this)) {
            eco.addView(Ui.rowView(this, content, new Row(R.drawable.ic_package, true,
                    sib.label.toString(), sib.version + " (" + sib.code + ")", false, true), v -> Semo.open(this, sib.pkg)));
        }
        if (eco.getChildCount() == 0) {
            eco.addView(Ui.rowView(this, content, new Row(R.drawable.ic_info, false,
                    getString(R.string.eco_none), null, false, false), null));
        }
        final Ui.Toggle link = Ui.toggle(this, eco, R.string.eco_link, 0, Store.intPref(this, "semo_link", 1) == 1);
        link.onChange((b, on) -> Store.setIntPref(this, "semo_link", on ? 1 : 0));
        eco.addView(link.view);
        Ui.group(this, eco);
        content.addView(eco);

        content.addView(Ui.noteCard(this, getString(R.string.upd_sign_note), R.color.text_secondary));
    }

    private void openUrl(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception e) {
            Toast.makeText(this, R.string.fm_no_app, Toast.LENGTH_SHORT).show();
        }
    }

    private void editSource() {
        LinearLayout box = Ui.box(this);
        final EditText src = Ui.edit(this, getString(R.string.upd_source_hint), Store.updateRepo(this));
        box.addView(Ui.label(this, getString(R.string.upd_source_hint)));
        box.addView(src);
        new Dlg(this)
                .setTitle(R.string.upd_source)
                .setView(box)
                .setPositiveButton(R.string.save, (d, w) -> {
                    String v = src.getText().toString().trim();
                    if (Updater.split(v) == null) {
                        Toast.makeText(this, R.string.upd_source_bad, Toast.LENGTH_SHORT).show();
                        return;
                    }
                    Store.setUpdateRepo(this, v);
                    Store.setSkippedVersion(this, "");
                    updateSubtitle();
                    checked = false;
                    info = null;
                    render();
                    check();
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    // ------------------------------------------------------------------ download + install

    private void showProgress() {
        hideProgress();
        cancel[0] = false;
        LinearLayout box = Ui.box(this);
        box.setPadding(Ui.dp(this, 22), Ui.dp(this, 14), Ui.dp(this, 22), Ui.dp(this, 8));
        progressText = new TextView(this);
        progressText.setTextColor(Ui.color(this, R.color.text_secondary));
        progressText.setTextSize(14);
        progressText.setPadding(0, 0, 0, Ui.dp(this, 12));
        progressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progressBar.setIndeterminate(true);
        Ui.tintRounded(this, progressBar);
        box.addView(progressText);
        box.addView(progressBar, new LinearLayout.LayoutParams(-1, Ui.dp(this, 6)));
        progressText.setText(R.string.downloading);
        progressDialog = new Dlg(this).setTitle(R.string.downloading).setView(box).setCancelable(false)
                .setNegativeButton(R.string.cancel, (d, w) -> cancel[0] = true)
                .create();
        progressDialog.show();
    }

    private void updateBytes(long done, long total) {
        if (progressBar == null) return;
        if (total > 0) {
            progressBar.setIndeterminate(false);
            progressBar.setMax(1000);
            progressBar.setProgress((int) (done * 1000 / total));
            progressText.setText(getString(R.string.upd_progress, Fmt.size(done), Fmt.size(total)));
        } else {
            progressText.setText(Fmt.size(done));
        }
    }

    private void hideProgress() {
        if (progressDialog != null) {
            try {
                progressDialog.dismiss();
            } catch (Exception ignored) {
            }
            progressDialog = null;
        }
        progressBar = null;
        progressText = null;
    }

    private void download() {
        final Updater.Info in = info;
        if (in == null || busy) return;
        busy = true;
        showProgress();
        io.execute(() -> {
            try {
                final File apk = Updater.download(this, in, (done, total) -> post(() -> updateBytes(done, total)), cancel);
                post(() -> {
                    busy = false;
                    hideProgress();
                    Perms.installApk(this, apk);
                });
            } catch (final Exception e) {
                post(() -> {
                    busy = false;
                    hideProgress();
                    if (cancel[0]) {
                        Toast.makeText(this, R.string.fm_cancelled, Toast.LENGTH_SHORT).show();
                        return;
                    }
                    String msg = e instanceof Updater.VerifyException
                            ? getString(((Updater.VerifyException) e).resId)
                            : getString(R.string.upd_error, e.getMessage() == null ? e.toString() : e.getMessage());
                    new Dlg(this).setTitle(R.string.error).setMessage(msg)
                            .setPositiveButton(android.R.string.ok, null).show();
                });
            }
        });
    }
}
