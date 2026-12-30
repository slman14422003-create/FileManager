package com.fileman.app;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

public class SettingsActivity extends BaseActivity {
    private LinearLayout content;

    private final androidx.activity.result.ActivityResultLauncher<Intent> treePick = registerForActivityResult(
            new androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult(), r -> {
                Intent d = r.getData();
                android.net.Uri u = r.getResultCode() == RESULT_OK && d != null ? d.getData() : null;
                if (u == null) return;
                if (SaveTarget.keep(this, u)) {
                    Flash.auto(this, R.string.dl_picked, getString(R.string.dl_picked, SaveTarget.treeLabel(u)));
                } else {
                    Flash.auto(this, R.string.dl_pick_failed);
                }
                render();
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (savedInstanceState != null) page = savedInstanceState.getInt("settings_page", P_ROOT);
        setContentView(R.layout.activity_detail);
        useGroupedBackground();
        ((TextView) findViewById(R.id.title)).setText(R.string.settings);
        ((TextView) findViewById(R.id.subtitle)).setText(R.string.settings_sub);
        findViewById(R.id.btnBack).setOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());
        getOnBackPressedDispatcher().addCallback(this, new androidx.activity.OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (page != P_ROOT) open(P_ROOT);
                else finish();
            }
        });
        findViewById(R.id.btnRefresh).setVisibility(View.GONE);
        content = findViewById(R.id.content);
        scrollHeaderWithContent();
        Ui.autoGroup(this, content);
    }

    private void scrollHeaderWithContent() {
        View header = (View) findViewById(R.id.btnBack).getParent();
        ViewGroup column = (ViewGroup) header.getParent();
        android.widget.ScrollView scroller = (android.widget.ScrollView) content.getParent();
        column.removeView(header);
        scroller.removeView(content);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.addView(header, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        page.addView(content, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        scroller.addView(page, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (!signature().equals(renderedSig)) render();
    }

    @Override
    protected void onResume() {
        super.onResume();
        String sig = signature();
        if (sig.equals(renderedSig)) return;
        renderedSig = sig;
        render();
    }

    private String renderedSig;

    private String signature() {
        return page + "|" + Store.motionLevel(this) + "|" + Store.language(this) + "|" + Store.themeMode(this) + "|" + Appearance.current(this).name + "|"
                + Store.showHidden(this) + "|" + Store.vaultBtn(this) + "|" + Assistant.enabled(this) + "|" + Blur.enabled(this) + "|"
                + SaveTarget.label(this) + "|" + DisplaySize.level(this) + "|"
                + getResources().getConfiguration().toString().hashCode();
    }

    private String languageName() {
        String v = Store.language(this);
        if ("ar".equals(v)) return getString(R.string.lang_ar);
        if ("en".equals(v)) return getString(R.string.lang_en);
        return getString(R.string.lang_system);
    }

    private static final int P_ROOT = 0, P_APPEAR = 1, P_SECURITY = 2, P_FILES = 3, P_SYSTEM = 4;
    private int page = P_ROOT;

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("settings_page", page);
    }

    private void open(int p) {
        page = p;
        renderedSig = null;
        render();
        Motion.pageIn(content, p != P_ROOT);
        View sc = (View) content.getParent().getParent();
        if (sc instanceof android.widget.ScrollView) sc.scrollTo(0, 0);
    }

    private void render() {
        renderedSig = signature();
        content.removeAllViews();
        TextView title = findViewById(R.id.title);
        TextView sub = findViewById(R.id.subtitle);
        switch (page) {
            case P_APPEAR:
                title.setText(R.string.set_cat_appearance);
                sub.setVisibility(View.GONE);
                renderAppearance();
                break;
            case P_SECURITY:
                title.setText(R.string.set_cat_security);
                sub.setVisibility(View.GONE);
                renderSecurity();
                break;
            case P_FILES:
                title.setText(R.string.set_cat_files);
                sub.setVisibility(View.GONE);
                renderFiles();
                break;
            case P_SYSTEM:
                title.setText(R.string.set_cat_system);
                sub.setVisibility(View.GONE);
                renderSystem();
                break;
            default:
                title.setText(R.string.settings);
                sub.setText(R.string.settings_sub);
                sub.setVisibility(View.VISIBLE);
                renderRoot();
        }
    }

    private void renderRoot() {
        content.addView(Ui.hero(this, getString(R.string.app_name),
                getString(R.string.set_version, BuildConfig.VERSION_NAME)));

        LinearLayout look = rootGroup();
        look.addView(Ui.rowView(this, look, new Row(R.drawable.ic_palette, true, getString(R.string.set_cat_appearance),
                getString(Appearance.modeName(Store.themeMode(this))) + " \u00b7 "
                        + getString(Appearance.current(this).name), false, true)
                .tint(Ui.color(this, R.color.accent)), v -> open(P_APPEAR)));
        look.addView(Ui.rowView(this, look, new Row(R.drawable.ic_language, false, getString(R.string.set_language),
                languageName(), false, true).tint(Ui.color(this, R.color.info)), v -> pickLanguage()));
        Ui.group(this, look);
        content.addView(look);

        LinearLayout protect = rootGroup();
        protect.addView(Ui.rowView(this, protect, new Row(R.drawable.ic_lock, true, getString(R.string.set_cat_security),
                AppLockUi.status(this), false, true).tint(Ui.color(this, R.color.ok)), v -> open(P_SECURITY)));
        protect.addView(Ui.rowView(this, protect, new Row(R.drawable.ic_folder, true, getString(R.string.set_cat_files),
                SaveTarget.label(this), false, true).tint(Ui.color(this, R.color.warn)), v -> open(P_FILES)));
        Ui.group(this, protect);
        content.addView(protect);

        LinearLayout device = rootGroup();
        device.addView(Ui.rowView(this, device, new Row(R.drawable.ic_settings, true, getString(R.string.set_cat_system),
                getString(R.string.set_version, BuildConfig.VERSION_NAME), false, true)
                .tint(Ui.color(this, R.color.violet)), v -> open(P_SYSTEM)));
        Ui.group(this, device);
        content.addView(device);
    }

    private LinearLayout rootGroup() {
        LinearLayout g = new LinearLayout(this);
        g.setOrientation(LinearLayout.VERTICAL);
        g.setPadding(0, Ui.dp(this, 14), 0, 0);
        return g;
    }

    private String motionName() {
        switch (Store.motionLevel(this)) {
            case 1:
                return getString(R.string.motion_full_short);
            case 2:
                return getString(R.string.motion_balanced_short);
            case 3:
                return getString(R.string.motion_light_short);
            default:
                return getString(R.string.motion_auto_short);
        }
    }

    private void pickMotion() {
        final int cur = Store.motionLevel(this);
        final int[] names = {R.string.motion_auto, R.string.motion_full, R.string.motion_balanced, R.string.motion_light};
        ActionSheet.Builder b = ActionSheet.with(this).title(getString(R.string.set_motion))
                .subtitle(getString(R.string.set_motion_sub));
        for (int i = 0; i < names.length; i++) {
            final int level = i;
            b.row(new ActionSheet.Row(R.drawable.ic_star, getString(names[i])).checked(cur == level).onClick(() -> {
                Store.setMotionLevel(this, level);
                Fx.resetTier();
                for (android.app.Activity act : App.openActivities()) act.recreate();
            }));
        }
        b.show();
    }

    private void renderAppearance() {
        content.addView(Ui.sectionTitle(this, getString(R.string.theme_title)));
        content.addView(Ui.rowView(this, content, new Row(R.drawable.ic_palette, true,
                getString(R.string.theme_title),
                getString(Appearance.modeName(Store.themeMode(this))) + " \u00b7 "
                        + getString(Appearance.current(this).name), false, true).tint(Ui.color(this, R.color.accent)),
                v -> startActivity(new Intent(this, ThemeActivity.class))));
        content.addView(Ui.rowView(this, content, new Row(R.drawable.ic_brand_mark, true,
                getString(R.string.ic_title), getString(R.string.ic_sub), false, true).tint(Ui.color(this, R.color.violet)),
                v -> startActivity(new Intent(this, IconActivity.class))));

        content.addView(Ui.sectionTitle(this, getString(R.string.ds_title)));
        content.addView(displayCard());

        content.addView(Ui.sectionTitle(this, getString(R.string.set_general)));
        content.addView(Ui.rowView(this, content, new Row(R.drawable.ic_language, false,
                getString(R.string.set_language), languageName(), false, true).tint(Ui.color(this, R.color.info)),
                v -> pickLanguage()));

        Ui.Toggle calm = Ui.toggle(this, content, R.string.set_reduce, R.string.set_reduce_sub, Store.reduceMotion(this));
        calm.withIcon(R.drawable.ic_star);
        calm.onChange((b, on) -> {
            Store.setReduceMotion(this, on);
            for (android.app.Activity act : App.openActivities()) act.recreate();
        });
        content.addView(calm.view);
        content.addView(Ui.rowView(this, content, new Row(R.drawable.ic_star, false,
                getString(R.string.set_motion), motionName(), false, true).tint(Ui.color(this, R.color.warn)),
                v -> pickMotion()));
        Ui.Toggle liquid = Ui.toggle(this, content, R.string.set_liquid_glass, R.string.set_liquid_glass_sub,
                Store.liquidGlass(this));
        liquid.withIcon(R.drawable.ic_star);
        liquid.onChange((b, on) -> {
            Store.setLiquidGlass(this, on);
            for (android.app.Activity act : App.openActivities()) act.recreate();
        });
        content.addView(liquid.view);
        content.addView(glassCard());
    }

    private View glassCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.bg_card);
        int p = Ui.dp(this, 16);
        card.setPadding(p, p, p, p);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(Ui.dp(this, 16), Ui.dp(this, 10), Ui.dp(this, 16), 0);
        card.setLayoutParams(lp);
        TextView title = new TextView(this);
        title.setText(R.string.set_glass);
        title.setTextSize(17);
        title.setTextColor(Ui.color(this, R.color.text_primary));
        title.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        card.addView(title);
        TextView sub = new TextView(this);
        sub.setText(R.string.set_glass_sub);
        sub.setTextSize(13);
        sub.setTextColor(Ui.color(this, R.color.text_secondary));
        sub.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        card.addView(sub);
        android.widget.SeekBar bar = new android.widget.SeekBar(this);
        bar.setMax(100);
        bar.setProgress(Store.glassClarity(this));
        bar.setEnabled(Store.liquidGlass(this));
        bar.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        bp.topMargin = Ui.dp(this, 10);
        card.addView(bar, bp);
        bar.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(android.widget.SeekBar s, int v, boolean user) {
            }

            @Override
            public void onStartTrackingTouch(android.widget.SeekBar s) {
            }

            @Override
            public void onStopTrackingTouch(android.widget.SeekBar s) {
                Store.setGlassClarity(SettingsActivity.this, s.getProgress());
                for (android.app.Activity act : App.openActivities()) act.recreate();
            }
        });
        return card;
    }

    private void renderSecurity() {
        content.addView(Ui.sectionTitle(this, getString(R.string.lk_row)));
        content.addView(Ui.rowView(this, content, new Row(R.drawable.ic_lock, true,
                getString(R.string.lk_row), AppLockUi.status(this), false, true).tint(Ui.color(this, R.color.ok)),
                v -> AppLockUi.open(this, this::recreate)));
        content.addView(Ui.rowView(this, content, new Row(R.drawable.ic_lock_fill, true,
                getString(R.string.v_title), getString(R.string.v_sub), false, true).tint(Ui.color(this, R.color.info)),
                v -> startActivity(new Intent(this, VaultActivity.class))));

        content.addView(Ui.sectionTitle(this, getString(R.string.g_title)));
        content.addView(Ui.rowView(this, content, new Row(R.drawable.ic_lock_fill, true,
                getString(R.string.g_title), getString(R.string.g_row_sub), false, true).tint(Ui.color(this, R.color.bad)),
                v -> startActivity(new Intent(this, GuardActivity.class))));

        content.addView(Ui.sectionTitle(this, getString(R.string.set_general)));
        Ui.Toggle hidden = Ui.toggle(this, content, R.string.set_hidden, R.string.set_hidden_sub,
                Store.showHidden(this));
        hidden.withIcon(R.drawable.ic_folder);
        hidden.onChange((b, on) -> Store.setShowHidden(this, on));
        content.addView(hidden.view);

        Ui.Toggle vaultBtn = Ui.toggle(this, content, R.string.set_vault_btn, R.string.set_vault_btn_sub,
                Store.vaultBtn(this));
        vaultBtn.withIcon(R.drawable.ic_lock);
        vaultBtn.onChange((b, on) -> Store.setVaultBtn(this, on));
        content.addView(vaultBtn.view);
    }

    private void renderFiles() {
        content.addView(Ui.sectionTitle(this, getString(R.string.dl_section)));
        content.addView(Ui.rowView(this, content, new Row(R.drawable.ic_download, false,
                getString(R.string.dl_title), SaveTarget.label(this), false, true).tint(Ui.color(this, R.color.info)),
                v -> pickDownloads()));

        content.addView(Ui.sectionTitle(this, getString(R.string.set_cat_files)));
        Ui.Toggle smart = Ui.toggle(this, content, R.string.set_smart, R.string.set_smart_sub,
                Assistant.enabled(this));
        smart.withIcon(R.drawable.ic_star);
        smart.onChange((b, on) -> Assistant.setEnabled(this, on));
        content.addView(smart.view);

        final Ui.Toggle tap = Ui.toggle(this, content, R.string.tap_title, R.string.tap_sub, TapShare.enabled(this));
        tap.withIcon(R.drawable.ic_nfc);
        tap.onChange((b, on) -> ShareActivity.tapToggled(tap, on));
        content.addView(tap.view);
    }

    private void renderSystem() {
        content.addView(Ui.sectionTitle(this, getString(R.string.set_access)));
        content.addView(Ui.rowView(this, content, new Row(R.drawable.ic_shield, false,
                getString(R.string.perm_title), getString(R.string.perm_subtitle), false, true).tint(Ui.color(this, R.color.ok)),
                v -> startActivity(new Intent(this, PermissionsActivity.class))));

        content.addView(Ui.sectionTitle(this, getString(R.string.set_updates)));
        content.addView(Ui.rowView(this, content, new Row(R.drawable.ic_download, false,
                getString(R.string.upd_check), getString(R.string.set_version, BuildConfig.VERSION_NAME),
                false, true).tint(Ui.color(this, R.color.accent)), v -> startActivity(new Intent(this, UpdateActivity.class))));

        content.addView(Ui.sectionTitle(this, getString(R.string.set_general)));
        content.addView(Ui.rowView(this, content, new Row(R.drawable.ic_file_text, false,
                getString(R.string.set_crash), getString(R.string.set_crash_sub), false, true)
                .tint(Ui.color(this, R.color.warn)), v -> {
            String log = CrashLog.read(this);
            if (log == null) {
                Flash.auto(this, R.string.set_crash_none);
                return;
            }
            android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText("crash", log));
            Flash.auto(this, R.string.set_crash_done);
        }));

        content.addView(Ui.rowView(this, content, new Row(R.drawable.ic_info, false,
                getString(R.string.edges_row), getString(R.string.edges_row_sub), false, true)
                .tint(Ui.color(this, R.color.info)), v -> Edges.showReport(this)));

        content.addView(Ui.sectionTitle(this, getString(R.string.set_about)));
        content.addView(Ui.rowView(this, content, new Row(R.drawable.ic_info, false,
                getString(R.string.app_name), getString(R.string.set_version, BuildConfig.VERSION_NAME),
                false, false).tint(Ui.color(this, R.color.violet)), null));
    }

    private String displayName(int level) {
        String pct = Math.round(DisplaySize.scaleAt(level) * 100f) + "%";
        return level == DisplaySize.DEFAULT ? pct + "  \u00b7  " + getString(R.string.ds_l0) : pct;
    }

    private View displayCard() {
        final LinearLayout card = Ui.formCard(this);
        card.setPaddingRelative(Ui.dp(this, 16), Ui.dp(this, 14), Ui.dp(this, 16), Ui.dp(this, 14));

        final TextView preview = new TextView(this);
        preview.setText(R.string.ds_preview);
        preview.setTextColor(Ui.color(this, R.color.text_primary));
        preview.setTextSize(15);
        preview.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        card.addView(preview);

        final TextView name = new TextView(this);
        name.setTextColor(Ui.color(this, R.color.text_secondary));
        name.setTextSize(12);
        name.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        name.setPadding(0, Ui.dp(this, 2), 0, Ui.dp(this, 8));
        card.addView(name);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);

        TextView small = new TextView(this);
        small.setText("A");
        small.setTextSize(13);
        small.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        small.setTextColor(Ui.color(this, R.color.text_secondary));
        row.addView(small);

        final android.widget.SeekBar bar = new android.widget.SeekBar(this);
        bar.setMax(DisplaySize.LEVELS - 1);
        bar.setProgress(DisplaySize.level(this));
        bar.setPadding(Ui.dp(this, 14), Ui.dp(this, 10), Ui.dp(this, 14), Ui.dp(this, 10));
        bar.setProgressTintList(android.content.res.ColorStateList.valueOf(Ui.color(this, R.color.accent)));
        bar.setThumbTintList(android.content.res.ColorStateList.valueOf(Ui.color(this, R.color.accent)));
        bar.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(Ui.color(this, R.color.stroke)));
        row.addView(bar, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView big = new TextView(this);
        big.setText("A");
        big.setTextSize(24);
        big.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        big.setTextColor(Ui.color(this, R.color.text_primary));
        row.addView(big);
        card.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        name.setText(displayName(DisplaySize.level(this)));
        final float nowScale = DisplaySize.scale(this);
        bar.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(android.widget.SeekBar b, int p, boolean user) {
                name.setText(displayName(p));
                preview.setTextSize(15 * DisplaySize.scaleAt(p) / nowScale);
                if (user) b.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
            }

            @Override
            public void onStartTrackingTouch(android.widget.SeekBar b) {
            }

            @Override
            public void onStopTrackingTouch(android.widget.SeekBar b) {
                if (b.getProgress() == DisplaySize.level(SettingsActivity.this)) return;
                DisplaySize.setLevel(SettingsActivity.this, b.getProgress());
                for (android.app.Activity act : App.openActivities()) act.recreate();
            }
        });
        return card;
    }

    private void pickDownloads() {
        android.net.Uri t = SaveTarget.tree(this);
        String folder = t == null ? null : SaveTarget.treeLabel(t);
        SaveSheet.show(this, SaveTarget.mode(this), folder, which -> {
            if (which == SaveSheet.ASK) {
                SaveTarget.setMode(this, SaveTarget.ASK);
                render();
            } else if (which == SaveSheet.PUBLIC) {
                SaveTarget.setMode(this, SaveTarget.PUBLIC);
                render();
            } else if (which == SaveSheet.FOLDER) {
                try {
                    treePick.launch(SaveTarget.systemPicker(this));
                } catch (Exception e) {
                    Flash.auto(this, R.string.dl_pick_failed);
                }
            } else {
                Perms.requestAllFiles(this);
            }
        });
    }

    private void pickLanguage() {
        final String[] codes = {"system", "ar", "en"};
        final String cur = Store.language(this);
        String[] names = {getString(R.string.lang_system), getString(R.string.lang_ar), getString(R.string.lang_en)};
        String[] marks = {null, "\u0639", "En"};
        LangSheet.show(this, R.string.set_language, codes, names, marks, cur, which -> {
            if (codes[which].equals(cur)) return;
            Store.setLanguage(this, codes[which]);
            Lang.apply(this);
        });
    }
}
