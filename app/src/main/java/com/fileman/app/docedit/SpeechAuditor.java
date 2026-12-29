package com.fileman.app.docedit;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

final class SpeechAuditor {
    private SpeechAuditor() {
    }

    private static final char TATWEEL = '\u0640';
    private static final char KAF = '\u0643';
    private static final String PUNCT = ".,;:!?\u060C\u061B\u061F";
    private static final String WEAK = "\u0627\u0648\u064A\u0647";

    static char unifyLetter(char c) {
        switch (c) {
            case '\u06A9':
            case '\u06AA':
            case '\u06AB':
            case '\u06AC':
            case '\u06AD':
            case '\u06AE':
            case '\u0762':
            case '\u0763':
            case '\u0764':
                return KAF;
            case '\u06CC':
                return '\u064A';
            default:
                return c;
        }
    }

    static String unifyLetters(String s) {
        if (s == null || s.isEmpty()) return s;
        char[] a = null;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            char u = unifyLetter(c);
            if (u != c) {
                if (a == null) a = s.toCharArray();
                a[i] = u;
            }
        }
        return a == null ? s : new String(a);
    }

    private static char eq(char c) {
        switch (c) {
            case '\u0623':
            case '\u0625':
            case '\u0622':
            case '\u0671':
                return '\u0627';
            case '\u0624':
                return '\u0648';
            case '\u0626':
            case '\u0649':
                return '\u064A';
            case '\u0629':
                return '\u0647';
            default:
                return c;
        }
    }

    static String skeleton(String s) {
        if (s == null || s.isEmpty()) return "";
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = unifyLetter(s.charAt(i));
            if (c >= 0x0621 && c <= 0x064A && c != 0x0621 && c != TATWEEL) sb.append(eq(c));
        }
        return sb.toString();
    }

    private static boolean isMarkOrTatweel(char c) {
        return c == TATWEEL || ArabicPhonetics.isMark(c);
    }

    private static boolean isArabicLetterChar(char c) {
        char u = unifyLetter(c);
        return u >= 0x0621 && u <= 0x064A && u != TATWEEL;
    }

    private static boolean isPureArabic(String s) {
        if (s == null || s.isEmpty()) return false;
        boolean any = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (isArabicLetterChar(c)) any = true;
            else if (!isMarkOrTatweel(c)) return false;
        }
        return any;
    }

    private static boolean hasLatinOrDigit(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')) return true;
        }
        return false;
    }

    private static boolean isWordChar(char c) {
        return Character.isLetterOrDigit(c) || Character.getType(c) == Character.NON_SPACING_MARK;
    }

    private static boolean startsWithArabicLetter(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == TATWEEL) continue;
            return isArabicLetterChar(c);
        }
        return false;
    }

    private static final Set<String> KAF_WORDS = new HashSet<>();
    private static final Set<String> LETTER_CONTEXT = new HashSet<>();
    private static final Set<String> AL_ONLY = new HashSet<>();

    static {
        for (String w : new String[]{"ذلك", "تلك", "ذاك", "هناك", "هنالك", "أولئك", "اولئك", "كذلك", "لذلك", "بذلك",
                "ولذلك", "وكذلك", "فلذلك", "وبذلك", "إليك", "عليك", "لديك", "منك", "عنك", "فيك", "معك", "بينك",
                "حولك", "قبلك", "بعدك", "لكنك", "أنك", "إنك", "لأنك", "بك", "لك", "وذلك", "فذلك", "حينذاك"}) {
            KAF_WORDS.add(skeleton(w));
        }
        for (String w : new String[]{"حرف", "الحرف", "بحرف", "لحرف", "حروف", "الحروف", "الرمز", "رمز", "المتغير",
                "متغير", "النقطة", "نقطة", "الزاوية", "زاوية", "المحور", "محور", "الخانة", "خانة", "العمود", "عمود"}) {
            LETTER_CONTEXT.add(skeleton(w));
        }
        for (String w : new String[]{"ال", "وال", "فال", "بال", "كال", "لل", "ولل", "فلل"}) {
            AL_ONLY.add(skeleton(w));
        }
    }

    private static String stripEdgePunct(String t) {
        int a = 0, b = t.length();
        while (a < b && !isWordChar(t.charAt(a)) && t.charAt(a) != TATWEEL) a++;
        while (b > a && !isWordChar(t.charAt(b - 1)) && t.charAt(b - 1) != TATWEEL) b--;
        return t.substring(a, b);
    }

    static boolean isLetterContext(String tok) {
        if (tok == null || tok.isEmpty()) return false;
        String sk = skeleton(tok);
        if (sk.isEmpty()) return false;
        if (LETTER_CONTEXT.contains(sk)) return true;
        return sk.length() > 2 && "\u0648\u0641\u0628\u0644\u0643".indexOf(sk.charAt(0)) >= 0
                && LETTER_CONTEXT.contains(sk.substring(1));
    }

    private static boolean isLoneLetter(String tok) {
        return isPureArabic(tok) && skeleton(tok).length() == 1;
    }

    private static boolean isLoneKafToken(String tok) {
        return isLoneLetter(tok) && skeleton(tok).charAt(0) == KAF;
    }

    private static boolean canTakeSuffix(String prev) {
        if (!isPureArabic(prev)) return false;
        String sk = skeleton(prev);
        if (sk.length() < 2) return false;
        return !AL_ONLY.contains(sk);
    }

    static void mergeDetached(List<Integer> starts, List<String> toks) {
        final int n = toks.size();
        List<Integer> ns = new ArrayList<>(n);
        List<String> nt = new ArrayList<>(n);
        for (int k = 0; k < n; k++) {
            String cur = toks.get(k);

            if (!nt.isEmpty() && isLoneKafToken(cur)) {
                String prev = nt.get(nt.size() - 1);
                if (canTakeSuffix(prev)) {
                    boolean leadT = cur.charAt(0) == TATWEEL;
                    boolean trailT = cur.charAt(cur.length() - 1) == TATWEEL;
                    String nextTok = k + 1 < n ? toks.get(k + 1) : null;
                    String nextCore = nextTok == null ? null : stripEdgePunct(nextTok);
                    boolean nextWord = nextCore != null && isPureArabic(nextCore) && startsWithArabicLetter(nextCore)
                            && skeleton(nextCore).length() >= 2;
                    String pk = skeleton(prev);
                    boolean known = KAF_WORDS.contains(pk + KAF);
                    boolean back;
                    if (leadT && !trailT) back = true;
                    else if (trailT && !leadT) back = false;
                    else if (known) back = true;
                    else if (pk.charAt(pk.length() - 1) == KAF) back = false;
                    else back = !nextWord && !LETTER_CONTEXT.contains(pk);
                    if (back) {
                        nt.set(nt.size() - 1, prev + cur);
                        continue;
                    }
                }
            }

            if (!nt.isEmpty() && isLoneLetter(cur) && cur.charAt(0) != KAF && !isLoneKafToken(cur)) {
                String prev = nt.get(nt.size() - 1);
                char b0 = skeleton(cur).charAt(0);
                boolean leadT = cur.charAt(0) == TATWEEL;
                boolean neverAlone = "\u0629\u0621\u0626\u0624".indexOf(unifyLetter(stripLead(cur))) >= 0;
                if ((leadT || neverAlone) && canTakeSuffix(prev) && b0 != '\u0648') {
                    nt.set(nt.size() - 1, prev + cur);
                    continue;
                }
            }
            if (k + 1 < n && isLoneLetter(cur) && cur.charAt(cur.length() - 1) == TATWEEL) {
                String nx = toks.get(k + 1);
                if (isPureArabic(nx) && startsWithArabicLetter(nx)) {
                    ns.add(starts.get(k));
                    nt.add(cur + nx);
                    k++;
                    continue;
                }
            }

            if (k + 2 < n && isPureArabic(cur) && AL_ONLY.contains(skeleton(cur))) {
                String mid = toks.get(k + 1);
                String tail = toks.get(k + 2);
                if (isLoneLetter(mid) && isPureArabic(tail) && skeleton(tail).length() >= 2
                        && !skeleton(tail).startsWith("\u0627\u0644")) {
                    ns.add(starts.get(k));
                    nt.add(cur + mid + tail);
                    k += 2;
                    continue;
                }
            }

            ns.add(starts.get(k));
            nt.add(cur);
        }
        starts.clear();
        starts.addAll(ns);
        toks.clear();
        toks.addAll(nt);
    }

    private static int[] strongCounts(String skel) {
        int[] c = new int[0x064A - 0x0621 + 1];
        for (int i = 0; i < skel.length(); i++) {
            char ch = skel.charAt(i);
            if (WEAK.indexOf(ch) >= 0) continue;
            int idx = ch - 0x0621;
            if (idx >= 0 && idx < c.length) c[idx]++;
        }
        return c;
    }

    static boolean lostLetters(String tok, String spoken) {
        if (tok == null || spoken == null || spoken.isEmpty()) return false;
        if (hasLatinOrDigit(tok)) return false;
        String a = skeleton(tok);
        if (a.length() < 2) return false;
        String b = skeleton(spoken);
        if (b.isEmpty()) return false;
        int[] ca = strongCounts(a);
        int[] cb = strongCounts(b);
        for (int i = 0; i < ca.length; i++) {
            if (ca[i] > cb[i]) return true;
        }
        return false;
    }

    private static char lastPunct(String tail) {
        for (int i = tail.length() - 1; i >= 0; i--) {
            char c = tail.charAt(i);
            if (isWordChar(c)) break;
            if (c == '\u2026') return '.';
            if (PUNCT.indexOf(c) >= 0) return c;
        }
        return 0;
    }

    static String safeForm(String ct) {
        if (ct == null || ct.isEmpty()) return "";
        int a = 0, b = ct.length();
        while (a < b && !isWordChar(ct.charAt(a))) a++;
        while (b > a && !isWordChar(ct.charAt(b - 1))) b--;
        if (a >= b) return "";
        String core = ct.substring(a, b);
        StringBuilder sb = new StringBuilder(core.length());
        for (int i = 0; i < core.length(); i++) {
            char c = unifyLetter(core.charAt(i));
            if (c == TATWEEL) continue;
            sb.append(isWordChar(c) ? c : ' ');
        }
        String r = sb.toString().replaceAll("\\s+", " ").trim();
        char p = lastPunct(ct.substring(b));
        return p == 0 ? r : r + p;
    }

    static String loneKaf(String ct, String sp) {
        if (ct == null || sp == null) return null;
        int a = 0, b = ct.length();
        while (a < b && !isWordChar(ct.charAt(a))) a++;
        while (b > a && !isWordChar(ct.charAt(b - 1))) b--;
        if (a >= b) return null;
        String core = ct.substring(a, b);
        if (!isLoneKafToken(core)) return null;
        if (!skeleton(sp).equals("\u0643")) return null;
        String name = ArabicLetters.spokenName(KAF);
        if (name == null) name = "\u0643\u064E\u0627\u0641";
        char p = lastPunct(ct.substring(b));
        return p == 0 ? name : name + p;
    }

    private static char stripLead(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == TATWEEL || ArabicPhonetics.isMark(c)) continue;
            return c;
        }
        return ' ';
    }

    private static final String RELEASE = "\u0643\u0642\u0637\u0628\u062F\u062A\u062C\u0636";

    static String releaseFinals(String sp) {
        if (sp == null || sp.isEmpty() || sp.indexOf(' ') < 0 && sp.length() < 3) return sp;
        String[] parts = sp.split(" ", -1);
        boolean changed = false;
        for (int i = 0; i < parts.length; i++) {
            String part = parts[i];
            int b = part.length();
            while (b > 0 && !isWordChar(part.charAt(b - 1))) b--;
            if (b < 3) continue;
            int a = 0;
            while (a < b && !isWordChar(part.charAt(a))) a++;
            String w = part.substring(a, b);
            if (!isPureArabic(w) || skeleton(w).length() < 3) continue;
            char last = w.charAt(w.length() - 1);
            if (RELEASE.indexOf(unifyLetter(last)) < 0) continue;
            parts[i] = part.substring(0, b) + '\u0652' + part.substring(b);
            changed = true;
        }
        if (!changed) return sp;
        StringBuilder sb = new StringBuilder(sp.length() + 8);
        for (int i = 0; i < parts.length; i++) {
            if (i > 0) sb.append(' ');
            sb.append(parts[i]);
        }
        return sb.toString();
    }
}
