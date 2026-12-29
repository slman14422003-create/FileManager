package com.fileman.app;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.os.Build;
import android.os.Debug;
import android.os.Handler;
import android.os.Looper;

import java.security.MessageDigest;
import java.util.Locale;

final class Integrity {
    private Integrity() {
    }

    static boolean tampered(Context c) {
        try {
            if (BuildConfig.DEBUG) return false;
            if ((c.getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0) return true;
            if (Debug.isDebuggerConnected() || Debug.waitingForDebugger()) return true;
            String want = BuildConfig.CERT_SHA256;
            if (want == null || want.trim().isEmpty()) return false;
            return !want.replace(":", "").trim().equalsIgnoreCase(certSha256(c));
        } catch (Throwable t) {
            return false;
        }
    }

    @SuppressWarnings("deprecation")
    private static String certSha256(Context c) throws Exception {
        PackageManager pm = c.getPackageManager();
        Signature[] sigs;
        if (Build.VERSION.SDK_INT >= 28) {
            PackageInfo pi = pm.getPackageInfo(c.getPackageName(), PackageManager.GET_SIGNING_CERTIFICATES);
            sigs = pi.signingInfo == null ? null : pi.signingInfo.getApkContentsSigners();
        } else {
            sigs = pm.getPackageInfo(c.getPackageName(), PackageManager.GET_SIGNATURES).signatures;
        }
        if (sigs == null || sigs.length != 1) return "multiple-or-none";
        byte[] d = MessageDigest.getInstance("SHA-256").digest(sigs[0].toByteArray());
        StringBuilder sb = new StringBuilder();
        for (byte b : d) sb.append(String.format(Locale.US, "%02x", b));
        return sb.toString().toLowerCase(Locale.US);
    }

    static void reject(final Context c) {
        Handler h = new Handler(Looper.getMainLooper());
        h.post(() -> Flash.auto(c, R.string.integrity_fail));
        h.postDelayed(() -> android.os.Process.killProcess(android.os.Process.myPid()), 2500);
        try {
            ((android.app.Application) c.getApplicationContext()).registerActivityLifecycleCallbacks(
                    new android.app.Application.ActivityLifecycleCallbacks() {
                        @Override
                        public void onActivityCreated(android.app.Activity a, android.os.Bundle b) {
                            a.finishAndRemoveTask();
                        }

                        @Override public void onActivityStarted(android.app.Activity a) { }
                        @Override public void onActivityResumed(android.app.Activity a) { }
                        @Override public void onActivityPaused(android.app.Activity a) { }
                        @Override public void onActivityStopped(android.app.Activity a) { }
                        @Override public void onActivitySaveInstanceState(android.app.Activity a, android.os.Bundle b) { }
                        @Override public void onActivityDestroyed(android.app.Activity a) { }
                    });
        } catch (Throwable ignored) {
        }
    }
}
