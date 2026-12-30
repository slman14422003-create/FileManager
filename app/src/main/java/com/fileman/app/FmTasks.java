package com.fileman.app;

import android.os.Build;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.appcompat.app.AlertDialog;
import java.io.File;
import java.io.IOException;
import java.util.Collections;

final class FmTasks {
    private final FileManagerActivity a;

    FmTasks(FileManagerActivity a) {
        this.a = a;
    }

    volatile boolean cancelled = false;
    final java.util.concurrent.atomic.AtomicLong opDone = new java.util.concurrent.atomic.AtomicLong();
    private volatile long opTotal;
    private volatile long opT0;
    private volatile long opLastUi;
    AlertDialog busy;
    private TextView busyText;
    private BusyBox busyBox;
    private volatile boolean bgHidden;
    private volatile int opToken;
    private String pendingBusy;
    private final Runnable busyPending = this::showPending;

    private void showPending() {
        String t = pendingBusy;
        pendingBusy = null;
        if (t != null && !a.isFinishing() && !a.isDestroyed()) showBusy(t);
    }

    private volatile long lastBusyPost;
    interface Work {
        String run() throws Exception;
    }

    void showBusy(String text) {
        hideBusy();
        cancelled = false;
        LinearLayout box = Ui.box(a);
        box.setPadding(Ui.dp(a, 22), Ui.dp(a, 14), Ui.dp(a, 22), Ui.dp(a, 8));
        busyBox = new BusyBox(a, text);
        busyText = busyBox.text;
        bgHidden = false;
        endOp(null);
        opToken = OpService.begin(a, text, () -> cancelled = true);
        busy = new Dlg(a).setTitle(R.string.working).setView(busyBox.view)
                .setCancelable(false)
                .setNegativeButton(R.string.cancel, (d, w) -> cancelled = true)
                .setNeutralButton(R.string.op_hide, (d, w) -> {
                    bgHidden = true;
                    busy = null;
                    busyText = null;
                    busyBox = null;
                    if (Build.VERSION.SDK_INT >= 33 && !Notifs.allowed(a)) {
                        a.requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 71);
                    }
                    a.toast(R.string.op_hidden);
                })
                .create();
        busy.show();
        Flash.busy(a, text);
    }

    private void showBusyLater(String text) {
        cancelled = false;
        pendingBusy = text;
        a.ui.removeCallbacks(busyPending);
        a.ui.postDelayed(busyPending, 450);
    }

    void opDone(String message) {
        endOp(bgHidden && message != null ? message : null);
        bgHidden = false;
    }

    private synchronized void endOp(String doneText) {
        int t = opToken;
        opToken = 0;
        if (t != 0) OpService.end(t, doneText);
    }

    private void setBusy(final String t) {
        long now = android.os.SystemClock.uptimeMillis();
        if (now - lastBusyPost < 150) return;
        lastBusyPost = now;
        OpService.update(t, -1);
        a.post(() -> {
            if (busyText != null) busyText.setText(t);
        });
    }

    void hideBusy() {
        pendingBusy = null;
        a.ui.removeCallbacks(busyPending);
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
        a.post(() -> {
            if (busyBox != null) busyBox.setPercent(pct);
        });
    }

    private void opBegin(long total) {
        opDone.set(0);
        opTotal = total;
        opT0 = android.os.SystemClock.uptimeMillis();
        opLastUi = 0;
    }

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
        a.post(() -> {
            if (busyBox != null) busyBox.setProgress(pct, bps);
        });
    }

    void runTask(String text, final Work w) {
        showBusyLater(text);
        a.io.execute(() -> {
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
            opDone(er != null ? (er instanceof FileOps.Cancelled ? null : a.getString(R.string.error)) : m);
            a.post(() -> {
                endOp(null);
                final Runnable fin = () -> {
                    if (er != null) {
                        if (er instanceof FileOps.Cancelled) Flash.hide();
                        else Flash.err(a, R.string.error);
                        error(er);
                    } else {
                        if (m != null) Flash.ok(a, m);
                        else Flash.hide();
                        Fx.done(a.rv);
                    }
                    opTotal = 0;
                    a.settleList();
                };
                if (er == null && busy != null && busy.isShowing() && busyBox != null && Fx.motion(a)) {
                    busyBox.pulse();
                    a.ui.postDelayed(() -> {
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

    void stop() {
        if (busyBox != null) busyBox.stop();
    }

    FileOps.Host fileHost() {
        return new FileOps.Host() {
            @Override
            public boolean cancelled() {
                return cancelled;
            }

            @Override
            public void begin(long total) {
                opBegin(total);
            }

            @Override
            public void name(String name) {
                setBusy(name);
            }

            @Override
            public void bytes(long n) {
                opAdd(n);
            }

            @Override
            public void erase(File f) {
                Wipe.delete(java.util.Collections.singletonList(f), new java.util.concurrent.atomic.AtomicBoolean(), null);
            }
        };
    }

    ArchiveOps.Host archiveHost() {
        return new ArchiveOps.Host() {
            @Override
            public boolean cancelled() {
                return cancelled;
            }

            @Override
            public void name(String name) {
                setBusy(name);
            }

            @Override
            public void percent(int pct) {
                setBusyPercent(pct);
            }
        };
    }

    void error(Exception e) {
        if (e instanceof FileOps.Cancelled) {
            a.toast(R.string.fm_cancelled);
            return;
        }
        a.info(a.getString(R.string.error), describe(e));
    }

    private String describe(Exception e) {
        if (e instanceof FileOps.Failed) {
            FileOps.Failed f = (FileOps.Failed) e;
            switch (f.code) {
                case FileOps.Failed.MKDIR:
                    return a.getString(R.string.fm_err_mkdir, f.name);
                case FileOps.Failed.INTO_SELF:
                    return a.getString(R.string.fm_err_into_self);
                case FileOps.Failed.UNSAFE:
                    return a.getString(R.string.fm_err_zip_unsafe);
                case FileOps.Failed.NO_SPACE:
                    return a.getString(R.string.zip_no_space, Fmt.size(f.need), Fmt.size(f.have));
                case FileOps.Failed.ENCRYPTED:
                    return a.getString(R.string.zip_encrypted);
                case FileOps.Failed.UNSUPPORTED:
                    return a.getString(R.string.zip_unsupported);
                case FileOps.Failed.EXISTS:
                    return a.getString(R.string.fm_exists);
                default:
                    return a.getString(R.string.fm_err_copy_verify);
            }
        }
        return e.getMessage() == null ? e.toString() : e.getMessage();
    }
}
