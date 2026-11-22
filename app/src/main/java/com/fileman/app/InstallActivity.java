package com.fileman.app;

import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageInstaller;
import android.graphics.Outline;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.core.content.ContextCompat;
import androidx.core.content.IntentCompat;

import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The install screen (beta 2): opens for any APK / APKS / XAPK / APKM handed over by another app (or by the file
 * manager). Shows the app, what the install will do (new / update / reinstall), checks it against this device
 * before starting (Android version, CPU, space, downgrade, signature), lists size / packages / permissions /
 * signature / file fingerprint, installs through a PackageInstaller session, copies OBB data and reports the
 * result in plain words.
 */
public class InstallActivity extends BaseActivity {
    private static final int S_LOADING = 0, S_READY = 1, S_INSTALLING = 2, S_DONE = 3, S_FAILED = 4, S_INVALID = 5, S_RISK = 6, S_BLOCKED = 7;

    private final ExecutorService io = Bg.single("fm-bg");
    private final Handler ui = new Handler(Looper.getMainLooper());
    private volatile boolean destroyed = false;
    private boolean resumed = false;

    private ImageView icon;
    private TextView name, pkgView, version, chip, message, progressText;
    private ProgressBar spin, progress;
    private Button primary, secondary;
    private LinearLayout details, alerts;
    private ImageView infoBtn;
    private android.app.Dialog sheet;

    private int state = S_LOADING;
    private PkgInstaller.Info info;
    private Uri dataUri;
    private boolean returnResult;
    private boolean resultOk;
    private boolean installStarted;
    private boolean uninstallRequested;
    private int stageRes = R.string.pk_installing_plain;
    private String loadError;
    private String lastTech = "";
    private String obbNote;
    private boolean obbWarn;
    private boolean noConvert;
    private SecurityScan.Result riskResult;
    private Runnable riskTick;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_install);
        setupSheet();
        icon = findViewById(R.id.appIcon);
        name = findViewById(R.id.appName);
        pkgView = findViewById(R.id.appPkg);
        version = findViewById(R.id.appVersion);
        chip = findViewById(R.id.chip);
        message = findViewById(R.id.message);
        progressText = findViewById(R.id.progressText);
        spin = findViewById(R.id.spin);
        progress = findViewById(R.id.progress);
        primary = findViewById(R.id.primary);
        secondary = findViewById(R.id.secondary);
        alerts = findViewById(R.id.alerts);
        details = new LinearLayout(this);
        details.setOrientation(LinearLayout.VERTICAL);
        infoBtn = findViewById(R.id.btnInfo);
        infoBtn.setOnClickListener(v -> openSheet());
        Ui.tint(this, spin);
        Ui.tint(this, progress);
        Ui.press(this, primary);
        Ui.press(this, secondary);
        Ui.autoGroup(this, details);
        TextView beta = findViewById(R.id.betaPill);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(Ui.dp(this, 12));
        bg.setColor(Ui.color(this, R.color.accent_soft));
        beta.setBackground(bg);
        beta.setTextColor(Ui.color(this, R.color.accent_text));

        final float r = Ui.dp(this, 22);
        icon.setClipToOutline(true);
        icon.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View v, Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), r);
            }
        });

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (state == S_INSTALLING && installStarted) {   // the system is working: tuck the sheet away, keep the result
                    hideWhileInstalling();
                    return;
                }
                if (state == S_RISK || state == S_BLOCKED) {
                    setState(S_READY);   // the warning lives inside the sheet: back returns to the package
                    return;
                }
                finishWithResult();
            }
        });

        ContextCompat.registerReceiver(this, rx, new IntentFilter(PkgInstaller.action(this)),
                ContextCompat.RECEIVER_NOT_EXPORTED);

        Intent in = getIntent();
        returnResult = in != null && in.getBooleanExtra(Intent.EXTRA_RETURN_RESULT, false);
        dataUri = in == null ? null : in.getData();
        if (dataUri == null) {
            showInvalid();
            return;
        }
        load(dataUri);
    }

    private View panel, scrim, grabBox;
    private MaxHeightScrollView sheetScroll;
    private boolean closing = false;

    @Override
    protected boolean constrainContent() {
        return false;
    }

    @Override
    protected boolean glassScreen() {
        return false;
    }

    private boolean canClose() {
        return !closing;
    }

    private boolean hidden = false;
    private int insetBottom = 0;
    private int lastNotePct = -2;

    /** Swipe down / tap outside: while installing the sheet only hides and a progress notification stays; otherwise it closes. */
    private void dismissSheet() {
        if (state == S_INSTALLING && installStarted) hideWhileInstalling();
        else finishWithResult();
    }

    private void hideWhileInstalling() {
        if (hidden || closing || panel == null) return;
        hidden = true;
        lastNotePct = -2;
        progressNote(progress.isIndeterminate() ? -1 : progress.getProgress());
        scrim.animate().alpha(0f).setDuration(200).start();
        panel.animate().translationY(panel.getHeight() + Ui.dp(this, 60)).setDuration(220)
                .setInterpolator(new android.view.animation.AccelerateInterpolator(1.6f))
                .withEndAction(() -> {
                    if (!isDestroyed() && hidden) moveTaskToBack(true);
                }).start();
    }

    private void showAgain() {
        if (!hidden || panel == null) return;
        hidden = false;
        Notifs.clearProgress(this);
        panel.animate().translationY(0f).setDuration(260)
                .setInterpolator(new android.view.animation.DecelerateInterpolator(2f)).start();
        scrim.animate().alpha(0.5f).setDuration(220).start();
    }

    private void setProg(long done, long total) {
        int pct = (int) Math.min(100, done * 100 / Math.max(1, total));
        progress.setProgress(pct);
        progressNote(pct);
    }

    /** Ongoing notification with the install progress, only while the sheet is out of sight. */
    private void progressNote(int pct) {
        if (destroyed || !(hidden || !resumed) || pct == lastNotePct) return;
        lastNotePct = pct;
        PkgInstaller.Info in = info;
        String app = in == null ? "" : (in.label.isEmpty() ? in.pkg : in.label);
        String text = pct < 0 ? getString(R.string.pk_waiting)
                : (stageRes != 0 ? getString(stageRes) + " " + pct + "%" : pct + "%");
        Notifs.progress(this, app.isEmpty() ? getString(R.string.pk_title) : app, text, pct);
    }

    private void fitSheet() {
        if (sheetScroll == null) return;
        int h = getResources().getDisplayMetrics().heightPixels;
        int max = Math.max(Ui.dp(this, 120), Math.min((int) (h * 0.5f), h - Ui.dp(this, 250)));
        sheetScroll.setMaxHeight(max);
        android.widget.FrameLayout.LayoutParams lp = (android.widget.FrameLayout.LayoutParams) panel.getLayoutParams();
        // floats above the screen edges like the other sheets: a margin on the sides and the bottom
        int w = Math.min(getResources().getDisplayMetrics().widthPixels - Ui.dp(this, 20), Ui.dp(this, 520));
        int bm = insetBottom + Ui.dp(this, 10);
        if (lp.width != w || lp.bottomMargin != bm) {
            lp.width = w;
            lp.bottomMargin = bm;
            panel.setLayoutParams(lp);
        }
    }

    @Override
    protected void onLayoutChanged() {
        fitSheet();
    }

    private void setupSheet() {
        panel = findViewById(R.id.sheet);
        scrim = findViewById(R.id.scrim);
        grabBox = findViewById(R.id.grabBox);
        sheetScroll = findViewById(R.id.sheetScroll);
        GradientDrawable gr = new GradientDrawable();
        gr.setColor(Ui.color(this, R.color.text_hint));
        gr.setCornerRadius(Ui.dp(this, 2));
        findViewById(R.id.grabber).setBackground(gr);
        panel.setTranslationY(getResources().getDisplayMetrics().heightPixels);

        View content = findViewById(android.R.id.content);
        content.setTag(R.id.tag_insets, Boolean.TRUE);
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(content, (v, insets) -> {
            androidx.core.graphics.Insets b = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars()
                    | androidx.core.view.WindowInsetsCompat.Type.displayCutout()
                    | androidx.core.view.WindowInsetsCompat.Type.ime());
            insetBottom = b.bottom;
            fitSheet();
            return androidx.core.view.WindowInsetsCompat.CONSUMED;
        });
        fitSheet();

        scrim.setOnClickListener(v -> {
            if (canClose()) dismissSheet();
        });

        final float[] down = new float[1];
        final android.view.VelocityTracker[] vt = new android.view.VelocityTracker[1];
        final View.OnTouchListener drag = (v, e) -> {
            switch (e.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN:
                    down[0] = e.getRawY();
                    vt[0] = android.view.VelocityTracker.obtain();
                    vt[0].addMovement(e);
                    return true;
                case android.view.MotionEvent.ACTION_MOVE: {
                    if (vt[0] != null) vt[0].addMovement(e);
                    float dy = Math.max(0f, e.getRawY() - down[0]);
                    panel.setTranslationY(dy);
                    scrim.setAlpha(0.5f * (1f - Math.min(1f, dy / Math.max(1f, panel.getHeight()))));
                    return true;
                }
                case android.view.MotionEvent.ACTION_UP:
                case android.view.MotionEvent.ACTION_CANCEL: {
                    float vy = 0f;
                    if (vt[0] != null) {
                        vt[0].addMovement(e);
                        vt[0].computeCurrentVelocity(1000);
                        vy = vt[0].getYVelocity();
                        vt[0].recycle();
                        vt[0] = null;
                    }
                    boolean close = canClose() && e.getActionMasked() == android.view.MotionEvent.ACTION_UP
                            && (panel.getTranslationY() > Ui.dp(this, 110) || vy > 1400f);
                    if (close) {
                        dismissSheet();
                    } else {
                        panel.animate().translationY(0f).setDuration(220)
                                .setInterpolator(new android.view.animation.DecelerateInterpolator(2f)).start();
                        scrim.animate().alpha(0.5f).setDuration(220).start();
                    }
                    return true;
                }
                default:
                    return false;
            }
        };
        grabBox.setOnTouchListener(drag);
        findViewById(R.id.sheetHead).setOnTouchListener(drag);

        panel.post(() -> {
            panel.setTranslationY(panel.getHeight());
            panel.animate().translationY(0f).setDuration(380)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator(2.4f)).start();
            scrim.animate().alpha(0.5f).setDuration(300).start();
        });
    }

    @Override
    public void finish() {
        if (closing || panel == null || !panel.isLaidOut() || isDestroyed()) {
            super.finish();
            return;
        }
        closing = true;
        scrim.animate().alpha(0f).setDuration(240).start();
        panel.animate().translationY(panel.getHeight() + insetBottom + Ui.dp(this, 50)).setDuration(260)
                .setInterpolator(new android.view.animation.AccelerateInterpolator(1.6f))
                .withEndAction(() -> InstallActivity.super.finish()).start();
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        showAgain();
        if (uninstallRequested && dataUri != null) {
            // came back from the uninstall dialog: look at the package again, the installed copy may be gone
            uninstallRequested = false;
            load(dataUri);
        } else if (state == S_READY && info != null) {
            renderReady();   // the "install unknown apps" permission may have just been granted
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        resumed = false;
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        destroyed = true;
        Notifs.clearProgress(this);
        try {
            unregisterReceiver(rx);
        } catch (Exception ignored) {
        }
        ui.removeCallbacksAndMessages(null);
        io.shutdownNow();
        if (isFinishing()) cleanCache();
    }

    private void finishWithResult() {
        if (returnResult) setResult(resultOk ? RESULT_OK : RESULT_CANCELED);
        finish();
    }

    private void cleanCache() {
        File dir = new File(getCacheDir(), "inst");
        File[] kids = dir.listFiles();
        if (kids != null) for (File k : kids) {
            //noinspection ResultOfMethodCallIgnored
            k.delete();
        }
    }

    // ------------------------------------------------------------------ loading

    private void load(final Uri data) {
        loadError = null;
        setState(S_LOADING);
        io.execute(() -> {
            PkgInstaller.Info in = null;
            String err = null;
            try {
                File f = PkgInstaller.fromUri(this, data);
                in = PkgInstaller.inspect(this, f);
                if ("file".equals(data.getScheme())) in.original = f;
                if (!noConvert) {
                    in = ApkConverter.auto(this, in, res -> ui.post(() -> {
                        if (!destroyed && state == S_LOADING) name.setText(res);
                    }));
                }
            } catch (PkgInstaller.NoSpace e) {
                err = getString(R.string.pk_fail_storage);
            } catch (Throwable ignored) {
            }
            final PkgInstaller.Info fin = in;
            final String ferr = err;
            ui.post(() -> {
                if (destroyed) return;
                if (fin == null) {
                    loadError = ferr;
                    showInvalid();
                } else {
                    info = fin;
                    setState(S_READY);
                }
            });
        });
    }

    private void showInvalid() {
        icon.setImageResource(R.drawable.ic_package);
        icon.setImageTintList(android.content.res.ColorStateList.valueOf(Ui.color(this, R.color.bad)));
        name.setText(R.string.in_invalid_title);
        setState(S_INVALID);
    }

    // ------------------------------------------------------------------ small view helpers

    private void setState(int s) {
        state = s;
        render();
    }

    private void pill(String text, int colorRes) {
        if (text == null) {
            chip.setVisibility(View.GONE);
            return;
        }
        int c = Ui.color(this, colorRes);
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(Ui.dp(this, 12));
        g.setColor((c & 0x00FFFFFF) | 0x26000000);
        chip.setBackground(g);
        chip.setTextColor(c);
        chip.setText(text);
        chip.setVisibility(View.VISIBLE);
    }

    private void note(String text) {
        message.setText(text);
        message.setVisibility(text == null || text.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private void buttons(String p, View.OnClickListener pc, String s, View.OnClickListener sc) {
        primary.setVisibility(p == null ? View.GONE : View.VISIBLE);
        primary.setText(p);
        primary.setOnClickListener(pc);
        primary.setEnabled(true);
        secondary.setVisibility(s == null ? View.GONE : View.VISIBLE);
        secondary.setEnabled(true);
        secondary.setAlpha(1f);
        secondary.setText(s);
        secondary.setOnClickListener(sc);
    }

    private View row(int iconRes, String title, String sub, View.OnClickListener click) {
        return Ui.rowView(this, details, new Row(iconRes, false, title, sub, false, click != null), click);
    }

    private void copy(String text) {
        if (text == null || text.isEmpty()) return;
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("fileman", text));
            Toast.makeText(this, R.string.copied, Toast.LENGTH_SHORT).show();
        } catch (Throwable ignored) {
        }
    }

    private void showInfo() {
        PkgInstaller.Info in = info;
        if (in == null) return;
        Drawable d = in.icon;
        icon.setImageTintList(null);
        if (d != null) icon.setImageDrawable(d);
        else icon.setImageResource(R.drawable.ic_package);
        name.setText(in.label.isEmpty() ? in.pkg : in.label);
        pkgView.setText(in.pkg);
        pkgView.setVisibility(in.pkg.isEmpty() ? View.GONE : View.VISIBLE);
        String v = in.versionName.isEmpty() ? String.valueOf(in.versionCode) : in.versionName;
        if (in.installed && in.sameCert && in.versionCode > in.installedCode) {
            String from = in.installedName.isEmpty() ? String.valueOf(in.installedCode) : in.installedName;
            version.setText(from + " → " + v + " · " + Fmt.size(in.size));
        } else {
            version.setText(v + " · " + Fmt.size(in.size));
        }
    }

    // ------------------------------------------------------------------ states

    private void render() {
        spin.setVisibility(state == S_LOADING ? View.VISIBLE : View.GONE);
        progress.setVisibility(state == S_INSTALLING ? View.VISIBLE : View.GONE);
        progressText.setVisibility(state == S_INSTALLING ? View.VISIBLE : View.GONE);
        alerts.removeAllViews();
        if (riskTick != null) {
            ui.removeCallbacks(riskTick);
            riskTick = null;
        }
        infoBtn.setVisibility(state == S_READY ? View.VISIBLE : View.GONE);
        if (state != S_READY) {
            details.removeAllViews();
            if (sheet != null) sheet.dismiss();
        }
        switch (state) {
            case S_LOADING:
                icon.setImageDrawable(null);
                name.setText(R.string.pk_inspecting);
                pkgView.setVisibility(View.GONE);
                version.setText("");
                pill(null, 0);
                note(null);
                buttons(null, null, null, null);
                break;
            case S_READY:
                renderReady();
                break;
            case S_INSTALLING:
                showInfo();
                pill(null, 0);
                note(getString(stageRes));
                buttons(null, null, null, null);
                break;
            case S_DONE:
                showInfo();
                pill(getString(R.string.in_installed), R.color.ok);
                note(getString(R.string.pk_ok_msg, info != null ? name.getText().toString() : ""));
                if (obbNote != null) {
                    alerts.addView(Ui.noteCard(this, obbNote, obbWarn ? R.color.warn : R.color.info));
                }
                final boolean canOpen = info != null && getPackageManager().getLaunchIntentForPackage(info.pkg) != null;
                buttons(canOpen ? getString(R.string.pk_open_app) : getString(R.string.in_done),
                        v -> {
                            if (canOpen) {
                                Intent li = getPackageManager().getLaunchIntentForPackage(info.pkg);
                                if (li != null) startActivity(li);
                            }
                            finishWithResult();
                        },
                        canOpen ? getString(R.string.in_done) : null, v -> finishWithResult());
                break;
            case S_FAILED:
                showInfo();
                pill(getString(R.string.pk_fail_title), R.color.bad);
                if (!lastTech.isEmpty()) {
                    alerts.addView(Ui.body(this, getString(R.string.pk_fail_code, lastTech), 12, R.color.text_hint));
                }
                final boolean offerAll = info != null && info.bundle && info.smart;
                final boolean offerNative = info != null && info.converted;
                View.OnClickListener second;
                if (offerNative) {
                    second = v -> {
                        noConvert = true;
                        if (dataUri != null) load(dataUri);
                    };
                } else if (offerAll) {
                    second = v -> {
                        PkgInstaller.applySelection(this, info, false);
                        startInstall();
                    };
                } else {
                    second = v -> finishWithResult();
                }
                buttons(getString(R.string.in_retry), v -> startInstall(),
                        offerNative ? getString(R.string.cv_retry_native)
                                : offerAll ? getString(R.string.pk_retry_all) : getString(R.string.in_close), second);
                break;
            case S_RISK:
                renderRisk(false);
                break;
            case S_BLOCKED:
                renderRisk(true);
                break;
            default:   // S_INVALID
                pkgView.setVisibility(View.GONE);
                version.setText("");
                pill(null, 0);
                note(loadError != null ? loadError : getString(R.string.pk_invalid));
                buttons(getString(R.string.in_close), v -> finishWithResult(), null, null);
                break;
        }
    }

    /** High-risk / blocked warning, drawn inside the install sheet itself instead of a separate dialog. */
    private void renderRisk(final boolean blocked) {
        final SecurityScan.Result sr = riskResult;
        if (info == null || sr == null) {
            setState(S_READY);
            return;
        }
        showInfo();
        pill(getString(blocked ? R.string.sec_blocked_t : R.string.sec_level_high), R.color.bad);
        note(getString(blocked ? R.string.sec_blocked_m : R.string.sec_high_msg2));
        int shown = 0;
        for (SecurityScan.Finding f : sr.findings) {
            if (f.level < 2) continue;
            if (shown++ >= 3) break;
            String t = f.arg > 0 ? getString(f.titleRes, f.arg) : getString(f.titleRes);
            alerts.addView(Ui.noteCard(this, t + "\n" + getString(f.bodyRes), R.color.bad));
        }
        if (blocked) {
            buttons(getString(R.string.sec_back), v -> setState(S_READY), null, null);
            return;
        }
        final String label = getString(R.string.sec_install_anyway);
        final int[] left = {SecurityScan.HIGH_RISK_WAIT_S};
        buttons(getString(R.string.sec_back), v -> setState(S_READY),
                label + " (" + left[0] + ")", v -> AuthGate.require(this, () -> {
                    if (info != null) PkgInstaller.remember(this, info);
                    doInstall();
                }));
        secondary.setEnabled(false);
        secondary.setAlpha(0.5f);
        riskTick = new Runnable() {
            @Override
            public void run() {
                if (destroyed || state != S_RISK) return;
                left[0]--;
                if (left[0] <= 0) {
                    secondary.setText(label);
                    secondary.setAlpha(1f);
                    secondary.setEnabled(true);
                } else {
                    secondary.setText(label + " (" + left[0] + ")");
                    ui.postDelayed(this, 1000);
                }
            }
        };
        ui.postDelayed(riskTick, 1000);
    }

    private void renderReady() {
        final PkgInstaller.Info in = info;
        if (in == null) return;
        showInfo();
        details.removeAllViews();
        alerts.removeAllViews();

        final List<PkgInstaller.Issue> issues = PkgInstaller.preflight(this, in);
        boolean blocked = false;
        for (PkgInstaller.Issue is : issues) if (is.blocking) blocked = true;
        final boolean mustUninstall = in.installed && (!in.sameCert || in.versionCode < in.installedCode);

        String chipText;
        int color;
        if (blocked && !mustUninstall) {
            chipText = getString(R.string.pk_chip_blocked);
            color = R.color.bad;
        } else if (!in.installed) {
            chipText = getString(R.string.in_chip_new);
            color = R.color.info;
        } else if (!in.sameCert) {
            chipText = getString(R.string.in_chip_cert);
            color = R.color.bad;
        } else if (in.versionCode > in.installedCode) {
            chipText = getString(R.string.in_chip_update);
            color = R.color.ok;
        } else if (in.versionCode == in.installedCode) {
            chipText = getString(R.string.in_chip_same);
            color = R.color.warn;
        } else {
            chipText = getString(R.string.in_chip_older);
            color = R.color.bad;
        }
        pill(chipText, color);
        note(null);

        buildDetails(in, issues);

        if (!Perms.canInstall(this)) {
            note(getString(R.string.in_need_allow));
            buttons(getString(R.string.perm_open_settings), v -> Perms.requestInstall(this),
                    getString(R.string.cancel), v -> finishWithResult());
            return;
        }
        if (mustUninstall) {
            buttons(getString(R.string.pk_uninstall_first), v -> {
                uninstallRequested = true;
                try {
                    startActivity(new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + in.pkg)));
                } catch (Exception e) {
                    uninstallRequested = false;
                }
            }, getString(R.string.in_close), v -> finishWithResult());
        } else if (blocked) {
            buttons(getString(R.string.in_close), v -> finishWithResult(), null, null);
        } else {
            buttons(getString(in.installed ? R.string.in_update : R.string.pk_install), v -> startInstall(),
                    getString(R.string.cancel), v -> finishWithResult());
        }
    }

    private void buildDetails(final PkgInstaller.Info in, List<PkgInstaller.Issue> issues) {
        for (PkgInstaller.Issue is : issues) {
            int c = is.level == PkgInstaller.LV_ERROR ? R.color.bad
                    : is.level == PkgInstaller.LV_WARN ? R.color.warn : R.color.info;
            (is.level == PkgInstaller.LV_ERROR ? alerts : details).addView(Ui.noteCard(this, is.text, c));
        }

        if (in.converted && in.convertedFile != null) {
            alerts.addView(Ui.noteCard(this, getString(R.string.cv_auto_done, in.convertedFile.getAbsolutePath()), R.color.ok));
        } else if (!in.convertNote.isEmpty()) {
            alerts.addView(Ui.noteCard(this, in.convertNote, R.color.info));
        }

        // ---- options
        boolean canSmart = in.bundle && in.allEntries.size() >= 3;
        boolean canDelete = in.original != null;
        if (true) {
            details.addView(Ui.sectionTitle(this, getString(R.string.pk_opt_section)));
            Ui.Toggle tv = Ui.toggle(this, details, R.string.pk_opt_verify, R.string.pk_opt_verify_sub,
                    Store.instBool(this, "verify", true));
        tv.withIcon(R.drawable.ic_shield);
            tv.onChange((b, on) -> Store.setInstBool(this, "verify", on));
            details.addView(tv.view);
            Ui.Toggle td = Ui.toggle(this, details, R.string.pk_opt_deep, R.string.pk_opt_deep_sub,
                    Store.instBool(this, "deep", true));
            td.withIcon(R.drawable.ic_shield);
            td.onChange((b, on) -> Store.setInstBool(this, "deep", on));
            details.addView(td.view);
            if (in.bundle || in.converted) {
                Ui.Toggle ta = Ui.toggle(this, details, R.string.cv_opt_auto, R.string.cv_opt_auto_sub,
                        Store.instBool(this, "auto_convert", true));
                ta.withIcon(R.drawable.ic_archive);
                ta.onChange((b, on) -> {
                    Store.setInstBool(this, "auto_convert", on);
                    if (dataUri != null) load(dataUri);
                });
                details.addView(ta.view);
            }
            if (canSmart) {
                Ui.Toggle t = Ui.toggle(this, details, R.string.pk_opt_smart, R.string.pk_opt_smart_sub,
                        Store.instBool(this, "smart", true));
                t.withIcon(R.drawable.ic_package);
                t.onChange((b, on) -> {
                    Store.setInstBool(this, "smart", on);
                    PkgInstaller.applySelection(this, in, on);
                    ui.post(this::renderReady);
                });
                details.addView(t.view);
            }
            if (canDelete) {
                Ui.Toggle t = Ui.toggle(this, details, R.string.pk_opt_delete, R.string.pk_opt_delete_sub,
                        Store.instBool(this, "delete_after", false));
                t.withIcon(R.drawable.ic_delete);
                t.onChange((b, on) -> Store.setInstBool(this, "delete_after", on));
                details.addView(t.view);
            }
        }

        addSecurity(in);

        // ---- facts
        details.addView(Ui.sectionTitle(this, getString(R.string.pk_details)));
        if (in.installed) {
            String iv = (in.installedName.isEmpty() ? "" : in.installedName + " ") + "(" + in.installedCode + ")";
            details.addView(row(R.drawable.ic_clock, getString(R.string.pk_d_installed), iv, null));
        }
        String sizeSub = Fmt.size(in.size);
        if (in.bundle) sizeSub += " · " + getString(R.string.pk_d_splits_sub2, in.entries.size(), in.allEntries.size());
        details.addView(row(R.drawable.ic_drive, getString(R.string.pk_d_size), sizeSub, null));
        details.addView(row(R.drawable.ic_info, getString(R.string.pk_d_sdk),
                getString(R.string.pk_d_sdk_sub, in.minSdk, in.targetSdk), null));
        String abi;
        if (in.abis.isEmpty()) {
            abi = getString(R.string.pk_d_abi_none);
        } else {
            StringBuilder sb = new StringBuilder();
            for (String a : in.abis) {
                if (sb.length() > 0) sb.append(", ");
                sb.append(a);
            }
            abi = sb.toString();
        }
        details.addView(row(R.drawable.ic_code, getString(R.string.pk_d_abi), abi, null));

        int sens = PkgInstaller.sensitiveCount(this, in);
        String permSub = in.perms.isEmpty() ? getString(R.string.pk_perms_none)
                : sens > 0 ? getString(R.string.pk_perms_sens, sens) : getString(R.string.pk_perms_plain);
        details.addView(row(R.drawable.ic_shield, getString(R.string.pk_perms, in.perms.size()), permSub,
                in.perms.isEmpty() ? null : v -> showPerms(in)));

        final String cert = in.certs.isEmpty() ? "" : in.certs.iterator().next();
        details.addView(row(R.drawable.ic_lock, getString(R.string.pk_d_cert), in.certShort(),
                cert.isEmpty() ? null : v -> copy(cert)));

        String hashSub = in.fileSha.isEmpty() ? getString(R.string.pk_d_filehash_tap) : in.fileSha.substring(0, 32);
        if (!in.fileSha.isEmpty()) {
            int hv = PkgInstaller.hashVsClipboard(this, in.fileSha);
            if (hv == 1) hashSub += " · " + getString(R.string.pk_hash_match);
            else if (hv == -1) hashSub += " · " + getString(R.string.pk_hash_differs);
        }
        details.addView(row(R.drawable.ic_copy, getString(R.string.pk_d_filehash), hashSub, v -> {
            if (!in.fileSha.isEmpty()) {
                copy(in.fileSha);
                return;
            }
            Toast.makeText(this, R.string.pk_d_calc, Toast.LENGTH_SHORT).show();
            io.execute(() -> {
                try {
                    final String h = PkgInstaller.fileSha256(in.source, null);
                    ui.post(() -> {
                        if (destroyed) return;
                        in.fileSha = h;
                        if (state == S_READY) renderReady();
                    });
                } catch (Throwable ignored) {
                }
            });
        }));
        Ui.group(this, details);
    }

    // ------------------------------------------------------------------ options sheet

    /** Opens every install option and detail in one styled bottom sheet (the info icon in the header). */
    private void openSheet() {
        if (state != S_READY || destroyed || (sheet != null && sheet.isShowing())) return;
        final android.app.Dialog d = new android.app.Dialog(this);
        d.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(Ui.dp(this, 10), 0, Ui.dp(this, 10), Ui.dp(this, 10));

        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable pg = new GradientDrawable();
        pg.setCornerRadius(Ui.dp(this, 26));
        pg.setColor(Blur.surface(this, Ui.color(this, R.color.bg_group), 0xE6));
        panel.setBackground(pg);
        panel.setClipToOutline(true);

        LinearLayout grab = new LinearLayout(this);
        grab.setOrientation(LinearLayout.VERTICAL);
        grab.setGravity(android.view.Gravity.CENTER_HORIZONTAL);
        View handle = new View(this);
        GradientDrawable hg = new GradientDrawable();
        hg.setCornerRadius(Ui.dp(this, 2));
        hg.setColor(Ui.color(this, R.color.text_hint));
        handle.setBackground(hg);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(Ui.dp(this, 30), Ui.dp(this, 4));
        hp.topMargin = Ui.dp(this, 10);
        hp.bottomMargin = Ui.dp(this, 6);
        grab.addView(handle, hp);

        TextView title = new TextView(this);
        title.setText(R.string.pk_info_sheet);
        title.setTextSize(19);
        title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        title.setTextColor(Ui.color(this, R.color.text_primary));
        title.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        title.setGravity(android.view.Gravity.START);
        title.setPaddingRelative(Ui.dp(this, 24), Ui.dp(this, 6), Ui.dp(this, 24), Ui.dp(this, 8));
        grab.addView(title, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        panel.addView(grab, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        final int maxH = Math.round(getResources().getDisplayMetrics().heightPixels * 0.72f);
        final ScrollView sv = new ScrollView(this) {
            @Override
            protected void onMeasure(int w, int h) {
                super.onMeasure(w, View.MeasureSpec.makeMeasureSpec(maxH, View.MeasureSpec.AT_MOST));
            }
        };
        sv.setVerticalScrollBarEnabled(false);
        sv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        if (details.getParent() instanceof ViewGroup) ((ViewGroup) details.getParent()).removeView(details);
        sv.addView(details, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        panel.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        View pad = new View(this);
        panel.addView(pad, new LinearLayout.LayoutParams(1, Ui.dp(this, 12)));

        root.addView(panel, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        d.setContentView(root);
        d.setCanceledOnTouchOutside(true);
        d.setOnDismissListener(x -> {
            sv.removeAllViews();
            if (sheet == d) sheet = null;
        });
        android.view.Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));
            w.setGravity(android.view.Gravity.BOTTOM | android.view.Gravity.CENTER_HORIZONTAL);
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setWindowAnimations(R.style.SheetAnim);
            w.setDimAmount(Blur.dim(this, 0.5f));
            Blur.dialogWindow(w, this, true);
        }
        sheet = d;
        d.show();
    }

    // ------------------------------------------------------------------ security (beta 5)

    private void addSecurity(final PkgInstaller.Info in) {
        final SecurityScan.Result sr = SecurityScan.scan(this, in);
        details.addView(Ui.sectionTitle(this, getString(R.string.sec_title)));
        int lvl = sr.level == SecurityScan.HIGH ? R.string.sec_level_high
                : sr.level == SecurityScan.CAUTION ? R.string.sec_level_caution : R.string.sec_level_safe;
        String sub = sr.findings.isEmpty() ? getString(R.string.sec_summary_none)
                : getString(R.string.sec_summary_n, sr.findings.size());
        details.addView(row(R.drawable.ic_shield, getString(lvl), sub, v -> showSecurity(sr)));

        final String cert = in.certs.isEmpty() ? "" : in.certs.iterator().next();
        if (!cert.isEmpty()) {
            final boolean trusted = Store.trustedCerts(this).contains(cert);
            details.addView(row(R.drawable.ic_lock, getString(trusted ? R.string.sec_untrust : R.string.sec_trust),
                    getString(trusted ? R.string.sec_trusted_now : R.string.sec_trust_sub), v -> {
                        Store.setTrusted(this, cert, !trusted);
                        Toast.makeText(this, trusted ? R.string.sec_untrusted : R.string.sec_trusted_toast,
                                Toast.LENGTH_SHORT).show();
                        renderReady();
                    }));
        }
        final boolean blocked = Store.blockedPkgs(this).contains(in.pkg);
        details.addView(row(R.drawable.ic_cancel, getString(blocked ? R.string.sec_unblock : R.string.sec_block),
                getString(R.string.sec_block_sub), v -> {
                    Store.setBlocked(this, in.pkg, !blocked);
                    Toast.makeText(this, blocked ? R.string.sec_unblocked : R.string.sec_blocked_toast,
                            Toast.LENGTH_SHORT).show();
                    renderReady();
                }));
        details.addView(row(R.drawable.ic_copy, getString(R.string.sec_verify), getString(R.string.sec_verify_sub),
                v -> verifyHash(in)));
    }

    private void showSecurity(SecurityScan.Result sr) {
        StringBuilder sb = new StringBuilder();
        if (sr.layers > 0) sb.append(getString(R.string.sec_layers, sr.layers)).append("\n\n");
        if (sr.findings.isEmpty()) sb.append(getString(R.string.sec_summary_none));
        for (SecurityScan.Finding f : sr.findings) {
            if (sb.length() > 0) sb.append("\n\n");
            String mark = f.level == 2 ? "⛔  " : f.level == 1 ? "⚠  " : "✓  ";
            sb.append(mark).append(f.arg > 0 ? getString(f.titleRes, f.arg) : getString(f.titleRes))
                    .append("\n").append(getString(f.bodyRes));
            if (f.detail != null && !f.detail.isEmpty()) sb.append("\n").append(f.detail);
        }
        new Dlg(this).setTitle(getString(R.string.sec_details_title)).setMessage(sb.toString())
                .setPositiveButton(android.R.string.ok, null).show();
    }

    private static String normHash(String s) {
        return s == null ? "" : s.replaceAll("[^0-9a-fA-F]", "").toLowerCase(java.util.Locale.ROOT);
    }

    /** Compares the file's SHA-256 with the one the developer published. */
    private void verifyHash(final PkgInstaller.Info in) {
        final android.widget.EditText ed = new android.widget.EditText(this);
        ed.setHint(R.string.sec_verify_hint);
        ed.setBackgroundResource(R.drawable.bg_input);
        ed.setTypeface(android.graphics.Typeface.MONOSPACE);
        ed.setTextSize(13);
        ed.setTextColor(Ui.color(this, R.color.text_primary));
        ed.setHintTextColor(Ui.color(this, R.color.text_hint));
        ed.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 12));
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null && cm.hasPrimaryClip() && cm.getPrimaryClip() != null && cm.getPrimaryClip().getItemCount() > 0) {
                CharSequence t = cm.getPrimaryClip().getItemAt(0).getText();
                if (t != null && normHash(t.toString()).length() == 64) ed.setText(t.toString().trim());
            }
        } catch (Throwable ignored) {
        }
        android.widget.FrameLayout box = new android.widget.FrameLayout(this);
        box.setPadding(Ui.dp(this, 24), Ui.dp(this, 8), Ui.dp(this, 24), Ui.dp(this, 14));
        box.addView(ed);
        new Dlg(this).setTitle(getString(R.string.sec_verify_title)).setView(box)
                .setPositiveButton(R.string.sec_verify_btn, (d, w) -> {
                    final String want = normHash(ed.getText().toString());
                    if (want.length() < 32) {
                        Toast.makeText(this, R.string.sec_verify_hint, Toast.LENGTH_SHORT).show();
                        return;
                    }
                    Toast.makeText(this, R.string.pk_d_calc, Toast.LENGTH_SHORT).show();
                    io.execute(() -> {
                        String h = in.fileSha;
                        try {
                            if (h.isEmpty()) h = PkgInstaller.fileSha256(in.source, null);
                        } catch (Throwable e) {
                            h = "";
                        }
                        final String hash = h;
                        ui.post(() -> {
                            if (destroyed) return;
                            if (!hash.isEmpty()) in.fileSha = hash;
                            boolean ok = !hash.isEmpty() && (hash.equals(want) || (want.length() >= 32 && hash.startsWith(want)));
                            Dlg.result(this, ok, getString(ok ? R.string.sec_verify_ok_t : R.string.sec_verify_bad_t),
                                    getString(ok ? R.string.sec_verify_ok_m : R.string.sec_verify_bad_m));
                        });
                    });
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void showPerms(PkgInstaller.Info in) {
        int n = Math.min(in.perms.size(), 120);
        String[] items = new String[n];
        for (int i = 0; i < n; i++) {
            String p = in.perms.get(i);
            String shortName = p.startsWith("android.permission.") ? p.substring("android.permission.".length()) : p;
            items[i] = (PkgInstaller.sensitive(this, p) ? "⚠  " : "•  ") + shortName;
        }
        new Dlg(this).setTitle(getString(R.string.pk_perms, in.perms.size()))
                .setItems(items, (d, w) -> { })
                .show();
    }

    // ------------------------------------------------------------------ installing

    /** Safety gate in front of every install: block list, high-risk confirmation, then the optional lock. */
    private void startInstall() {
        final PkgInstaller.Info in = info;
        if (in == null) return;
        SecurityScan.Result sr = SecurityScan.scan(this, in);
        riskResult = sr;
        if (sr.blocked) {
            setState(S_BLOCKED);
            return;
        }
        boolean already = sr.level == SecurityScan.HIGH && PkgInstaller.approved(this, in);
        if (sr.level == SecurityScan.HIGH && Store.instBool(this, "warn_high", true) && !already) {
            setState(S_RISK);
        } else {
            AuthGate.require(this, this::doInstall);
        }
    }

    private void doInstall() {
        final PkgInstaller.Info in = info;
        if (in == null) return;
        installStarted = true;
        final boolean verify = Store.instBool(this, "verify", true);
        stageRes = verify ? R.string.pk_verifying : R.string.pk_installing_plain;
        progress.setProgress(0);
        progressText.setText("");
        setState(S_INSTALLING);
        io.execute(() -> {
            try {
                if (verify) {
                    PkgInstaller.verify(in, (done, total) -> ui.post(() -> {
                        if (destroyed || state != S_INSTALLING) return;
                        setProg(done, total);
                        progressText.setText(getString(R.string.pk_installing_size, Fmt.size(done), Fmt.size(total)));
                    }));
                    ui.post(() -> {
                        if (destroyed || state != S_INSTALLING) return;
                        stageRes = R.string.pk_installing_plain;
                        progress.setProgress(0);
                        progressText.setText("");
                        note(getString(stageRes));
                    });
                }
                if (Store.instBool(this, "awake", true)) {
                    ui.post(() -> getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON));
                }
                PkgInstaller.install(this, in, (done, total) -> ui.post(() -> {
                    if (destroyed || state != S_INSTALLING) return;
                    setProg(done, total);
                    progressText.setText(getString(R.string.pk_installing_size, Fmt.size(done), Fmt.size(total)));
                }));
                ui.post(() -> {
                    if (!destroyed && state == S_INSTALLING) {
                        progress.setProgress(100);
                        message.setText(R.string.pk_waiting);
                        message.setVisibility(View.VISIBLE);
                        progressNote(-1);
                    }
                });
            } catch (PkgInstaller.NoSpace e) {
                ui.post(() -> fail(getString(R.string.pk_fail_storage), "no space"));
            } catch (java.util.zip.ZipException e) {
                final String tech = String.valueOf(e.getMessage());
                ui.post(() -> fail(getString(R.string.pk_fail_corrupt), tech));
            } catch (IOException | RuntimeException e) {
                final String tech = String.valueOf(e.getMessage());
                ui.post(() -> fail(getString(R.string.pk_fail_invalid), tech));
            }
        });
    }

    private void fail(String msg, String tech) {
        if (destroyed) return;
        installStarted = false;
        lastTech = tech == null ? "" : tech;
        if (info != null) PkgInstaller.log(this, info, false, msg);
        setState(S_FAILED);
        note(msg);
        Notifs.clearProgress(this);
        if (!resumed) Notifs.installResult(this, getString(R.string.pk_fail_title), msg, false);
    }

    private void onSuccess() {
        installStarted = false;
        resultOk = true;
        if (info != null) PkgInstaller.log(this, info, true, "");
        if (destroyed) return;
        final PkgInstaller.Info in = info;
        if (in != null && in.bundle && !in.obbEntries.isEmpty()) {
            // the app is installed; now put its OBB data where it looks for it
            stageRes = R.string.pk_obb_copying;
            progress.setProgress(0);
            progressText.setText("");
            installStarted = true;
            setState(S_INSTALLING);
            io.execute(() -> {
                String result;
                boolean warn = false;
                try {
                    int n = PkgInstaller.copyObb(this, in, (done, total) -> ui.post(() -> {
                        if (destroyed || state != S_INSTALLING) return;
                        setProg(done, total);
                        progressText.setText(getString(R.string.pk_installing_size, Fmt.size(done), Fmt.size(total)));
                    }));
                    result = getString(R.string.pk_obb_done, n);
                } catch (Throwable e) {
                    result = getString(R.string.pk_obb_fail);
                    warn = true;
                }
                final String fres = result;
                final boolean fwarn = warn;
                ui.post(() -> {
                    if (destroyed) return;
                    installStarted = false;
                    obbNote = fres;
                    obbWarn = fwarn;
                    finishDone();
                });
            });
        } else {
            finishDone();
        }
    }

    private void finishDone() {
        final PkgInstaller.Info in = info;
        if (in != null && in.original != null && Store.instBool(this, "delete_after", false)) {
            try {
                File cache = getCacheDir();
                if (!in.original.getAbsolutePath().startsWith(cache.getAbsolutePath())) {
                    //noinspection ResultOfMethodCallIgnored
                    in.original.delete();
                }
            } catch (Throwable ignored) {
            }
        }
        setState(S_DONE);
        Notifs.clearProgress(this);
        if (!resumed) {
            Notifs.installResult(this, getString(R.string.pk_ok_title),
                    getString(R.string.pk_ok_msg, in != null ? (in.label.isEmpty() ? in.pkg : in.label) : ""), true);
        }
    }

    private final BroadcastReceiver rx = new BroadcastReceiver() {
        @Override
        public void onReceive(Context ctx, Intent i) {
            int st = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
            String msg = i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
            if (st == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                Intent confirm = IntentCompat.getParcelableExtra(i, Intent.EXTRA_INTENT, Intent.class);
                if (confirm != null) {
                    try {
                        startActivity(confirm);
                    } catch (Exception e) {
                        fail(getString(R.string.pk_fail_blocked), "blocked");
                    }
                }
            } else if (st == PackageInstaller.STATUS_SUCCESS) {
                onSuccess();
            } else if (st == PackageInstaller.STATUS_FAILURE_ABORTED) {
                // the person said no in the system dialog: go back to the ready screen, nothing to report
                installStarted = false;
                if (!destroyed) setState(S_READY);
            } else {
                int dv = PkgInstaller.devVerifyMessage(i);
                fail(dv != 0 ? getString(dv) : friendly(st, msg), st + (msg == null || msg.isEmpty() ? "" : ": " + msg));
            }
        }
    };

    private String friendly(int st, String msg) {
        int r = PkgInstaller.friendlyMessage(msg);
        if (r != 0) return getString(r);
        if (Build.VERSION.SDK_INT >= 34 && st == PackageInstaller.STATUS_FAILURE_TIMEOUT) {
            return getString(R.string.pk_fail_timeout);
        }
        switch (st) {
            case PackageInstaller.STATUS_FAILURE_BLOCKED:
                return getString(R.string.pk_fail_blocked);
            case PackageInstaller.STATUS_FAILURE_CONFLICT:
                return getString(R.string.pk_fail_conflict);
            case PackageInstaller.STATUS_FAILURE_INCOMPATIBLE:
                return getString(R.string.pk_fail_incompat);
            case PackageInstaller.STATUS_FAILURE_STORAGE:
                return getString(R.string.pk_fail_storage);
            case PackageInstaller.STATUS_FAILURE_INVALID:
                return getString(R.string.pk_fail_invalid);
            default:
                return getString(R.string.pk_fail_other, msg == null || msg.isEmpty() ? String.valueOf(st) : msg);
        }
    }
}
