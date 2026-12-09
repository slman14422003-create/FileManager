package com.fileman.app;

import android.Manifest;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import androidx.core.app.NotificationCompat;

/** Install-result notifications (only shown when the app is in the background and the user allowed them). */
final class Notifs {
    private Notifs() {
    }

    private static final String CHANNEL = "installer";

    static boolean allowed(Context c) {
        if (Build.VERSION.SDK_INT >= 33) {
            return c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;
        }
        return true;
    }

    static void installResult(Context c, String title, String text, boolean ok) {
        try {
            if (!allowed(c) || !Store.instBool(c, "notify", true)) return;
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            if (Build.VERSION.SDK_INT >= 26) {
                NotificationChannel ch = new NotificationChannel(CHANNEL, c.getString(R.string.pk_title),
                        NotificationManager.IMPORTANCE_DEFAULT);
                nm.createNotificationChannel(ch);
            }
            Intent open = new Intent(c, InstallerActivity.class).putExtra("history", true)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            PendingIntent pi = PendingIntent.getActivity(c, 0, open,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            NotificationCompat.Builder b = new NotificationCompat.Builder(c, CHANNEL)
                    .setSmallIcon(ok ? R.drawable.ic_check_circle : R.drawable.ic_cancel)
                    .setContentTitle(title)
                    .setContentText(text)
                    .setStyle(new NotificationCompat.BigTextStyle().bigText(text))
                    .setContentIntent(pi)
                    .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                    .setAutoCancel(true);
            nm.notify((int) (System.currentTimeMillis() & 0x7FFFFFF), b.build());
        } catch (Throwable ignored) {
        }
    }

    private static final String PROG_CHANNEL = "installer_progress";
    private static final int PROG_ID = 7101;

    /** Ongoing install progress (pct &lt; 0 = waiting, no number). Shown while the installer sheet is out of sight. */
    static void progress(Context c, String title, String text, int pct) {
        try {
            if (!allowed(c)) return;
            if (pct >= 100) return;   // the install is ending: a late post here is what used to leave the notification stuck
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            if (Build.VERSION.SDK_INT >= 26) {
                NotificationChannel ch = new NotificationChannel(PROG_CHANNEL, c.getString(R.string.pk_title),
                        NotificationManager.IMPORTANCE_LOW);
                nm.createNotificationChannel(ch);
            }
            Intent open = new Intent(c, InstallActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
            PendingIntent pi = PendingIntent.getActivity(c, 1, open,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            NotificationCompat.Builder b = new NotificationCompat.Builder(c, PROG_CHANNEL)
                    .setSmallIcon(R.drawable.ic_download)
                    .setContentTitle(title)
                    .setContentText(text)
                    .setContentIntent(pi)
                    .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                    .setOngoing(true)
                    .setOnlyAlertOnce(true)
                    .setProgress(100, Math.max(0, pct), pct < 0);
            nm.notify(PROG_ID, b.build());
        } catch (Throwable ignored) {
        }
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private static void cancelProgress(Context c) {
        try {
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.cancel(PROG_ID);
        } catch (Throwable ignored) {
        }
    }

    /**
     * Removes the progress notification now and again shortly after: a progress update still in flight from another
     * thread can post it once more after the first removal, and as an ongoing notification it could not be swiped away.
     */
    static void clearProgress(Context c) {
        final Context app = c.getApplicationContext();
        cancelProgress(app);
        final Runnable again = () -> cancelProgress(app);
        MAIN.postDelayed(again, 400);
        MAIN.postDelayed(again, 1500);
    }
}
