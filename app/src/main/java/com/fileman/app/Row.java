package com.fileman.app;

public class Row {
    public final int icon;
    public final boolean accent;
    public final String title;
    public final String sub;
    public final boolean lock;
    public final boolean chevron;
    public String badge;
    public int badgeColor;
    public int iconColor;

    public Row(int icon, boolean accent, String title, String sub, boolean lock, boolean chevron) {
        this.icon = icon;
        this.accent = accent;
        this.title = title;
        this.sub = sub;
        this.lock = lock;
        this.chevron = chevron;
    }

    public Row badge(String text, int color) {
        this.badge = text;
        this.badgeColor = color;
        return this;
    }

    public Row tint(int color) {
        this.iconColor = color;
        return this;
    }
}
