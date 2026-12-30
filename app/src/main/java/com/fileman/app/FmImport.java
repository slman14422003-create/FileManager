package com.fileman.app;

import android.net.Uri;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;

final class FmImport {
    private final FileManagerActivity a;

    FmImport(FileManagerActivity a) {
        this.a = a;
    }

    void importUris(final List<Uri> uris) {
        final File dest = a.cur;
        a.tasks.runTask(a.getString(R.string.fm_importing), () -> {
            int ok = 0;
            for (Uri u : uris) {
                if (a.tasks.cancelled) throw new FileOps.Cancelled();
                String n = Cats.displayName(a.getContentResolver(), u);
                if (n == null || !FileManagerActivity.validName(n)) n = "file-" + System.currentTimeMillis();
                try (InputStream in = a.getContentResolver().openInputStream(u)) {
                    if (in == null) throw new IOException(n);
                    FileOps.importStream(in, dest, n, a.tasks.fileHost());
                }
                ok++;
            }
            return a.getString(R.string.fm_done_n, ok);
        });
    }
}
