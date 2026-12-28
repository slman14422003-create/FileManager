package com.fileman.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;

import androidx.core.app.NotificationCompat;

import java.util.HashSet;
import java.util.Set;

/**
 * Keeps long file operations alive in the background and shows their progress in the status bar.
 *
 * Every running operation owns a token (see {@link #begin}); the notification lives exactly as long as at least one
 * token is active. Ending a token twice, or ending one that never began, is harmless - a plain counter used to drift
 * and leave the "deleting" notification stuck for good.
 */
public final class OpService extends Service {
    private static final String CHANNEL = "ops";
    private static final int ID = 7001;
    private static final int ID_DONE = 7002;
    private static final String ACT_CANCEL = "com.fileman.app.OP_CANCEL";
    /** The "finished" notification removes itself after this long if nobody tapped it. */
    private static final long DONE_TIMEOUT_MS = 60_000L;

    private static final Object LOCK = new Object();
    private static final Set<Integer> ACTIVE = new HashSet<>();
    private static int nextToken = 1;
    private static String title = "";
    private static String text = "";
    private static int pct = -1;
    private static volatile Runnable onCancel;
    private static long lastPost;
    private static Context app;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    /** Removes the progress notification once nothing is running any more (see {@link #clearSoon}). */
    private static final Runnable CLEANUP = () -> {
        Context c;
        synchronized (LOCK) {
            if (!ACTIVE.isEmpty() || app == null) return;
            c = app;
        }
        cancelOngoing(c);
    };

    private static OpService self;
    private static int pending;

    private static final Runnable STOP = () -> {
        synchronized (LOCK) {
            if (!ACTIVE.isEmpty() || pending > 0 || self == null) return;
            self.stopForeground(true);
            self.stopSelf();
        }
    };

    /** Starts tracking an operation. Pass the returned token to {@link #end}. */
    static int begin(Context c, String t, Runnable cancel) {
        synchronized (LOCK) {
            app = c.getApplicationContext();
            int token = nextToken++;
            boolean first = ACTIVE.isEmpty();
            ACTIVE.add(token);
            title = t;
            text = "";
            pct = -1;
            onCancel = cancel;
            MAIN.removeCallbacks(CLEANUP);   // a new operation arrived: a pending clean-up must not remove its notification
            if (first) {
                try {
                    pending++;
                    Intent i = new Intent(app, OpService.class);
                    if (Build.VERSION.SDK_INT >= 26) app.startForegroundService(i);
                    else app.startService(i);
                } catch (Throwable ignored) {
                    pending--;
                    // not allowed to start a foreground service right now (app in background): the progress notification
                    // is then posted on its own and removed explicitly by end(), so it can never get stuck
                    post();
                }
            } else {
                post();
            }
            return token;
        }
    }

    static void update(String t, int percent) {
        synchronized (LOCK) {
            if (ACTIVE.isEmpty() || app == null) return;
            // 100% is never posted: end() follows right away and a notify() racing the removal is exactly what left
            // the ongoing notification behind
            if (percent >= 100) return;
            long now = SystemClock.uptimeMillis();
            if (now - lastPost < 500) return;
            lastPost = now;
            if (t != null) text = t;
            pct = percent;
            post();
        }
    }

    /** Stops tracking the operation; the last one to end removes the progress notification. Safe to call any number of times. */
    static void end(int token, String doneText) {
        Context c;
        boolean last;
        synchronized (LOCK) {
            if (!ACTIVE.remove(token)) return;
            c = app;
            last = ACTIVE.isEmpty();
            if (last) onCancel = null;
            else post();
        }
        if (c == null) return;
        if (last) {
            MAIN.post(STOP);
            clearSoon(c);
        }
        if (doneText != null) showDone(c, doneText);
    }

    private static void cancelOngoing(Context c) {
        try {
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.cancel(ID);
        } catch (Throwable ignored) {
        }
    }

    /**
     * Removes the notification now and again a moment later. notify() calls that were still queued when the service
     * stopped can post it once more; the delayed passes catch those.
     */
    private static void clearSoon(Context c) {
        cancelOngoing(c);
        MAIN.removeCallbacks(CLEANUP);
        MAIN.postDelayed(CLEANUP, 400);
        MAIN.postDelayed(CLEANUP, 1500);
    }

    private static void showDone(Context c, String msg) {
        try {
            if (!Notifs.allowed(c)) return;
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            channel(nm, c);
            Notification n = new NotificationCompat.Builder(c, CHANNEL)
                    .setSmallIcon(R.drawable.ic_check_circle)
                    .setContentTitle(c.getString(R.string.app_name))
                    .setContentText(msg)
                    .setContentIntent(open(c))
                    .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                    .setAutoCancel(true)
                    .setTimeoutAfter(DONE_TIMEOUT_MS)
                    .build();
            nm.notify(ID_DONE, n);
        } catch (Throwable ignored) {
        }
    }

    private static void channel(NotificationManager nm, Context c) {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, c.getString(R.string.op_channel),
                    NotificationManager.IMPORTANCE_LOW);
            nm.createNotificationChannel(ch);
        }
    }

    private static PendingIntent open(Context c) {
        Intent i = c.getPackageManager().getLaunchIntentForPackage(c.getPackageName());
        if (i == null) i = new Intent();
        return PendingIntent.getActivity(c, 1, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static Notification build(Context c) {
        Intent cancel = new Intent(c, OpService.class).setAction(ACT_CANCEL);
        PendingIntent pc = PendingIntent.getService(c, 2, cancel, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        NotificationCompat.Builder b = new NotificationCompat.Builder(c, CHANNEL)
                .setSmallIcon(R.drawable.ic_folder)
                .setContentTitle(title)
                .setContentText(text)
                .setOnlyAlertOnce(true)
                .setOngoing(true)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setContentIntent(open(c))
                .addAction(0, c.getString(R.string.cancel), pc);
        if (pct >= 0) b.setProgress(100, Math.min(100, pct), false);
        else b.setProgress(0, 0, true);
        return b.build();
    }

    /** Must be called with LOCK held. */
    private static void post() {
        try {
            NotificationManager nm = (NotificationManager) app.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) {
                channel(nm, app);
                nm.notify(ID, build(app));
            }
        } catch (Throwable ignored) {
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACT_CANCEL.equals(intent.getAction())) {
            Runnable r = onCancel;
            if (r != null) r.run();
            return START_NOT_STICKY;
        }
        try {
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) channel(nm, this);
            Notification n;
            boolean idle;
            synchronized (LOCK) {
                n = build(this);
            }
            // startForeground() must always follow startForegroundService(), even when the work already finished
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
            } else {
                startForeground(ID, n);
            }
            synchronized (LOCK) {
                self = this;
                if (pending > 0) pending--;
                idle = ACTIVE.isEmpty() && pending == 0;
            }
            if (idle) {
                stopForeground(true);
                stopSelf();
            }
        } catch (Throwable t) {
            synchronized (LOCK) {
                if (pending > 0) pending--;
            }
            stopSelf();
        }
        return START_NOT_STICKY;
    }

    /** Android 15+ stops a data-sync foreground service after its time budget; stop cleanly instead of being killed. */
    @Override
    public void onTimeout(int startId, int fgsType) {
        stopForeground(true);
        stopSelf();
    }

    @Override
    public void onTimeout(int startId) {
        stopForeground(true);
        stopSelf();
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        boolean idle;
        synchronized (LOCK) {
            if (self == this) self = null;
            idle = ACTIVE.isEmpty();
        }
        if (idle) cancelOngoing(this);
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
