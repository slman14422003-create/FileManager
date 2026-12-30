package com.fileman.app;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

final class FmSelection {
    private final FileManagerActivity a;

    FmSelection(FileManagerActivity a) {
        this.a = a;
    }

    void toggleSelect(FileManagerActivity.Entry e) {
        String p = e.path();
        if (!a.selected.remove(p)) a.selected.add(p);
        Fx.light(a.rv);
        a.updateChrome();
    }

    void selectAll() {
        if (a.selected.size() == a.shown.size()) {
            a.selected.clear();
        } else {
            for (FileManagerActivity.Entry e : a.shown) a.selected.add(e.f.getAbsolutePath());
        }
        a.updateChrome();
    }

    void clearSelection() {
        a.selected.clear();
        a.updateChrome();
    }

    void clearSelectionQuiet() {
        a.selected.clear();
    }

    List<File> selectedFiles() {
        List<File> out = new ArrayList<>();
        for (FileManagerActivity.Entry e : a.shown) if (a.selected.contains(e.f.getAbsolutePath())) out.add(e.f);
        return out;
    }
}
