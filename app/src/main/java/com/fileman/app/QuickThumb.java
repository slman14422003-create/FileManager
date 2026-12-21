package com.fileman.app;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadataRetriever;
import android.util.LruCache;

import java.io.File;

/** Small thumbnails of pictures and videos for the home strip and the received-files list, with a tiny cache. */
final class QuickThumb {
    private static final LruCache<String, Bitmap> CACHE = new LruCache<String, Bitmap>(6 * 1024 * 1024) {
        @Override
        protected int sizeOf(String key, Bitmap b) {
            return b.getByteCount();
        }
    };

    private QuickThumb() {
    }

    static Bitmap decode(File f, boolean video, int max) {
        String key = f.getAbsolutePath() + "|" + f.lastModified() + "|" + max;
        Bitmap hit = CACHE.get(key);
        if (hit != null && !hit.isRecycled()) return hit;
        Bitmap b = video ? decodeVideo(f, max) : decodeImage(f, max);
        if (b != null) CACHE.put(key, b);
        return b;
    }

    private static Bitmap decodeImage(File f, int max) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(f.getAbsolutePath(), o);
            int s = 1;
            int big = Math.max(o.outWidth, o.outHeight);
            while (big / s > max) s *= 2;
            BitmapFactory.Options o2 = new BitmapFactory.Options();
            o2.inSampleSize = Math.max(1, s);
            return BitmapFactory.decodeFile(f.getAbsolutePath(), o2);
        } catch (Throwable t) {
            return null;
        }
    }

    private static Bitmap decodeVideo(File f, int max) {
        MediaMetadataRetriever mmr = new MediaMetadataRetriever();
        try {
            mmr.setDataSource(f.getAbsolutePath());
            Bitmap frame = mmr.getFrameAtTime(1000000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
            if (frame == null) return null;
            int big = Math.max(frame.getWidth(), frame.getHeight());
            if (big <= max) return frame;
            Bitmap s = Bitmap.createScaledBitmap(frame, Math.max(1, frame.getWidth() * max / big),
                    Math.max(1, frame.getHeight() * max / big), true);
            if (s != frame) frame.recycle();
            return s;
        } catch (Throwable t) {
            return null;
        } finally {
            try {
                mmr.release();
            } catch (Throwable ignored) {
            }
        }
    }
}
