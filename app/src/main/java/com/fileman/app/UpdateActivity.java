package com.fileman.app;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.graphics.drawable.GradientDrawable;
import android.view.Menu;
import android.view.SubMenu;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.widget.PopupMenu;

import java.io.File;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Checks the app's GitHub Releases for a newer APK, downloads it and starts the installer. */
public class UpdateActivity extends BaseActivity {
    private final ExecutorService io = Bg.single("fm-bg");
    private final Handler ui = new Handler(Looper.getMainLooper());

    private View loading;
    private TextView verTitle;
    private TextView verStatus;
    private TextView verDetail;
    private TextView verNotes;
    private Button action;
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
        setContentView(R.layout.activity_update);
        useGroupedBackground();
        findViewById(R.id.btnBack).setOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());
        findViewById(R.id.btnMore).setOnClickListener(this::showMenu);
        loading = findViewById(R.id.loading);
        if (loading instanceof ProgressBar) Ui.tint(this, (ProgressBar) loading);
        verTitle = findViewById(R.id.verTitle);
        verStatus = findViewById(R.id.verStatus);
        verDetail = findViewById(R.id.verDetail);
        verNotes = findViewById(R.id.verNotes);
        action = findViewById(R.id.btnAction);
        Ui.press(this, action);
        autostart = getIntent().getBooleanExtra("autostart", false);
        render();
        check();
    }

    @Override
    protected boolean glassScreen() {
        return false;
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
        checked = false;
        render();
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

    private void render() {
        String installed = Updater.installedName(this);
        boolean newer = checked && info != null && info.newer;
        verTitle.setText(newer ? info.tag : installed);

        String status;
        if (!checked) status = getString(R.string.upd_checking);
        else if (errorText != null) status = errorText;
        else if (info == null) status = getString(R.string.upd_none_found);
        else if (newer) status = getString(R.string.upd_available);
        else status = getString(R.string.upd_up_to_date);
        verStatus.setText(status);
        verStatus.setTextColor(Ui.color(this, checked && errorText != null ? R.color.bad : R.color.text_secondary));

        StringBuilder det = new StringBuilder();
        if (newer) {
            det.append(Fmt.size(info.assetSize));
            String ago = Fmt.ago(info.publishedAt);
            if (!ago.isEmpty()) det.append(" \u00b7 ").append(getString(R.string.upd_published, ago));
            det.append("\n").append(getString(R.string.upd_current)).append(": ")
                    .append(installed).append(" (").append(Updater.installedCode(this)).append(")");
            if (info.assetName.toLowerCase(Locale.US).contains("debug")) {
                det.append("\n").append(getString(R.string.upd_debug_note));
            }
        } else if (checked && info != null && errorText == null) {
            det.append(Updater.installedCode(this) > 0 ? "(" + Updater.installedCode(this) + ")" : "");
        }
        verDetail.setText(det);
        verDetail.setVisibility(det.length() == 0 ? View.GONE : View.VISIBLE);

        String notes = newer ? Updater.cleanNotes(info.body) : "";
        verNotes.setText(notes);
        verNotes.setVisibility(notes.isEmpty() ? View.GONE : View.VISIBLE);

        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(Ui.dp(this, 28));
        if (!checked) {
            action.setText(R.string.upd_checking);
            action.setEnabled(false);
            bg.setColor(Ui.color(this, R.color.accent_soft));
            action.setTextColor(Ui.color(this, R.color.accent_text));
            action.setOnClickListener(null);
        } else {
            action.setEnabled(true);
            bg.setColor(Ui.color(this, R.color.accent));
            action.setTextColor(Ui.color(this, R.color.on_accent));
            if (newer) {
                action.setText(R.string.upd_download_install);
                action.setOnClickListener(v -> download());
            } else {
                action.setText(R.string.upd_check);
                action.setOnClickListener(v -> check());
            }
        }
        action.setBackground(bg);
    }

    private void showMenu(View anchor) {
        PopupMenu pm = new PopupMenu(this, anchor);
        Menu m = pm.getMenu();
        String repo = Store.updateRepo(this);
        m.add(0, 1, 0, getString(R.string.upd_source) + ": " + (repo.isEmpty() ? getString(R.string.upd_no_source_short) : repo));
        m.add(0, 2, 1, R.string.upd_auto).setCheckable(true).setChecked(Store.autoUpdate(this));
        m.add(0, 3, 2, R.string.upd_pre).setCheckable(true).setChecked(Store.updatePre(this));
        if (info != null && !info.htmlUrl.isEmpty()) m.add(0, 4, 3, R.string.upd_view_release);
        if (info != null && info.newer) m.add(0, 5, 4, getString(R.string.upd_skip_version) + " (" + info.tag + ")");
        if (info != null && !info.newer) m.add(0, 6, 5, R.string.upd_reinstall);
        SubMenu eco = m.addSubMenu(0, 7, 6, R.string.eco_title);
        final List<Semo.Sibling> sibs = Semo.siblings(this);
        for (int i = 0; i < sibs.size(); i++) {
            Semo.Sibling sib = sibs.get(i);
            eco.add(1, 100 + i, i, sib.label + "  " + sib.version + " (" + sib.code + ")");
        }
        if (sibs.isEmpty()) eco.add(1, 99, 0, R.string.eco_none).setEnabled(false);
        eco.add(2, 98, 1000, R.string.eco_link).setCheckable(true)
                .setChecked(Store.intPref(this, "semo_link", 1) == 1);
        pm.setOnMenuItemClickListener(it -> {
            int id = it.getItemId();
            if (id == 1) editSource();
            else if (id == 2) Store.setAutoUpdate(this, !Store.autoUpdate(this));
            else if (id == 3) {
                Store.setUpdatePre(this, !Store.updatePre(this));
                check();
            } else if (id == 4 && info != null) openUrl(info.htmlUrl);
            else if (id == 5 && info != null) {
                Store.setSkippedVersion(this, info.tag);
                Toast.makeText(this, getString(R.string.upd_skipped, info.tag), Toast.LENGTH_SHORT).show();
            } else if (id == 6) download();
            else if (id == 98) Store.setIntPref(this, "semo_link", Store.intPref(this, "semo_link", 1) == 1 ? 0 : 1);
            else if (id >= 100 && id - 100 < sibs.size()) Semo.open(this, sibs.get(id - 100).pkg);
            else return false;
            return true;
        });
        pm.show();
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
