package com.fileman.app;

import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.appcompat.app.AlertDialog;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import android.view.Gravity;

final class FmDetails {
    private final FileManagerActivity a;

    FmDetails(FileManagerActivity a) {
        this.a = a;
    }

    void showDetails(final List<File> files) {
        a.tasks.showBusy(a.getString(R.string.fm_calculating));
        a.io.execute(() -> {
            long[] tot = new long[3];
            for (File f : files) sizeOf(f, tot);
            String hash = null;
            if (files.size() == 1 && files.get(0).isFile() && files.get(0).length() <= 200L * 1024 * 1024) {
                hash = sha256(files.get(0));
            }
            final List<String[]> info = new ArrayList<>();
            if (files.size() == 1) {
                File f = files.get(0);
                info.add(new String[]{a.getString(R.string.fm_d_path), f.getAbsolutePath()});
                info.add(new String[]{a.getString(R.string.fm_d_type),
                        f.isDirectory() ? a.getString(R.string.fm_folder) : FileManagerActivity.mimeOf(f)});
                info.add(new String[]{a.getString(R.string.fm_d_modified), Fmt.date(f.lastModified())});
                info.add(new String[]{a.getString(R.string.fm_d_access), (f.canRead() ? "r" : "-")
                        + (f.canWrite() ? "w" : "-") + (f.canExecute() ? "x" : "-")});
            } else {
                info.add(new String[]{a.getString(R.string.fm_details), a.getString(R.string.fm_selected_n, files.size())});
            }
            info.add(new String[]{a.getString(R.string.fm_d_size), Fmt.size(tot[0]) + " ("
                    + String.format(Locale.US, "%,d", tot[0]) + " B)"});
            if (files.size() > 1 || files.get(0).isDirectory()) {
                info.add(new String[]{a.getString(R.string.fm_d_contents), a.getString(R.string.fm_d_contents_v, tot[1], tot[2])});
            }
            if (hash != null) info.add(new String[]{"SHA-256", hash});
            final String title = files.size() == 1 ? files.get(0).getName() : a.getString(R.string.fm_details);
            final String copy = files.size() == 1 ? files.get(0).getAbsolutePath() : null;
            final int typeForIcon = files.size() == 1 ? FileManagerActivity.typeOf(new FileManagerActivity.Entry(files.get(0))) : FileManagerActivity.T_DIR;
            final boolean stopped = a.tasks.cancelled;
            a.tasks.opDone(null);
            a.post(() -> {
                a.tasks.hideBusy();
                Flash.hide();
                if (stopped) return;
                final AlertDialog[] ref = new AlertDialog[1];
                LinearLayout box = new LinearLayout(a);
                box.setOrientation(LinearLayout.VERTICAL);
                box.setGravity(android.view.Gravity.CENTER_HORIZONTAL);
                box.setPadding(Ui.dp(a, 16), Ui.dp(a, 20), Ui.dp(a, 16), Ui.dp(a, 12));
                ImageView big = new ImageView(a);
                big.setImageResource(FileManagerActivity.iconFor(typeForIcon));
                int bp = Ui.dp(a, 20);
                big.setImageTintList(ColorStateList.valueOf(0xFFFFFFFF));
                GradientDrawable bgc = new GradientDrawable();
                bgc.setCornerRadius(Ui.dp(a, 17));
                bgc.setColor(Ui.color(a, files.size() == 1 && !files.get(0).isDirectory()
                        ? FileManagerActivity.chipColorFor(typeForIcon) : R.color.info));
                big.setBackground(bgc);
                big.setPadding(bp, bp, bp, bp);
                box.addView(big, new LinearLayout.LayoutParams(Ui.dp(a, 72), Ui.dp(a, 72)));
                TextView tt = new TextView(a);
                tt.setText(title);
                tt.setTextSize(17);
                tt.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
                tt.setGravity(android.view.Gravity.CENTER);
                tt.setMaxLines(2);
                tt.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
                tt.setTextColor(Ui.color(a, R.color.text_primary));
                LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
                tlp.topMargin = Ui.dp(a, 10);
                box.addView(tt, tlp);
                LinearLayout list = new LinearLayout(a);
                list.setOrientation(LinearLayout.VERTICAL);
                GradientDrawable lbg = new GradientDrawable();
                lbg.setColor(Ui.color(a, R.color.field));
                lbg.setCornerRadius(Ui.dp(a, 12));
                list.setBackground(lbg);
                for (int k = 0; k < info.size(); k++) {
                    LinearLayout r = new LinearLayout(a);
                    r.setOrientation(LinearLayout.VERTICAL);
                    r.setPadding(Ui.dp(a, 14), Ui.dp(a, 8), Ui.dp(a, 14), Ui.dp(a, 8));
                    TextView l = new TextView(a);
                    l.setText(info.get(k)[0]);
                    l.setTextSize(11);
                    l.setTextColor(Ui.color(a, R.color.text_secondary));
                    l.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
                    TextView v = new TextView(a);
                    v.setText(info.get(k)[1]);
                    v.setTextSize(13.5f);
                    v.setTextIsSelectable(true);
                    v.setTextColor(Ui.color(a, R.color.text_primary));
                    v.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
                    r.addView(l);
                    r.addView(v);
                    list.addView(r);
                    if (k < info.size() - 1) {
                        View line = new View(a);
                        line.setBackgroundColor(Ui.color(a, R.color.stroke));
                        LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                                Math.max(1, Ui.dp(a, 1) / 2));
                        ll.setMarginStart(Ui.dp(a, 14));
                        list.addView(line, ll);
                    }
                }
                android.widget.ScrollView sv = new android.widget.ScrollView(a);
                sv.setVerticalScrollBarEnabled(false);
                sv.addView(list);
                LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
                slp.topMargin = Ui.dp(a, 14);
                box.addView(sv, slp);
                LinearLayout btns = new LinearLayout(a);
                btns.setOrientation(LinearLayout.HORIZONTAL);
                btns.addView(detailButton(a.getString(R.string.fm_copy_path), false, copy == null ? null : x -> {
                    if (ref[0] != null) ref[0].dismiss();
                    a.copyText(copy);
                }), new LinearLayout.LayoutParams(0, Ui.dp(a, 46), 1f));
                btns.addView(detailButton(a.getString(R.string.share), false, x -> {
                    if (ref[0] != null) ref[0].dismiss();
                    a.share(files);
                }), detailLp());
                btns.addView(detailButton(a.getString(android.R.string.ok), true, x -> {
                    if (ref[0] != null) ref[0].dismiss();
                }), detailLp());
                LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
                blp.topMargin = Ui.dp(a, 14);
                box.addView(btns, blp);
                ref[0] = new Dlg(a).setView(box).show();
            });
        });
    }
    LinearLayout.LayoutParams detailLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(a, 46), 1f);
        lp.setMarginStart(Ui.dp(a, 8));
        return lp;
    }
    TextView detailButton(String text, boolean primary, View.OnClickListener click) {
        TextView b = new TextView(a);
        b.setText(text);
        b.setTextSize(14);
        b.setSingleLine(true);
        b.setGravity(android.view.Gravity.CENTER);
        b.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        b.setBackgroundResource(primary ? R.drawable.btn_primary : R.drawable.btn_secondary);
        b.setTextColor(Ui.color(a, primary ? R.color.on_accent : R.color.text_primary));
        if (click == null) {
            b.setAlpha(0.4f);
        } else {
            Ui.press(a, b);
            b.setOnClickListener(click);
        }
        return b;
    }
    void sizeOf(File f, long[] tot) {
        if (a.tasks.cancelled) return;
        if (f.isDirectory()) {
            tot[2]++;
            if (FileManagerActivity.isLink(f)) return;
            File[] kids = f.listFiles();
            if (kids != null) for (File k : kids) sizeOf(k, tot);
        } else {
            tot[0] += f.length();
            tot[1]++;
        }
    }
    String sha256(File f) {
        try (InputStream in = new FileInputStream(f)) {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = in.read(buf)) != -1) {
                if (a.tasks.cancelled) return null;
                md.update(buf, 0, n);
            }
            StringBuilder sb = new StringBuilder();
            for (byte b : md.digest()) sb.append(String.format(Locale.US, "%02x", b));
            return sb.toString();
        } catch (Exception e) {
            return null;
        }
    }
}
