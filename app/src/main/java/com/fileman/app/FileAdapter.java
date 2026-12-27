package com.fileman.app;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.LayerDrawable;
import android.view.HapticFeedbackConstants;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.dynamicanimation.animation.DynamicAnimation;
import androidx.dynamicanimation.animation.SpringForce;
import androidx.recyclerview.widget.ConcatAdapter;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/** Rows of the main file list. Items are immutable snapshots (FileManagerActivity.Entry#snap), diffed by path. */
final class FileAdapter extends ListAdapter<FileManagerActivity.Entry, FileAdapter.VH> {
    interface Host {
        void onRowClick(FileManagerActivity.Entry live);

        void onRowLongClick(FileManagerActivity.Entry live, View row);

        Bitmap thumb(String key);

        void loadThumb(FileManagerActivity.Entry e, int type, ImageView thumb, ImageView icon);

        void cancelThumb(ImageView thumb);

        boolean scrolling();
    }

    static final int P_SEL = 1, P_KIDS = 2, P_CORNER = 4;

    private static final DiffUtil.ItemCallback<FileManagerActivity.Entry> DIFF =
            new DiffUtil.ItemCallback<FileManagerActivity.Entry>() {
                @Override
                public boolean areItemsTheSame(@NonNull FileManagerActivity.Entry a, @NonNull FileManagerActivity.Entry b) {
                    return a.path().equals(b.path());
                }

                private boolean stable(FileManagerActivity.Entry a, FileManagerActivity.Entry b) {
                    return a.name.equals(b.name) && a.size == b.size && a.mod == b.mod && a.dir == b.dir
                            && a.pinned == b.pinned && a.favorite == b.favorite && a.hidden == b.hidden
                            && a.withParent == b.withParent;
                }

                @Override
                public boolean areContentsTheSame(@NonNull FileManagerActivity.Entry a, @NonNull FileManagerActivity.Entry b) {
                    return stable(a, b) && a.selected == b.selected && a.kidsSnap == b.kidsSnap;
                }

                @Override
                public Object getChangePayload(@NonNull FileManagerActivity.Entry a, @NonNull FileManagerActivity.Entry b) {
                    if (!stable(a, b)) return null;
                    int m = 0;
                    if (a.selected != b.selected) m |= P_SEL;
                    if (a.kidsSnap != b.kidsSnap) m |= P_KIDS;
                    return m == 0 ? null : Integer.valueOf(m);
                }
            };

    static final class VH extends RecyclerView.ViewHolder {
        final View card, iconBox, textBox;
        final ImageView icon, thumb;
        final TextView title, sub, date;
        final View pin, fav;
        final ImageView check;
        boolean checkOn;
        String dateRaw = "";
        final Drawable[] bg = new Drawable[8];
        int shapeIdx = -1, iconRes, chipArgb;
        boolean chipSet;
        String path;
        android.animation.ValueAnimator flash;

        VH(View v) {
            super(v);
            card = v.findViewById(R.id.card);
            icon = v.findViewById(R.id.icon);
            thumb = v.findViewById(R.id.thumb);
            title = v.findViewById(R.id.title);
            sub = v.findViewById(R.id.sub);
            date = v.findViewById(R.id.date);
            pin = v.findViewById(R.id.pin);
            fav = v.findViewById(R.id.fav);
            check = (ImageView) v.findViewById(R.id.check);
            iconBox = (View) icon.getParent();
            textBox = (View) title.getParent();
        }
    }

    private final Context ctx;
    private final Host host;
    private RecyclerView attached;
    private String hlPath;

    FileAdapter(Context ctx, Host host) {
        super(DIFF);
        this.ctx = ctx;
        this.host = host;
        setHasStableIds(true);
    }

    @Override
    public long getItemId(int position) {
        return getItem(position).id;
    }

    @Override
    public void onAttachedToRecyclerView(@NonNull RecyclerView rv) {
        attached = rv;
    }

    @Override
    public void onDetachedFromRecyclerView(@NonNull RecyclerView rv) {
        if (attached == rv) attached = null;
    }

    /** The live entry behind a row, or null. */
    FileManagerActivity.Entry entryAt(int pos) {
        List<FileManagerActivity.Entry> l = getCurrentList();
        return pos >= 0 && pos < l.size() ? l.get(pos).base : null;
    }

    /** The bound row of a path if it is on screen. */
    VH holderFor(RecyclerView rv, String path) {
        for (int i = 0; i < rv.getChildCount(); i++) {
            RecyclerView.ViewHolder h = rv.getChildViewHolder(rv.getChildAt(i));
            if (h instanceof VH && path.equals(((VH) h).path)) return (VH) h;
        }
        return null;
    }

    /** Submits a new list; once the diff is applied the corner shapes of the edge rows are refreshed. */
    void submit(List<FileManagerActivity.Entry> list, Runnable after) {
        submitList(list, () -> {
            int n = getItemCount();
            if (n > 0) {
                notifyItemChanged(0, P_CORNER);
                if (n > 1) notifyItemChanged(n - 1, P_CORNER);
                sweepShapes(n);
            }
            if (after != null) after.run();
        });
    }

    /** Rows that moved or lost a neighbour keep their old corners until rebound: fix the visible ones. */
    private void sweepShapes(int n) {
        RecyclerView rv = attached;
        if (rv == null) return;
        for (int i = 0; i < rv.getChildCount(); i++) {
            RecyclerView.ViewHolder h = rv.getChildViewHolder(rv.getChildAt(i));
            if (!(h instanceof VH)) continue;
            int p = h.getBindingAdapterPosition();
            if (p >= 0 && p < n) applyShape((VH) h, getItem(p).selected, p);
        }
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_file, parent, false);
        final VH h = new VH(v);
        Ui.press(ctx, v);
        h.thumb.setBackground(Ui.outlineBox(ctx, Ui.dp(ctx, 8)));
        h.thumb.setClipToOutline(true);
        v.setOnClickListener(x -> {
            FileManagerActivity.Entry e = entryAt(h.getBindingAdapterPosition());
            if (e != null) host.onRowClick(e);
        });
        v.setOnLongClickListener(x -> {
            FileManagerActivity.Entry e = entryAt(h.getBindingAdapterPosition());
            if (e == null) return false;
            x.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            host.onRowLongClick(e, x);
            return true;
        });
        return h;
    }

    @Override
    public void onViewRecycled(@NonNull VH h) {
        stopFlash(h);
        Fx.cancel(h.check);
        host.cancelThumb(h.thumb);
        h.thumb.animate().cancel();
        h.thumb.setTag(null);
    }

    @Override
    public void onBindViewHolder(@NonNull VH h, int pos, @NonNull List<Object> payloads) {
        if (payloads.isEmpty()) {
            onBindViewHolder(h, pos);
            return;
        }
        int mask = 0;
        for (Object o : payloads) {
            if (o instanceof Integer) {
                mask |= (Integer) o;
            } else {
                onBindViewHolder(h, pos);
                return;
            }
        }
        FileManagerActivity.Entry e = getItem(pos);
        if ((mask & P_SEL) != 0) {
            boolean was = h.check.getVisibility() == View.VISIBLE && h.checkOn;
            bindCheck(h, e.selected);
            if (e.selected && !was) popCheck(h.check);
            applyShape(h, e.selected, pos);
        }
        if ((mask & P_KIDS) != 0) bindSub(h, e);
        if ((mask & P_CORNER) != 0) applyShape(h, e.selected, pos);
    }

    @Override
    public void onBindViewHolder(@NonNull VH h, int pos) {
        final FileManagerActivity.Entry e = getItem(pos);
        final String path = e.path();
        h.path = path;
        stopFlash(h);
        Fx.cancel(h.check);
        h.check.setScaleX(1f);
        h.check.setScaleY(1f);
        h.thumb.animate().cancel();
        h.thumb.setAlpha(1f);
        int type = FileManagerActivity.typeOf(e);
        int iconRes = FileManagerActivity.iconFor(type);
        if (h.iconRes != iconRes) {
            h.iconRes = iconRes;
            h.icon.setImageResource(iconRes);
        }
        int chip = Ui.color(ctx, e.dir ? R.color.info : FileManagerActivity.chipColorFor(type));
        if (!h.chipSet || h.chipArgb != chip) {
            h.chipSet = true;
            h.chipArgb = chip;
            Ui.iconChip(ctx, h.icon, chip);
            android.graphics.drawable.GradientDrawable square = new android.graphics.drawable.GradientDrawable();
            square.setColor(chip);
            square.setCornerRadius(Ui.dp(ctx, 10));
            h.icon.setBackground(square);
            int in = Ui.dp(ctx, 9);
            h.icon.setPadding(in, in, in, in);
        }
        h.thumb.setTag(path);
        boolean thumbable = type == Cats.T_IMG || type == Cats.T_APK || type == Cats.T_VID;
        if (thumbable && e.thumbKey == null) e.thumbKey = path + "|" + e.mod;
        Bitmap cached = thumbable ? host.thumb(e.thumbKey) : null;
        if (cached != null) {
            h.thumb.setImageBitmap(cached);
            h.thumb.setVisibility(View.VISIBLE);
            h.icon.setVisibility(View.INVISIBLE);
        } else {
            h.thumb.setVisibility(View.GONE);
            h.icon.setVisibility(View.VISIBLE);
            host.cancelThumb(h.thumb);
            if (thumbable && !host.scrolling()) host.loadThumb(e, type, h.thumb, h.icon);   // while flinging the list loads on idle
        }
        h.title.setText(e.name);
        bindSub(h, e);
        int dg = Fmt.dateGen();
        if (e.dateStr == null || e.dateGen != dg) {
            e.dateStr = Fmt.date(e.mod);
            e.dateGen = dg;
        }
        h.dateRaw = e.dateStr;
        h.date.setText(h.sub.length() > 0 ? "\u00b7 " + e.dateStr : e.dateStr);   // one quiet line: size, dot, date
        h.pin.setVisibility(e.pinned ? View.VISIBLE : View.GONE);
        h.fav.setVisibility(e.favorite ? View.VISIBLE : View.GONE);
        bindCheck(h, e.selected);
        float a = e.hidden ? 0.6f : 1f;
        h.iconBox.setAlpha(a);
        h.textBox.setAlpha(a);
        applyShape(h, e.selected, pos);
        if (path.equals(hlPath)) {
            hlPath = null;
            h.itemView.post(() -> flash(h));
        }
    }

    private boolean selMode;
    private android.graphics.drawable.Drawable.ConstantState selOnState;
    private int selOnColor;

    /** Selection mode shows an empty ring at the start of every row, like the Files app; a chosen row fills it. */
    void setSelectionMode(boolean on) {
        if (selMode == on) return;
        selMode = on;
        int n = getItemCount();
        if (n > 0) notifyItemRangeChanged(0, n, P_SEL);
    }

    private void bindCheck(VH h, boolean selected) {
        if (!selMode && !selected) {
            h.check.setVisibility(View.GONE);
            h.checkOn = false;
            return;
        }
        h.check.setVisibility(View.VISIBLE);
        if (selected) {
            int accent = Ui.color(ctx, R.color.accent);
            if (selOnState == null || selOnColor != accent) {
                android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
                g.setShape(android.graphics.drawable.GradientDrawable.OVAL);
                g.setColor(accent);
                android.graphics.drawable.Drawable tick = androidx.core.content.ContextCompat.getDrawable(ctx, R.drawable.ic_sel_tick);
                android.graphics.drawable.LayerDrawable ld = new android.graphics.drawable.LayerDrawable(
                        new android.graphics.drawable.Drawable[]{g, tick});
                selOnState = ld.getConstantState();
                selOnColor = accent;
            }
            h.check.setImageDrawable(selOnState.newDrawable().mutate());
        } else {
            h.check.setImageResource(R.drawable.ic_sel_off);
        }
        h.checkOn = selected;
    }

    /** The check mark of a newly selected row pops from 0.6 to 1 on a spring. */
    private void popCheck(View check) {
        if (!Fx.motion(ctx)) {
            check.setScaleX(1f);
            check.setScaleY(1f);
            return;
        }
        check.setScaleX(0.6f);
        check.setScaleY(0.6f);
        Fx.spring(check, DynamicAnimation.SCALE_X, 1f, 0f, SpringForce.STIFFNESS_MEDIUM, 0.6f);
        Fx.spring(check, DynamicAnimation.SCALE_Y, 1f, 0f, SpringForce.STIFFNESS_MEDIUM, 0.6f);
    }

    /**
     * Scrolls to the row of {@code path} (only as far as needed) and flashes its background in accent_soft,
     * fading out over 900ms. Returns false while the row is not in the list yet, so the caller can try again
     * after the next list update.
     */
    boolean highlight(String path) {
        RecyclerView rv = attached;
        if (rv == null || path == null) return false;
        List<FileManagerActivity.Entry> l = getCurrentList();
        int idx = -1;
        for (int i = 0; i < l.size(); i++) {
            if (path.equals(l.get(i).path())) {
                idx = i;
                break;
            }
        }
        if (idx < 0) return false;
        hlPath = path;
        VH h = holderFor(rv, path);
        if (h != null && h.itemView.getTop() >= 0 && h.itemView.getBottom() <= rv.getHeight()) {
            hlPath = null;
            flash(h);
            return true;
        }
        int pos = idx + headerCount(rv);
        RecyclerView.LayoutManager lm = rv.getLayoutManager();
        if (lm instanceof LinearLayoutManager) {
            LinearLayoutManager ll = (LinearLayoutManager) lm;
            int first = ll.findFirstVisibleItemPosition();
            int last = ll.findLastVisibleItemPosition();
            boolean near = first >= 0 && pos >= first - 15 && pos <= last + 15;
            if (near && Fx.motion(ctx)) rv.smoothScrollToPosition(pos);
            else rv.scrollToPosition(pos);
        } else {
            rv.scrollToPosition(pos);
        }
        return true;   // the flash starts when the row is bound
    }

    /** Number of rows of the adapters placed before this one in a ConcatAdapter (the scrolling header). */
    private int headerCount(RecyclerView rv) {
        try {
            RecyclerView.Adapter<?> top = rv.getAdapter();
            if (!(top instanceof ConcatAdapter)) return 0;
            int n = 0;
            for (RecyclerView.Adapter<? extends RecyclerView.ViewHolder> x : ((ConcatAdapter) top).getAdapters()) {
                if (x == this) return n;
                n += x.getItemCount();
            }
        } catch (Throwable ignored) {
        }
        return 0;
    }

    private void flash(final VH h) {
        long d = Fx.dur(ctx, 900L);
        int p = h.getBindingAdapterPosition();
        if (d <= 0 || p < 0 || p >= getItemCount() || !path(h, p)) return;
        stopFlash(h);
        FileManagerActivity.Entry e = getItem(p);
        boolean first = p == 0;
        boolean last = p == getItemCount() - 1;
        float big = Ui.dp(ctx, 12);
        float top = first ? big : 0f;
        float bottom = last ? big : 0f;
        android.graphics.drawable.GradientDrawable fill = new android.graphics.drawable.GradientDrawable();
        fill.setColor(Ui.color(ctx, R.color.accent_soft));
        fill.setCornerRadii(new float[]{top, top, top, top, bottom, bottom, bottom, bottom});
        Drawable base = Ui.rowBackground(ctx, h.card, first, last, e.selected ? R.color.accent_soft : R.color.surface);
        h.card.setBackground(new LayerDrawable(new Drawable[]{base, fill}));
        ValueAnimator va = ValueAnimator.ofInt(255, 0);
        va.setDuration(d);
        va.setInterpolator(Motion.EASE);
        va.addUpdateListener(a -> fill.setAlpha((int) a.getAnimatedValue()));
        va.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator a) {
                if (h.flash == a) h.flash = null;
                h.shapeIdx = -1;
                int q = h.getBindingAdapterPosition();
                if (q >= 0 && q < getItemCount()) applyShape(h, getItem(q).selected, q);
            }
        });
        h.flash = va;
        va.start();
    }

    private boolean path(VH h, int p) {
        return h.path != null && h.path.equals(getItem(p).path());
    }

    private void stopFlash(VH h) {
        ValueAnimator f = h.flash;
        h.flash = null;
        if (f != null) f.cancel();
    }

    private void bindSub(VH h, FileManagerActivity.Entry e) {
        StringBuilder sub = new StringBuilder();
        if (e.dir) {
            int k = e.kidsSnap;
            if (k != FileManagerActivity.KIDS_UNKNOWN) {   // no number until the background count arrives
                sub.append(k < 0 ? ctx.getString(R.string.fm_unreadable)
                        : ctx.getResources().getQuantityString(R.plurals.fm_items_n, k, k));
            }
        } else {
            if (e.sizeStr == null) e.sizeStr = Fmt.size(e.size);
            sub.append(e.sizeStr);
        }
        if (e.withParent) {
            File p = e.f.getParentFile();
            if (p != null) {
                if (sub.length() > 0) sub.append(" \u00b7 ");
                String root = android.os.Environment.getExternalStorageDirectory().getAbsolutePath();
                String where = p.getAbsolutePath();
                if (where.equals(root)) sub.setLength(Math.max(0, sub.length() - 3));   // at the top level: nothing to add
                else sub.append(where.startsWith(root + "/") ? where.substring(root.length() + 1) : where);
            }
        }
        h.sub.setText(sub.toString());
        h.sub.setMaxWidth(e.withParent ? Integer.MAX_VALUE : Ui.dp(ctx, 180));
        h.date.setVisibility(e.withParent ? View.GONE : View.VISIBLE);
        // one quiet line: "size \u00b7 date"
        h.date.setText(sub.length() > 0 && h.dateRaw.length() > 0 ? "\u00b7 " + h.dateRaw : h.dateRaw);
    }

    /** Corner shape from the position; the drawables (first, last, middle, only; plain and selected) are built once per row view. */
    private void applyShape(VH h, boolean sel, int pos) {
        boolean first = pos == 0;
        boolean last = pos == getItemCount() - 1;
        int idx = (first ? 1 : 0) + (last ? 2 : 0) + (sel ? 4 : 0);
        if (h.shapeIdx == idx) return;
        Drawable d = h.bg[idx];
        if (d == null) {
            d = Ui.rowBackground(ctx, h.card, first, last, sel ? R.color.accent_soft : R.color.surface);
            h.bg[idx] = d;
        }
        h.shapeIdx = idx;
        h.card.setBackground(d);
        d.jumpToCurrentState();
    }

    /** Scrolling header views (title, search, path, banners) that sit above the rows inside the same RecyclerView. */
    static final class Header extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        private final Context ctx;
        private final ArrayList<View> views = new ArrayList<>();
        private final ArrayList<Integer> types = new ArrayList<>();
        private int nextType = 1;

        Header(Context ctx) {
            this.ctx = ctx;
            setHasStableIds(true);
        }

        void add(View v) {
            if (views.contains(v)) return;
            views.add(v);
            types.add(nextType++);
            notifyItemInserted(views.size() - 1);
        }

        void remove(View v) {
            int i = views.indexOf(v);
            if (i < 0) return;
            views.remove(i);
            types.remove(i);
            notifyItemRemoved(i);
        }

        @Override
        public int getItemCount() {
            return views.size();
        }

        @Override
        public long getItemId(int position) {
            return types.get(position);
        }

        @Override
        public int getItemViewType(int position) {
            return types.get(position);
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            int i = types.indexOf(viewType);
            View v = views.get(Math.max(0, i));
            if (v.getParent() instanceof ViewGroup) ((ViewGroup) v.getParent()).removeView(v);
            FrameLayout box = new FrameLayout(ctx);
            box.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            box.addView(v, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            return new RecyclerView.ViewHolder(box) {
            };
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        }
    }
}
