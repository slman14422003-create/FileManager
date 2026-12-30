package com.fileman.app;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import androidx.recyclerview.widget.ConcatAdapter;
import androidx.recyclerview.widget.DefaultItemAnimator;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;

final class FmList {
    private final FileManagerActivity a;

    FmList(FileManagerActivity a) {
        this.a = a;
    }

    private final ExecutorService kidsIo = Bg.interactive(1, "fm-count");
    private long kidsGen;
    private final Runnable kidsVisible = this::scheduleKids;
    private boolean scrolling;
    private final Runnable kidsNotify = new Runnable() {
        @Override
        public void run() {
            if (a.isFinishing() || a.isDestroyed()) return;
            if (scrolling) {
                a.ui.postDelayed(this, 300);
                return;
            }
            pushList();
        }
    };

    FileAdapter adapter;
    FileAdapter.Header headers;
    private final DefaultItemAnimator animator = new DefaultItemAnimator();
    private boolean animOn = true;
    boolean hardReplace;
    String shownKey = "";
    final java.util.HashMap<String, FileManagerActivity.Entry> snaps = new java.util.HashMap<>();
    private volatile String hlPath;
    private volatile long hlAt;

    void init(View listHeader) {
        if (android.os.Build.VERSION.SDK_INT >= 35) a.rv.setRequestedFrameRate(View.REQUESTED_FRAME_RATE_CATEGORY_HIGH);
        LinearLayoutManager rvLm = new LinearLayoutManager(a);
        rvLm.setItemPrefetchEnabled(true);
        a.rv.setLayoutManager(rvLm);
        a.rv.setHasFixedSize(true);
        a.rv.setItemViewCacheSize(14);
        styleAnimator();
        a.rv.setItemAnimator(animator);
        if (listHeader.getParent() instanceof ViewGroup) ((ViewGroup) listHeader.getParent()).removeView(listHeader);
        headers = new FileAdapter.Header(a);
        headers.add(listHeader);
        adapter = new FileAdapter(a, new FileAdapter.Host() {
            @Override
            public void onRowClick(FileManagerActivity.Entry live) {
                a.onItemClick(live);
            }

            @Override
            public void onRowLongClick(FileManagerActivity.Entry live, View row) {
                if (a.pickDir || a.saveName != null) {
                    a.toast(a.pickDir ? R.string.pick_dir_hint : R.string.pick_save_hint);
                    return;
                }
                if (a.pick && !a.pickMulti && live.dir) {
                    a.toast(R.string.pick_hint);
                    return;
                }
                a.selection.toggleSelect(live);
            }

            @Override
            public Bitmap thumb(String key) {
                return a.thumbs.get(key);
            }

            @Override
            public void loadThumb(FileManagerActivity.Entry e, int type, ImageView thumb, ImageView icon) {
                a.thumbs.loadThumb(e, type, thumb, icon);
            }

            @Override
            public void cancelThumb(ImageView thumb) {
                a.thumbs.cancelThumb(thumb);
            }

            @Override
            public boolean scrolling() {
                return scrolling;
            }
        });
        a.rv.setAdapter(new ConcatAdapter(new ConcatAdapter.Config.Builder()
                .setIsolateViewTypes(true)
                .setStableIdMode(ConcatAdapter.Config.StableIdMode.ISOLATED_STABLE_IDS)
                .build(), headers, adapter));
        new androidx.recyclerview.widget.ItemTouchHelper(swipeCallback()).attachToRecyclerView(a.rv);
        a.rv.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(RecyclerView view, int state) {
                scrolling = state != RecyclerView.SCROLL_STATE_IDLE;
                if (!scrolling) {
                    requestKids();
                    a.thumbs.loadVisibleThumbs();
                }
            }

            @Override
            public void onScrolled(RecyclerView view, int dx, int dy) {
                if (a.collapse != null) a.collapse.onScroll(0);
            }
        });
    }

    private void styleAnimator() {
        animator.setAddDuration(Fx.dur(a, 180));
        animator.setRemoveDuration(Fx.dur(a, 180));
        animator.setMoveDuration(Fx.dur(a, 220));
        animator.setChangeDuration(Fx.dur(a, 120));
    }

    private void restoreAnimator() {
        final android.view.ViewTreeObserver vto = a.rv.getViewTreeObserver();
        if (!vto.isAlive()) {
            a.rv.setItemAnimator(animator);
            return;
        }
        vto.addOnPreDrawListener(new android.view.ViewTreeObserver.OnPreDrawListener() {
            @Override
            public boolean onPreDraw() {
                android.view.ViewTreeObserver o = a.rv.getViewTreeObserver();
                if (o.isAlive()) o.removeOnPreDrawListener(this);
                a.rv.setItemAnimator(animator);
                return true;
            }
        });
    }

    void pushList() {
        if (adapter == null || a.rv == null) return;
        boolean m = Fx.motion(a);
        if (m != animOn) {
            animOn = m;
            styleAnimator();
        }
        Set<String> pins = a.pinSet();
        Set<String> favSet = a.favSet();
        boolean parent = a.mode != FileManagerActivity.M_DIR;
        List<FileManagerActivity.Entry> out = new ArrayList<>(a.shown.size());
        java.util.HashMap<String, FileManagerActivity.Entry> next = new java.util.HashMap<>(a.shown.size() * 2 + 1);
        for (FileManagerActivity.Entry e : a.shown) {
            String p = e.path();
            boolean sel = a.selected.contains(p);
            boolean pin = pins.contains(p);
            boolean fav = favSet.contains(p);
            FileManagerActivity.Entry sn = snaps.get(p);
            if (sn == null || !sn.sameState(e, sel, pin, fav, parent)) sn = e.snap(sel, pin, fav, parent);
            out.add(sn);
            next.put(p, sn);
        }
        snaps.clear();
        snaps.putAll(next);
        final boolean hard = hardReplace;
        hardReplace = false;
        if (hard) {
            a.rv.setItemAnimator(null);
            hlPath = null;
        }
        adapter.submit(out, () -> {
            if (hard) {
                a.rv.scrollToPosition(0);
                restoreAnimator();
            }
            tryHighlight();
        });
    }

    void flagNew(String path) {
        hlAt = android.os.SystemClock.uptimeMillis();
        hlPath = path;
    }

    private void tryHighlight() {
        String p = hlPath;
        if (p == null || adapter == null) return;
        if (android.os.SystemClock.uptimeMillis() - hlAt > 6000) {
            hlPath = null;
            return;
        }
        if (adapter.highlight(p)) hlPath = null;
    }

    void requestKids() {
        a.ui.removeCallbacks(kidsVisible);
        a.ui.postDelayed(kidsVisible, 120);
    }

    private void scheduleKids() {
        if (scrolling || a.rv == null || a.isFinishing() || a.isDestroyed()) return;
        final List<FileManagerActivity.Entry> todo = new ArrayList<>();
        for (int i = 0; i < a.rv.getChildCount(); i++) {
            RecyclerView.ViewHolder vh = a.rv.getChildViewHolder(a.rv.getChildAt(i));
            if (!(vh instanceof FileAdapter.VH)) continue;
            FileManagerActivity.Entry e = adapter.entryAt(vh.getBindingAdapterPosition());
            if (e != null && e.dir && e.kids == FileManagerActivity.KIDS_UNKNOWN) todo.add(e);
        }
        if (todo.isEmpty()) return;
        final long my = ++kidsGen;
        try {
            kidsIo.execute(() -> {
                for (FileManagerActivity.Entry e : todo) {
                    if (my != kidsGen) return;
                    String[] l = e.f.list();
                    e.kids = l == null ? -1 : l.length;
                    FileManagerActivity.cacheKids(e.f.getAbsolutePath(), e.mod, e.kids);
                    a.ui.removeCallbacks(kidsNotify);
                    a.ui.postDelayed(kidsNotify, 200);
                }
            });
        } catch (Exception ignored) {
        }
    }

    void updateEmptyView() {
        boolean empty = a.shown.isEmpty();
        a.emptyView.setVisibility(empty ? View.VISIBLE : View.GONE);
        if (empty) {
            int msg;
            if (a.mode == FileManagerActivity.M_SEARCH) msg = R.string.fm_no_results;
            else if (a.mode == FileManagerActivity.M_FAV) msg = R.string.fm_no_favs;
            else if (a.mode == FileManagerActivity.M_CAT) msg = R.string.fm_empty_cat;
            else if (a.listDenied) msg = R.string.fm_denied;
            else msg = R.string.fm_empty;
            a.emptyView.setText(msg);
        }
    }

    private androidx.recyclerview.widget.ItemTouchHelper.SimpleCallback swipeCallback() {
        final android.graphics.Paint paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        final Drawable send = androidx.core.content.ContextCompat.getDrawable(a, R.drawable.ic_share).mutate();
        send.setTint(0xFFFFFFFF);
        final int pad = Ui.dp(a, 28);
        final int half = Ui.dp(a, 11);
        return new androidx.recyclerview.widget.ItemTouchHelper.SimpleCallback(0,
                androidx.recyclerview.widget.ItemTouchHelper.END) {
            @Override
            public boolean onMove(RecyclerView r, RecyclerView.ViewHolder a, RecyclerView.ViewHolder b) {
                return false;
            }

            @Override
            public int getSwipeDirs(RecyclerView r, RecyclerView.ViewHolder vh) {
                if (vh.getBindingAdapter() != adapter || a.pick || a.pickDir || a.saveName != null || !a.selected.isEmpty()) return 0;
                FileManagerActivity.Entry e = adapter.entryAt(vh.getBindingAdapterPosition());
                if (e == null || e.dir) return 0;
                return androidx.recyclerview.widget.ItemTouchHelper.END;
            }

            @Override
            public float getSwipeThreshold(RecyclerView.ViewHolder vh) {
                return 0.35f;
            }

            @Override
            public void onSwiped(RecyclerView.ViewHolder vh, int direction) {
                int pos = vh.getBindingAdapterPosition();
                FileManagerActivity.Entry e = pos < 0 ? null : adapter.entryAt(pos);
                if (pos >= 0) adapter.notifyItemChanged(pos);
                if (e != null) a.share(java.util.Collections.singletonList(e.f));
            }

            @Override
            public void onChildDraw(Canvas c, RecyclerView r, RecyclerView.ViewHolder vh, float dX, float dY,
                                    int state, boolean active) {
                if (state == androidx.recyclerview.widget.ItemTouchHelper.ACTION_STATE_SWIPE && dX != 0f) {
                    View v = vh.itemView;
                    paint.setColor(Ui.color(a, R.color.accent));
                    View card = v.findViewById(R.id.card);
                    float left = v.getLeft() + (card == null ? v.getPaddingLeft() : card.getLeft());
                    float right = card == null ? v.getRight() - v.getPaddingRight() : v.getLeft() + card.getRight();
                    float top = v.getTop() + (card == null ? 0 : card.getTop());
                    float bottom = card == null ? v.getBottom() : v.getTop() + card.getBottom();
                    float l = dX > 0 ? left : Math.max(left, right + dX);
                    float rt = dX > 0 ? Math.min(right, left + dX) : right;
                    if (rt > l) {
                        c.drawRect(l, top, rt, bottom, paint);
                        if (rt - l > Ui.dp(a, 56)) {
                            Drawable d = send;
                            int cx = Math.round(dX > 0 ? l + pad : rt - pad);
                            int cy = (v.getTop() + v.getBottom()) / 2;
                            d.setBounds(cx - half, cy - half, cx + half, cy + half);
                            d.draw(c);
                        }
                    }
                }
                super.onChildDraw(c, r, vh, dX, dY, state, active);
            }
        };
    }

    android.os.Bundle rowScaleUp(FileManagerActivity.Entry e) {
        try {
            if (!Fx.motion(a)) return null;
            FileAdapter.VH h = adapter.holderFor(a.rv, e.path());
            if (h == null || !h.itemView.isShown() || h.itemView.getWidth() == 0) return null;
            return android.app.ActivityOptions.makeScaleUpAnimation(h.itemView, 0, 0,
                    h.itemView.getWidth(), h.itemView.getHeight()).toBundle();
        } catch (Throwable t) {
            return null;
        }
    }

    void shutdown() {
        kidsIo.shutdownNow();
    }
}
