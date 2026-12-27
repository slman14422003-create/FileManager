package com.fileman.app;

import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.Settings;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;

public class ShareActivity extends BaseActivity {
    private LinearLayout content;
    private boolean tapBanner;
    private boolean built;
    private View hero;
    private TextView heroChip;

    static String deviceName(Context c) {
        String d = Store.strPref(c, "share_name", "");
        if (d.trim().isEmpty()) {
            String m = Build.MODEL == null ? "" : Build.MODEL;
            d = m.isEmpty() ? "Android" : m;
        }
        return d;
    }

    static File receiveDir(Context c) {
        String d = Store.strPref(c, "share_dir", "");
        if (!d.isEmpty()) return new File(d);
        return new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "FileManager-Share");
    }

    static int streams(Context c) {
        return Math.max(1, Math.min(8, Store.intPref(c, "share_streams", 4)));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_detail);
        useGroupedBackground();
        ((TextView) findViewById(R.id.title)).setText(R.string.sh_title);
        TextView sub = findViewById(R.id.subtitle);
        sub.setText(R.string.sh_sub);
        findViewById(R.id.btnRefresh).setVisibility(View.GONE);
        findViewById(R.id.loading).setVisibility(View.INVISIBLE);
        findViewById(R.id.btnBack).setOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());
        content = findViewById(R.id.content);
        hero = buildHero();
        content.addView(hero);
        Ui.autoGroup(this, content);
        tapBanner = getIntent() != null && getIntent().getBooleanExtra("tap", false);
        build(true);
    }

    @Override
    protected void onResume() {
        super.onResume();
        showHero();
        if (built) build(false);
    }

    private void showHero() {
        if (hero == null) return;
        hero.animate().cancel();
        hero.setAlpha(1f);
        hero.setTranslationY(0f);
        hero.setVisibility(View.VISIBLE);
        if (heroChip != null) heroChip.setText(deviceName(this));
    }

    @Override
    protected int tapMode() {
        return TapShare.AUTO;
    }

    @Override
    protected void onTapPeer() {
        TapShare.ripple(this);
        Fx.done(content);
        tapBanner = true;
        build(false);
    }

    private int side() {
        return ShareUi.side(this);
    }

    private View buildHero() {
        LinearLayout col = ShareUi.column(this, 14);
        heroChip = ShareUi.chip(this, R.drawable.ic_phone, deviceName(this));
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(-2, -2);
        cl.bottomMargin = Ui.dp(this, 12);
        col.addView(heroChip, cl);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        View send = ShareUi.tile(this, AirView.SEND, R.drawable.ic_send_up, R.string.sh_send_title, R.string.sh_send_row_sub,
                v -> go(new Intent(this, ShareSendActivity.class)));
        View recv = ShareUi.tile(this, AirView.RECEIVE, R.drawable.ic_receive_down, R.string.sh_recv_title, R.string.sh_recv_row_sub,
                v -> go(new Intent(this, ShareReceiveActivity.class)));
        LinearLayout.LayoutParams l1 = new LinearLayout.LayoutParams(0, -2, 1f);
        l1.setMarginEnd(Ui.dp(this, 6));
        LinearLayout.LayoutParams l2 = new LinearLayout.LayoutParams(0, -2, 1f);
        l2.setMarginStart(Ui.dp(this, 6));
        row.addView(send, l1);
        row.addView(recv, l2);
        col.addView(row, new LinearLayout.LayoutParams(-1, -2));
        FrameLayout stage = ShareUi.stage(this, ShareUi.SEND, col);
        return stage;
    }

    private void go(Intent i) {
        startActivity(i);
        if (!Store.reduceMotion(this)) overridePendingTransition(R.anim.share_zoom_in, R.anim.share_hold);
    }

    private void build(boolean animate) {
        built = true;
        for (int i = content.getChildCount() - 1; i >= 0; i--) {
            if (content.getChildAt(i) != hero) content.removeViewAt(i);
        }
        if (tapBanner) {
            TextView banner = Ui.noteCard(this, getString(R.string.tap_detected), R.color.ok);
            content.addView(banner, 0);
            Ui.successPop(banner);
        }
        showHero();

        String stats = statsLine();
        if (stats != null) content.addView(Ui.footer(this, stats));

        content.addView(Ui.footer(this, getString(R.string.sh_hub_note)));

        content.addView(Ui.sectionTitle(this, getString(R.string.sh_more_ways)));
        LinearLayout ways = new LinearLayout(this);
        ways.setOrientation(LinearLayout.VERTICAL);
        ways.addView(Ui.rowView(this, ways, new Row(R.drawable.ic_quick_share, true, getString(R.string.sx_m_quick),
                getString(R.string.sh_quick_row_sub), false, true),
                v -> go(new Intent(this, ShareSendActivity.class).putExtra("quick", true))));
        final Ui.Toggle tap = Ui.toggle(this, ways, R.string.tap_title, R.string.tap_sub, TapShare.enabled(this));
        tap.withIcon(R.drawable.ic_nfc);
        tap.onChange((b, on) -> tapToggled(tap, on));
        ways.addView(tap.view);
        Ui.group(this, ways);
        content.addView(ways);

        content.addView(Ui.sectionTitle(this, getString(R.string.sh_settings)));
        LinearLayout set = new LinearLayout(this);
        set.setOrientation(LinearLayout.VERTICAL);
        set.addView(Ui.rowView(this, set, new Row(R.drawable.ic_phone, false, getString(R.string.sh_dev_name),
                deviceName(this), false, true), v -> editName()));
        set.addView(Ui.rowView(this, set, new Row(R.drawable.ic_folder, false, getString(R.string.sh_save_to),
                receiveDir(this).getAbsolutePath(), false, true), v -> editDir()));
        set.addView(Ui.rowView(this, set, new Row(R.drawable.ic_timer, false, getString(R.string.sh_streams),
                getString(R.string.sh_streams_sub, streams(this)), false, true), v -> pickStreams()));
        Ui.group(this, set);
        content.addView(set);
        content.addView(Ui.footer(this, getString(R.string.sh_streams_hint)));

        if (animate) {
            for (int i = content.indexOfChild(hero) + 1; i < Math.min(content.getChildCount(), 9); i++) Ui.enter(content.getChildAt(i), i);
        } else {
            for (int i = content.indexOfChild(hero) + 1; i < content.getChildCount(); i++) {
                View row = content.getChildAt(i);
                row.animate().cancel();
                row.setAlpha(1f);
                row.setTranslationY(0f);
            }
        }
        tapRefresh();
    }

    private String statsLine() {
        int n = ShareSmart.count(this);
        if (n <= 0) return null;
        long sp = ShareSmart.speed(this);
        if (sp <= 0) return getString(R.string.sm_stats_n, n, Fmt.size(ShareSmart.totalBytes(this)));
        return getString(R.string.sm_stats, n, Fmt.size(ShareSmart.totalBytes(this)), Fmt.size(sp) + "/s");
    }

    /** Starts or stops the NFC session of the screen that owns the toggle right away. */
    private static void refreshTap(Context c) {
        while (c instanceof android.content.ContextWrapper) {
            if (c instanceof BaseActivity) {
                ((BaseActivity) c).tapRefresh();
                return;
            }
            c = ((android.content.ContextWrapper) c).getBaseContext();
        }
    }

    static void tapToggled(final Ui.Toggle tap, boolean on) {
        Context c = tap.view.getContext();
        if (!on) {
            TapShare.setEnabled(c, false);
            refreshTap(c);
            return;
        }
        if (!TapShare.supported(c)) {
            Flash.auto(c, R.string.tap_unsupported);
            tap.onChange(null);
            tap.setChecked(false);
            tap.onChange((b, v) -> tapToggled(tap, v));
            return;
        }
        TapShare.setEnabled(c, true);
        refreshTap(c);   // the session only started on resume before, so a fresh toggle did nothing until the screen was reopened
        if (TapShare.nfcOn(c)) Flash.auto(c, R.string.tap_ready);
        if (!TapShare.nfcOn(c)) {
            new Dlg(c).setTitle(R.string.tap_nfc_off_title).setMessage(R.string.tap_nfc_off)
                    .setPositiveButton(R.string.tap_open_nfc, (d, w) -> {
                        try {
                            c.startActivity(new Intent(Settings.ACTION_NFC_SETTINGS));
                        } catch (Exception e) {
                            try {
                                c.startActivity(new Intent(Settings.ACTION_WIRELESS_SETTINGS));
                            } catch (Exception ignored) {
                            }
                        }
                    })
                    .setNegativeButton(R.string.cancel, null)
                    .show();
        }
    }

    private void editName() {
        final EditText e = Ui.edit(this, getString(R.string.sh_dev_name), deviceName(this));
        new Dlg(this).setTitle(R.string.sh_dev_name).setView(Ui.block(this, e))
                .setPositiveButton(R.string.ok, (d, w) -> {
                    Store.setStrPref(this, "share_name", e.getText().toString().trim());
                    build(false);
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void editDir() {
        final EditText e = Ui.edit(this, getString(R.string.sh_save_to), receiveDir(this).getAbsolutePath());
        new Dlg(this).setTitle(R.string.sh_save_to).setView(Ui.block(this, e))
                .setPositiveButton(R.string.ok, (d, w) -> {
                    String v = e.getText().toString().trim();
                    Store.setStrPref(this, "share_dir", v.startsWith("/") ? v : "");
                    build(false);
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void pickStreams() {
        final int[] v = {1, 2, 4, 6, 8};
        String[] t = new String[v.length];
        for (int i = 0; i < v.length; i++) t[i] = String.valueOf(v[i]);
        new Dlg(this).setTitle(R.string.sh_streams).setItems(t, (d, w) -> {
            Store.setIntPref(this, "share_streams", v[w]);
            build(false);
        }).show();
    }
}
