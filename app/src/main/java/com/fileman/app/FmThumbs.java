package com.fileman.app;

import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.util.LruCache;
import android.view.View;
import android.widget.ImageView;
import androidx.recyclerview.widget.RecyclerView;
import java.util.concurrent.TimeUnit;

final class FmThumbs {
    private final FileManagerActivity a;

    FmThumbs(FileManagerActivity a) {
        this.a = a;
    }

    private final java.util.concurrent.ThreadPoolExecutor thumbIo = new java.util.concurrent.ThreadPoolExecutor(2, 2, 0L,
            java.util.concurrent.TimeUnit.MILLISECONDS,
            new java.util.concurrent.LinkedBlockingDeque<Runnable>() {
                @Override
                public boolean offer(Runnable r) {
                    return offerFirst(r);
                }
            }, r -> new Thread(() -> {
        android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
        r.run();
    }, "thumb"));
    private final LruCache<String, Bitmap> thumbs = new LruCache<String, Bitmap>(
            (int) Math.min(Runtime.getRuntime().maxMemory() / 8, 32L * 1024 * 1024)) {
        @Override
        protected int sizeOf(String key, Bitmap b) {
            return b.getByteCount();
        }
    };

    Bitmap get(String key) {
        return thumbs.get(key);
    }

    void shutdown() {
        thumbIo.shutdownNow();
    }

    void cancelThumb(ImageView thumb) {
        Object job = thumb.getTag(R.id.tag_thumb_job);
        if (job instanceof java.util.concurrent.Future) {
            ((java.util.concurrent.Future<?>) job).cancel(true);
            thumbIo.remove((Runnable) job);
        }
        thumb.setTag(R.id.tag_thumb_job, null);
    }

    void loadVisibleThumbs() {
        if (a.rv == null) return;
        for (int i = 0; i < a.rv.getChildCount(); i++) {
            RecyclerView.ViewHolder vh = a.rv.getChildViewHolder(a.rv.getChildAt(i));
            if (!(vh instanceof FileAdapter.VH)) continue;
            FileAdapter.VH h = (FileAdapter.VH) vh;
            FileManagerActivity.Entry e = a.rows.adapter.entryAt(vh.getBindingAdapterPosition());
            if (e == null || e.dir || h.thumb.getVisibility() == View.VISIBLE) continue;
            int type = FileManagerActivity.typeOf(e);
            if (type != FileManagerActivity.T_IMG && type != FileManagerActivity.T_APK && type != FileManagerActivity.T_VID) continue;
            if (!e.path().equals(h.thumb.getTag())) continue;
            if (e.thumbKey == null) e.thumbKey = e.path() + "|" + e.mod;
            Bitmap b = thumbs.get(e.thumbKey);
            if (b != null) {
                h.thumb.setImageBitmap(b);
                h.thumb.setVisibility(View.VISIBLE);
                h.icon.setVisibility(View.INVISIBLE);
            } else if (h.thumb.getTag(R.id.tag_thumb_job) == null) {
                loadThumb(e, type, h.thumb, h.icon);
            }
        }
    }

    void loadThumb(final FileManagerActivity.Entry e, final int type, final ImageView thumb, final ImageView icon) {
        final String path = e.f.getAbsolutePath();
        final String key = path + "|" + e.mod;
        cancelThumb(thumb);
        java.util.concurrent.FutureTask<Void> task = new java.util.concurrent.FutureTask<Void>(() -> {
            if (!path.equals(thumb.getTag())) return;
            Bitmap b = thumbs.get(key);
            try {
                if (b != null) {
                } else if (type == FileManagerActivity.T_IMG) {
                    BitmapFactory.Options o = new BitmapFactory.Options();
                    o.inJustDecodeBounds = true;
                    BitmapFactory.decodeFile(path, o);
                    int s = 1;
                    int max = Math.max(o.outWidth, o.outHeight);
                    while (max / s > 192) s *= 2;
                    BitmapFactory.Options o2 = new BitmapFactory.Options();
                    o2.inSampleSize = Math.max(1, s);
                    b = BitmapFactory.decodeFile(path, o2);
                } else if (type == FileManagerActivity.T_VID) {
                    android.media.MediaMetadataRetriever mmr = new android.media.MediaMetadataRetriever();
                    try {
                        mmr.setDataSource(path);
                        Bitmap frame = mmr.getFrameAtTime(1000000L, android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                        if (frame != null) {
                            int max = Math.max(frame.getWidth(), frame.getHeight());
                            b = max > 192
                                    ? Bitmap.createScaledBitmap(frame, Math.max(1, frame.getWidth() * 192 / max),
                                    Math.max(1, frame.getHeight() * 192 / max), true)
                                    : frame;
                            if (b != frame) frame.recycle();
                        }
                    } finally {
                        try {
                            mmr.release();
                        } catch (Exception ignored) {
                        }
                    }
                } else {
                    PackageManager pm = a.getPackageManager();
                    PackageInfo pi = pm.getPackageArchiveInfo(path, 0);
                    if (pi != null && pi.applicationInfo != null) {
                        ApplicationInfo ai = pi.applicationInfo;
                        ai.sourceDir = path;
                        ai.publicSourceDir = path;
                        Drawable d = ai.loadIcon(pm);
                        int w = Math.max(1, d.getIntrinsicWidth());
                        int h = Math.max(1, d.getIntrinsicHeight());
                        b = Bitmap.createBitmap(Math.min(w, 192), Math.min(h, 192), Bitmap.Config.ARGB_8888);
                        Canvas c = new Canvas(b);
                        d.setBounds(0, 0, c.getWidth(), c.getHeight());
                        d.draw(c);
                    }
                }
            } catch (Throwable ignored) {
            }
            if (b == null) return;
            final Bitmap fb = b;
            thumbs.put(key, fb);
            a.post(() -> {
                if (path.equals(thumb.getTag())) {
                    thumb.setImageBitmap(fb);
                    thumb.setVisibility(View.VISIBLE);
                    icon.setVisibility(View.INVISIBLE);
                    Fx.fadeIn(thumb, 120);
                }
            });
        }, null);
        thumb.setTag(R.id.tag_thumb_job, task);
        try {
            thumbIo.execute(task);
        } catch (java.util.concurrent.RejectedExecutionException ignored) {
        }
    }
}
