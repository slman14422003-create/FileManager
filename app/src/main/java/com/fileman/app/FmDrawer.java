package com.fileman.app;

import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.os.Environment;
import android.os.StatFs;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.File;
import java.util.List;
import android.view.Gravity;

final class FmDrawer {
    private final FileManagerActivity a;

    FmDrawer(FileManagerActivity a) {
        this.a = a;
    }

    private androidx.drawerlayout.widget.DrawerLayout drawerRoot;
    private View placesPanel;
    private View tabFolders, tabFav, tabHistory;
    private ImageView iconTabFolders, iconTabFav, iconTabHistory;
    private View indFolders, indFav, indHistory;
    private LinearLayout listFolders, listFav, listHistory;
    private View scrollFolders, tabFavContent, tabHistoryContent;

    void init() {
        drawerRoot = a.findViewById(R.id.drawerRoot);
        placesPanel = a.findViewById(R.id.placesPanel);
        tabFolders = a.findViewById(R.id.tabFolders);
        tabFav = a.findViewById(R.id.tabFav);
        tabHistory = a.findViewById(R.id.tabHistory);
        iconTabFolders = a.findViewById(R.id.iconTabFolders);
        iconTabFav = a.findViewById(R.id.iconTabFav);
        iconTabHistory = a.findViewById(R.id.iconTabHistory);
        indFolders = a.findViewById(R.id.indFolders);
        indFav = a.findViewById(R.id.indFav);
        indHistory = a.findViewById(R.id.indHistory);
        listFolders = a.findViewById(R.id.listFolders);
        listFav = a.findViewById(R.id.listFav);
        listHistory = a.findViewById(R.id.listHistory);
        scrollFolders = a.findViewById(R.id.scrollFolders);
        tabFavContent = a.findViewById(R.id.tabFavContent);
        tabHistoryContent = a.findViewById(R.id.tabHistoryContent);
        tabFolders.setOnClickListener(v -> selectPlacesTab(0));
        tabFav.setOnClickListener(v -> selectPlacesTab(1));
        tabHistory.setOnClickListener(v -> selectPlacesTab(2));
        a.findViewById(R.id.favEdit).setOnClickListener(v -> {
            drawerRoot.closeDrawer(placesPanel);
            a.selection.clearSelectionQuiet();
            a.mode = FileManagerActivity.M_FAV;
            a.refresh();
        });
        a.findViewById(R.id.historyClear).setOnClickListener(v -> {
            Store.clearRecentPlaces(a);
            buildHistoryTab();
        });
        drawerRoot.setDrawerLockMode(androidx.drawerlayout.widget.DrawerLayout.LOCK_MODE_LOCKED_CLOSED);
        drawerRoot.setScrimColor(0x59000000);
        placesPanel.setTranslationX(Ui.dp(a, Ui.isRtl(a) ? -8 : 8));
        drawerRoot.addDrawerListener(new androidx.drawerlayout.widget.DrawerLayout.DrawerListener() {
            @Override
            public void onDrawerSlide(View v, float slideOffset) {
            }

            @Override
            public void onDrawerOpened(View v) {
                drawerRoot.setDrawerLockMode(androidx.drawerlayout.widget.DrawerLayout.LOCK_MODE_UNLOCKED);
            }

            @Override
            public void onDrawerClosed(View v) {
                drawerRoot.setDrawerLockMode(androidx.drawerlayout.widget.DrawerLayout.LOCK_MODE_LOCKED_CLOSED);
            }

            @Override
            public void onDrawerStateChanged(int newState) {
            }
        });
    }

    void bindMenuButton(View listHeader) {
        listHeader.findViewById(R.id.btnBack).setOnClickListener(v -> {
            refreshPlacesDrawer();
            placesPanel.post(() -> drawerRoot.openDrawer(placesPanel));
        });
        ((ImageButton) listHeader.findViewById(R.id.btnBack)).setImageResource(R.drawable.ic_menu);
        listHeader.findViewById(R.id.btnBack).setContentDescription(a.getString(R.string.fm_places));
    }

    boolean isOpen() {
        return drawerRoot.isDrawerOpen(placesPanel);
    }

    void close() {
        drawerRoot.closeDrawer(placesPanel);
    }

    private void selectPlacesTab(int tab) {
        scrollFolders.setVisibility(tab == 0 ? View.VISIBLE : View.GONE);
        tabFavContent.setVisibility(tab == 1 ? View.VISIBLE : View.GONE);
        tabHistoryContent.setVisibility(tab == 2 ? View.VISIBLE : View.GONE);
        int on = Ui.color(a, R.color.accent_text);
        int off = Ui.color(a, R.color.text_hint);
        iconTabFolders.setImageTintList(ColorStateList.valueOf(tab == 0 ? on : off));
        iconTabFav.setImageTintList(ColorStateList.valueOf(tab == 1 ? on : off));
        iconTabHistory.setImageTintList(ColorStateList.valueOf(tab == 2 ? on : off));
        indFolders.setVisibility(tab == 0 ? View.VISIBLE : View.INVISIBLE);
        indFav.setVisibility(tab == 1 ? View.VISIBLE : View.INVISIBLE);
        indHistory.setVisibility(tab == 2 ? View.VISIBLE : View.INVISIBLE);
    }

    private void refreshPlacesDrawer() {
        selectPlacesTab(0);
        buildFoldersTab();
    }

    private void clearGlass(ViewGroup g) {
        float big = Ui.dp(a, 18);
        for (int i = 0; i < g.getChildCount(); i++) {
            View v = g.getChildAt(i);
            View card = v.findViewById(R.id.card);
            if (card == null && v.getBackground() == null) continue;
            boolean first = card == null || i == 0 || g.getChildAt(i - 1).findViewById(R.id.card) == null;
            boolean last = card == null || i == g.getChildCount() - 1 || g.getChildAt(i + 1).findViewById(R.id.card) == null;
            android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable();
            d.setColor(Glass.inset(a));
            float t = first ? big : 0f, b = last ? big : 0f;
            d.setCornerRadii(new float[]{t, t, t, t, b, b, b, b});
            (card == null ? v : card).setBackground(d);
        }
    }

    private void drawerGo(File dir) {
        drawerRoot.closeDrawer(placesPanel);
        a.navigate(dir);
    }

    void buildFoldersTab() {
        listFolders.removeAllViews();
        TextView head = new TextView(a);
        head.setText(R.string.places_title);
        head.setTextSize(28);
        head.setTypeface(android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD));
        head.setTextColor(Ui.color(a, R.color.text_primary));
        head.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        head.setPadding(Ui.dp(a, 20), Ui.dp(a, 14), Ui.dp(a, 20), Ui.dp(a, 10));
        listFolders.addView(head);

        volumeRow(Environment.getExternalStorageDirectory(), a.getString(R.string.fm_internal));
        for (File sd : a.sdRoots()) volumeRow(sd, Volumes.labelOf(a, sd));
        Ui.group(a, listFolders);

        LinearLayout grid = new LinearLayout(a);
        grid.setOrientation(LinearLayout.VERTICAL);
        grid.setBackgroundResource(R.drawable.bg_card);
        grid.setPadding(Ui.dp(a, 4), Ui.dp(a, 8), Ui.dp(a, 4), Ui.dp(a, 4));
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        gp.setMargins(Ui.dp(a, 12), Ui.dp(a, 12), Ui.dp(a, 12), 0);
        LinearLayout row1 = new LinearLayout(a);
        row1.addView(placeTile(R.drawable.ic_download, a.getString(R.string.fm_downloads),
                () -> drawerGo(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS))), tileParams());
        row1.addView(placeTile(R.drawable.ic_image, a.getString(Cats.titleOf(Cats.IMG)), () -> drawerCategory(Cats.IMG)), tileParams());
        row1.addView(placeTile(R.drawable.ic_video, a.getString(Cats.titleOf(Cats.VID)), () -> drawerCategory(Cats.VID)), tileParams());
        row1.addView(placeTile(R.drawable.ic_music, a.getString(Cats.titleOf(Cats.AUD)), () -> drawerCategory(Cats.AUD)), tileParams());
        LinearLayout row2 = new LinearLayout(a);
        row2.addView(placeTile(R.drawable.ic_file_text, a.getString(Cats.titleOf(Cats.DOC)), () -> drawerCategory(Cats.DOC)), tileParams());
        row2.addView(placeTile(R.drawable.ic_package, a.getString(Cats.titleOf(Cats.APK)), () -> drawerCategory(Cats.APK)), tileParams());
        row2.addView(placeTile(R.drawable.ic_archive, a.getString(Cats.titleOf(Cats.ARC)), () -> drawerCategory(Cats.ARC)), tileParams());
        row2.addView(placeTile(R.drawable.ic_clock, a.getString(Cats.titleOf(Cats.RECENT)), () -> drawerCategory(Cats.RECENT)), tileParams());
        grid.addView(row1);
        grid.addView(row2);
        listFolders.addView(grid, gp);

        int shownFavs = 0;
        for (String p : Store.favorites(a)) {
            File fav = new File(p);
            if (!fav.exists()) continue;
            if (shownFavs == 0) listFolders.addView(Ui.sectionTitle(a, a.getString(Cats.titleOf(Cats.FAV))));
            listFolders.addView(Ui.rowView(a, listFolders, new Row(R.drawable.ic_star, false, fav.getName(), null, false, false),
                    v -> drawerGo(fav.isDirectory() ? fav : fav.getParentFile())));
            if (++shownFavs == 5) break;
        }
        int shownRecent = 0;
        for (String p : Store.recentPlaces(a)) {
            File dir = new File(p);
            if (!dir.isDirectory() || dir.equals(a.cur)) continue;
            if (shownRecent == 0) listFolders.addView(Ui.sectionTitle(a, a.getString(R.string.places_recent_folders)));
            listFolders.addView(Ui.rowView(a, listFolders, new Row(R.drawable.ic_folder, false, dir.getName(), null, false, false),
                    v -> drawerGo(dir)));
            if (++shownRecent == 3) break;
        }

        listFolders.addView(Ui.sectionTitle(a, a.getString(R.string.home_tools)));
        listFolders.addView(Ui.rowView(a, listFolders,
                new Row(R.drawable.ic_chart, false, a.getString(R.string.home_analysis), null, false, false),
                v -> {
                    drawerRoot.closeDrawer(placesPanel);
                    a.startActivity(new Intent(a, StorageActivity.class));
                }));
        listFolders.addView(Ui.rowView(a, listFolders,
                new Row(R.drawable.ic_archive, false, a.getString(R.string.fm_largest), null, false, false),
                v -> {
                    drawerRoot.closeDrawer(placesPanel);
                    a.selection.clearSelectionQuiet();
                    a.mode = FileManagerActivity.M_LARGEST;
                    a.refresh();
                }));
        Ui.group(a, listFolders);
        clearGlass(listFolders);
    }

    private LinearLayout.LayoutParams tileParams() {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    }

    private View placeTile(int icon, String label, final Runnable open) {
        LinearLayout tile = new LinearLayout(a);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER_HORIZONTAL);
        tile.setPadding(Ui.dp(a, 2), Ui.dp(a, 4), Ui.dp(a, 2), Ui.dp(a, 8));
        ImageView iv = new ImageView(a);
        iv.setImageResource(icon);
        iv.setImageTintList(android.content.res.ColorStateList.valueOf(Ui.color(a, R.color.accent_text)));
        iv.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        iv.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        int pad = Ui.dp(a, 12);
        iv.setPadding(pad, pad, pad, pad);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Ui.color(a, R.color.accent_soft));
        bg.setCornerRadius(Ui.dp(a, 14));
        iv.setBackground(bg);
        tile.addView(iv, new LinearLayout.LayoutParams(Ui.dp(a, 48), Ui.dp(a, 48)));
        TextView t = new TextView(a);
        t.setText(label);
        t.setTextSize(11.5f);
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.setGravity(Gravity.CENTER);
        t.setTextColor(Ui.color(a, R.color.text_primary));
        t.setPadding(0, Ui.dp(a, 5), 0, 0);
        tile.addView(t, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        Ui.press(a, tile);
        tile.setOnClickListener(v -> open.run());
        return tile;
    }

    private void drawerCategory(String key) {
        drawerRoot.closeDrawer(placesPanel);
        a.selection.clearSelectionQuiet();
        a.mode = FileManagerActivity.M_CAT;
        a.catKey = key;
        a.cur = a.defaultRoot();
        a.refresh();
    }

    private void volumeRow(final File root, String label) {
        Row r = new Row(R.drawable.ic_drive, false, label, null, false, false);
        try {
            StatFs st = new StatFs(root.getAbsolutePath());
            long total = st.getTotalBytes();
            long used = Math.max(0, total - st.getAvailableBytes());
            if (total <= 0) throw new IllegalStateException();
            int pct = (int) Math.round(used * 100.0 / total);
            r.badge(a.getString(R.string.home_used_pct, pct), Ui.color(a, pct > 90 ? R.color.bad : R.color.accent_text));
        } catch (Exception ignored) {
        }
        listFolders.addView(Ui.rowView(a, listFolders, r, v -> drawerGo(root)));
    }

    private void buildHistoryTab() {
        listHistory.removeAllViews();
        List<String> recent = Store.recentPlaces(a);
        if (recent.isEmpty()) {
            listHistory.addView(Ui.body(a, a.getString(R.string.places_no_history), 14, R.color.text_hint));
            return;
        }
        for (final String p : recent) {
            File f = new File(p);
            if (!f.isDirectory()) continue;
            listHistory.addView(Ui.rowView(a, listHistory,
                    new Row(R.drawable.ic_folder, false, f.getName(), f.getParent(), false, false),
                    v -> drawerGo(f)));
        }
        Ui.group(a, listHistory);
    }
}
