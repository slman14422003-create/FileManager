package com.fileman.app.docedit;

import android.content.Context;

import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

final class TashkeelDict {
    private static final String AMBIGUOUS = "\u0000";
    private static final Object LOCK = new Object();
    private static final CountDownLatch READY = new CountDownLatch(1);

    private static volatile Map<String, String> map = null;
    private static volatile Map<String, String> norm = null;
    private static volatile int rejected = 0;

    private TashkeelDict() {
    }

    static void load(Context ctx) {
        if (map != null) return;
        synchronized (LOCK) {
            if (map != null) return;
            build(ctx);
        }
        trainLetterModel();
    }

    static void reload(Context ctx) {
        synchronized (LOCK) {
            build(ctx);
        }
        trainLetterModel();
    }

    static void reloadAsync(final Context ctx, final Runnable done) {
        final Context app = ctx.getApplicationContext();
        new Thread(() -> {
            try {
                reload(app);
            } catch (Throwable ignored) {
            }
            if (done != null) done.run();
        }, "tashkeel-dict-reload").start();
    }

    private static void trainLetterModel() {
        try {
            Map<String, String> m = map;
            if (m == null) return;
            if (LetterModel.isEnabled()) LetterModel.train(m.values());
            else LetterModel.releaseBase();
        } catch (Throwable ignored) {
        }
    }

    private static void build(Context ctx) {
        try {
            DictionaryPacks.applyPrefs(ctx);
        } catch (Throwable ignored) {
        }
        Map<String, String> m = new HashMap<>(1 << 18);
        Map<String, String> nm = new HashMap<>(1 << 17);
        final int[] bad = {0};
        java.util.List<DictionaryPacks.Pack> packs;
        try {
            packs = DictionaryPacks.enabledInMergeOrder(ctx);
        } catch (Throwable t) {
            packs = java.util.Collections.emptyList();
        }
        for (DictionaryPacks.Pack pack : packs) {
            final int[] st = new int[4];
            final Map<String, String> fm = m;
            final Map<String, String> fnm = nm;
            try {
                DictionaryPacks.read(ctx, pack, (plain, shaped) -> {
                    st[0]++;
                    if (!WordVerifier.acceptEntry(plain, shaped)) {
                        st[2]++;
                        bad[0]++;
                        return;
                    }
                    String before = fm.put(plain, shaped);
                    st[1]++;
                    String nk = WordVerifier.normKey(plain);
                    boolean replaced = before != null && !before.equals(shaped);
                    if (replaced) st[3]++;
                    if (!nk.equals(plain)) {
                        String cur = fnm.get(nk);
                        if (replaced && cur != null && cur.equals(before)) {
                            fnm.put(nk, shaped);
                        } else {
                            String old = fnm.put(nk, shaped);
                            if (old != null && !old.equals(shaped)) fnm.put(nk, AMBIGUOUS);
                        }
                    }
                });
            } catch (Throwable ignored) {
            }
            DictionaryPacks.recordStats(pack.id, st[0], st[1], st[2], st[3]);
        }
        rejected = bad[0];
        norm = nm;
        map = m;
        READY.countDown();
    }

    static boolean isReady() {
        return map != null;
    }

    static boolean awaitReady(long millis) {
        if (map != null) return true;
        try {
            return READY.await(millis, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return map != null;
        }
    }

    static int size() {
        Map<String, String> m = map;
        return m == null ? 0 : m.size();
    }

    static int rejectedCount() {
        return rejected;
    }

    static Collection<String> keys() {
        Map<String, String> m = map;
        return m == null ? Collections.<String>emptySet() : Collections.unmodifiableCollection(m.keySet());
    }

    static String exact(String plain) {
        Map<String, String> m = map;
        if (m == null || plain == null) return null;
        return m.get(plain);
    }

    static String normalized(String normKey) {
        Map<String, String> nm = norm;
        Map<String, String> m = map;
        if (nm == null || m == null || normKey == null) return null;
        String viaNorm = nm.get(normKey);
        String direct = m.get(normKey);
        if (viaNorm == null) return direct;
        if (AMBIGUOUS.equals(viaNorm)) return null;
        if (direct != null && !direct.equals(viaNorm)) return null;
        return viaNorm;
    }

    static String lookup(String plain) {
        return WordVerifier.shape(plain);
    }
}
