package com.fileman.app;

import android.content.res.Configuration;
import android.content.res.Resources;
import android.os.Bundle;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsControllerCompat;

/**
 * Base of every screen: applies the user's colour theme on top of the app theme, keeps the system bar
 * icons readable in day and night mode, and applies the layout language (see {@link Layout}).
 */
public abstract class BaseActivity extends AppCompatActivity {
    private float displayScale = 1f;

    @Override
    protected void attachBaseContext(android.content.Context newBase) {
        displayScale = DisplaySize.scale(newBase);
        super.attachBaseContext(DisplaySize.wrap(newBase));
    }

    @Override
    public void applyOverrideConfiguration(Configuration overrideConfiguration) {
        if (overrideConfiguration != null && displayScale != 1f) {
            overrideConfiguration.densityDpi = Math.round(Resources.getSystem().getConfiguration().densityDpi * displayScale);
        }
        super.applyOverrideConfiguration(overrideConfiguration);
    }

    @Override
    protected void onApplyThemeResource(Resources.Theme theme, int resid, boolean first) {
        super.onApplyThemeResource(theme, resid, first);
        try {
            Appearance.applyTo(theme, this);
        } catch (Throwable ignored) {
        }
    }

    @Override
    protected void onPostCreate(Bundle savedInstanceState) {
        super.onPostCreate(savedInstanceState);
        try {
            WindowInsetsControllerCompat c = WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
            boolean light = !Appearance.isNight(this);
            c.setAppearanceLightStatusBars(light);
            c.setAppearanceLightNavigationBars(light);
        } catch (Throwable ignored) {
        }
        try {
            Blur.install(this, glassScreen());
        } catch (Throwable ignored) {
        }
        if (!(this instanceof LockActivity) && AppLock.locked(this)) {
            android.view.View shell = findViewById(android.R.id.content);
            if (shell != null) shell.setVisibility(android.view.View.INVISIBLE);
        }
        Layout.constrain(this, constrainContent());
        swipe = new SwipeBack(this);
        try {
            AiSheet.install(this);
        } catch (Throwable ignored) {
        }
        if (touchGuarded()) {
            try {
                getWindow().getDecorView().setFilterTouchesWhenObscured(true);
            } catch (Throwable ignored) {
            }
        }
        if (savedInstanceState == null && !(this instanceof HomeActivity)) {
            if (!Motion.cascade(this)) Motion.enterScreen(this);
        }
        if (glassScreen() && !(this instanceof LockActivity)) {
            final android.view.View d = getWindow().getDecorView();
            d.getViewTreeObserver().addOnGlobalLayoutListener(() -> {
                d.removeCallbacks(pressRun);
                d.postDelayed(pressRun, 320);
            });
        }
    }

    private final Runnable pressRun = () -> Motion.pressAll(this);

    private boolean touchGuarded() {
        return this instanceof InstallActivity || this instanceof InstallerActivity || this instanceof LockActivity
                || this instanceof VaultActivity || this instanceof GuardActivity || this instanceof SettingsActivity
                || this instanceof PermissionsActivity || this instanceof UpdateActivity;
    }

    /** Screens that handle back themselves enable their callback only while needed, so the system's live back preview works otherwise. */
    protected void syncBack() {
    }

    private SwipeBack swipe;
    private boolean noCloseAnim;

    /** Edge swipe back works on ordinary screens; roots, viewers, the lock and the file list (its drawer owns the edge) opt out. */
    protected boolean swipeBackEnabled() {
        return glassScreen() && !isTaskRoot() && !(this instanceof LockActivity) && !(this instanceof HomeActivity)
                && !(this instanceof FileManagerActivity);
    }

    /** Set by {@link SwipeBack} while its own slide-out runs, so the system close animation does not play twice. */
    void swipeFinishing(boolean on) {
        noCloseAnim = on;
    }

    @Override
    public void finish() {
        if (noCloseAnim && android.os.Build.VERSION.SDK_INT >= 34) {
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0);
        }
        super.finish();
        if (Store.reduceMotion(this) || noCloseAnim) overridePendingTransition(0, 0);
    }

    private final Runnable syncRun = this::syncBack;

    @Override
    public boolean dispatchTouchEvent(android.view.MotionEvent ev) {
        if (swipe != null) {
            boolean was = swipe.isDragging();
            if (swipe.handle(ev)) {
                if (!was) {   // the swipe just began: the views under the finger get a cancel
                    android.view.MotionEvent c = android.view.MotionEvent.obtain(ev);
                    c.setAction(android.view.MotionEvent.ACTION_CANCEL);
                    super.dispatchTouchEvent(c);
                    c.recycle();
                }
                return true;
            }
        }
        boolean r = super.dispatchTouchEvent(ev);
        int a = ev.getActionMasked();
        if (a == android.view.MotionEvent.ACTION_UP || a == android.view.MotionEvent.ACTION_CANCEL) {
            android.view.View d = getWindow().getDecorView();
            d.removeCallbacks(syncRun);
            d.postDelayed(syncRun, 150);
        }
        return r;
    }

    private TapShare.Session tapSession;
    private boolean tapResumed;

    protected int tapMode() {
        return TapShare.OFF;
    }

    protected void onTapPeer() {
        TapShare.openHub(this);
    }

    protected void onTapLink(String code) {
        TapShare.openReceive(this, code);
    }

    protected void tapRefresh() {
        if (!tapResumed || tapSession == null) return;
        tapSession.start(tapMode());
    }

    @Override
    protected void onPause() {
        super.onPause();
        tapResumed = false;
        if (tapSession != null) tapSession.stop();
    }

    @Override
    protected void onResume() {
        super.onResume();
        android.view.View shell = findViewById(android.R.id.content);
        if (!(this instanceof LockActivity) && AppLock.locked(this)) {
            if (shell != null) shell.setVisibility(android.view.View.INVISIBLE);   // nothing shows before the lock does
            LockActivity.show(this);
            return;
        }
        if (shell != null && shell.getVisibility() != android.view.View.VISIBLE) shell.setVisibility(android.view.View.VISIBLE);
        syncBack();
        try {
            AiSheet.syncVault(this);
        } catch (Throwable ignored) {
        }
        if (tapSession == null && tapMode() != TapShare.OFF) {
            tapSession = new TapShare.Session(this, new TapShare.Listener() {
                @Override
                public void onPeer() {
                    BaseActivity.this.onTapPeer();
                }

                @Override
                public void onLink(String code) {
                    BaseActivity.this.onTapLink(code);
                }
            });
        }
        tapResumed = true;
        tapRefresh();
    }

    /** Screens whose header and bars should blur what scrolls under them. Viewers and capture screens return false. */
    protected boolean glassScreen() {
        return true;
    }

    /** The file this screen is showing, when there is exactly one (used by the smart sheet). */
    protected java.io.File aiFile() {
        return null;
    }

    /** The folder this screen is working in, when there is one (used by the smart sheet). */
    protected java.io.File aiFolder() {
        return null;
    }

    protected void useGroupedBackground() {
        int g = Ui.color(this, R.color.bg_group);
        getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(g));
        getWindow().setStatusBarColor(g);
        getWindow().setNavigationBarColor(g);
    }

    /** Screens that must use the whole window (media, PDF, spreadsheets, editors) return false. */
    protected boolean constrainContent() {
        return true;
    }

    /** Called after the window size changed (rotation, split screen, folding) and the column was re-fitted. */
    protected void onLayoutChanged() {
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        Layout.constrain(this, constrainContent());
        onLayoutChanged();
    }
}
