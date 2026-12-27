package com.fileman.app;

import android.content.Context;

import java.io.File;

/** Guards that keep the app's own private data out of reach of other apps and of the file picker. */
final class Safe {
    private Safe() {
    }

    /**
     * False for anything inside this app's private storage (databases, preferences, files) other
     * than the update download in the cache folder. Symlinks are resolved first.
     */
    static boolean mayExpose(Context c, File f) {
        try {
            String p = f.getCanonicalPath();
            String own = c.getCacheDir().getCanonicalPath() + File.separator + "apk" + File.separator;
            if (p.startsWith(own)) return true;
            String view = c.getCacheDir().getCanonicalPath() + File.separator + "zipview" + File.separator;
            if (p.startsWith(view)) return true;   // files previewed from inside an archive
            String incoming = c.getCacheDir().getCanonicalPath() + File.separator + "incoming" + File.separator;
            if (p.startsWith(incoming)) return true;   // copies of files opened from other apps
            File data = c.getDataDir();
            if (data != null && inside(p, data.getCanonicalPath())) return false;
            File dp = c.createDeviceProtectedStorageContext().getDataDir();
            if (dp != null && inside(p, dp.getCanonicalPath())) return false;
            String pkg = "/" + c.getPackageName();
            if (p.startsWith("/data/data" + pkg) || p.startsWith("/data/user/") && p.contains(pkg + "/")) return false;
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** Files this app itself makes for sharing (extracted installers, backups): only its exchange folders qualify. */
    static boolean ownExchange(Context c, File f) {
        try {
            String p = f.getCanonicalPath();
            String cache = c.getCacheDir().getCanonicalPath() + File.separator;
            for (String d : new String[]{"apk", "inst", "share", "incoming", "zipview"}) {
                if (p.startsWith(cache + d + File.separator)) return true;
            }
            return p.startsWith(c.getFilesDir().getCanonicalPath() + File.separator + "apks" + File.separator);
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Folders another app must never be granted as a whole tree, as the system picker refuses them too: the root of a
     * volume, the Download folder itself, and anything in Android (other apps' files).
     */
    static boolean treeRefused(File dir) {
        try {
            String p = dir.getCanonicalPath();
            String ext = android.os.Environment.getExternalStorageDirectory().getCanonicalPath();
            if (p.equals("/storage") || p.equals(ext) || p.matches("/storage/[^/]+") || p.matches("/storage/emulated/\\d+")) return true;
            if (p.equals(ext + "/Download")) return true;
            return p.matches("(" + java.util.regex.Pattern.quote(ext) + "|/storage/[^/]+)/Android(/.*)?");
        } catch (Exception e) {
            return true;
        }
    }

    static void copySensitive(Context c, String label, CharSequence text) {
        try {
            android.content.ClipboardManager cm = (android.content.ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm == null) return;
            android.content.ClipData d = android.content.ClipData.newPlainText(label, text);
            android.os.PersistableBundle b = new android.os.PersistableBundle();
            b.putBoolean("android.content.extra.IS_SENSITIVE", true);
            d.getDescription().setExtras(b);
            cm.setPrimaryClip(d);
        } catch (Throwable ignored) {
        }
    }

    private static boolean inside(String path, String dir) {
        return path.equals(dir) || path.startsWith(dir + File.separator);
    }
}
