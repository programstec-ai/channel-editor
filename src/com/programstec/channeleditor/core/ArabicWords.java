package com.programstec.channeleditor.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The word dictionary: one Latin word to one Arabic word, for names that the channel
 * name dictionary does not hold whole. A name is translated word by word, and the
 * Arabic article is written joined to the word after it, so AL SAEED reads الصعيد and
 * not إيه إل سيد.
 *
 * One entry per line, two fields: latin|arabic. Blank lines and lines starting with #
 * are ignored.
 */
public final class ArabicWords {

    /** Written in Latin on a receiver's screen, so they stay as they are. */
    private static final String[] KEEP_LATIN = {"HD", "FHD", "UHD", "SD", "4K", "8K", "3D"};

    /** The Latin spellings of the Arabic article, which is written joined to the next word. */
    private static final String[] ARTICLES = {"AL", "EL", "AL-", "EL-"};

    private final Map<String, String> byKey = new HashMap<String, String>();

    public static ArabicWords parse(String text) {
        ArabicWords w = new ArabicWords();
        if (text == null) return w;
        for (String line : text.split("\n")) {
            String l = line.trim();
            if (l.length() == 0 || l.startsWith("#")) continue;
            String[] f = l.split("\\|", -1);
            if (f.length < 2) continue;
            String latin = f[0].trim();
            String arabic = f[1].trim();
            if (latin.length() == 0 || arabic.length() == 0) continue;
            w.byKey.put(ArabicDict.key(latin), arabic);
        }
        return w;
    }

    public int size() { return byKey.size(); }

    /** The Arabic of one word, or null when the dictionary does not hold it. */
    public String lookup(String word) {
        if (word == null) return null;
        return byKey.get(ArabicDict.key(word));
    }

    /**
     * The Arabic of a whole name, word by word, or null when no word of it is known.
     * A word the dictionary does not hold is written by the letter rules, so a name
     * half known is still better than one letter-spelled whole.
     */
    public String translate(String latinName) {
        if (latinName == null) return null;
        String s = latinName.trim();
        if (s.length() == 0) return null;
        List<Part> parts = new ArrayList<Part>();
        for (String raw : s.split("\\s+")) parts.add(Part.of(raw));

        StringBuilder out = new StringBuilder();
        boolean known = false;
        for (int i = 0; i < parts.size(); i++) {
            Part p = parts.get(i);
            if (p.core.length() == 0) { add(out, p.raw); continue; }
            // a phrase the dictionary holds as one, such as BEIN SPORTS or HOLY QURAN
            int span = 0;
            String phrase = null;
            if (p.lead.length() == 0) {
                for (int take = 3; take >= 2 && phrase == null; take--) {
                    if (i + take > parts.size()) continue;
                    StringBuilder joined = new StringBuilder(p.core);
                    boolean clean = true;
                    for (int k = 1; k < take; k++) {
                        Part q = parts.get(i + k);
                        if (q.core.length() == 0 || q.lead.length() > 0 || q.tail.length() > 0) {
                            clean = false;
                            break;
                        }
                        joined.append(' ').append(q.core);
                    }
                    if (!clean) continue;
                    String hit = lookup(joined.toString());
                    if (hit != null) { phrase = hit; span = take; }
                }
            }
            if (phrase != null) {
                known = true;
                i += span - 1;
                add(out, phrase + parts.get(i).tail);
                continue;
            }
            if (isArticle(p.core) && i + 1 < parts.size()) {
                Part next = parts.get(i + 1);
                String ar = next.core.length() == 0 ? null : arabicOf(next.core);
                if (ar != null) {
                    known = true;
                    i++;
                    add(out, p.lead + "\u0627\u0644" + ar + next.tail);
                    continue;
                }
                add(out, p.raw);
                continue;
            }
            boolean[] hit = new boolean[1];
            String ar = arabicOf(p.core, hit);
            if (hit[0]) known = true;
            if (ar == null) {
                add(out, p.lead + Translit.toArabic(p.core) + p.tail);
                continue;
            }
            add(out, p.lead + ar + p.tail);
        }
        return known ? out.toString().trim() : null;
    }

    /** One word of the name: the punctuation around it, and the letters and digits inside. */
    private static final class Part {
        final String raw;
        final String lead;
        final String core;
        final String tail;

        private Part(String raw, String lead, String core, String tail) {
            this.raw = raw;
            this.lead = lead;
            this.core = core;
            this.tail = tail;
        }

        static Part of(String raw) {
            int a = 0, b = raw.length();
            while (a < b && !Character.isLetterOrDigit(raw.charAt(a))) a++;
            while (b > a && !Character.isLetterOrDigit(raw.charAt(b - 1))) b--;
            if (a >= b) return new Part(raw, raw, "", "");
            return new Part(raw, raw.substring(0, a), raw.substring(a, b), raw.substring(b));
        }
    }

    private static void add(StringBuilder out, String piece) {
        if (piece.length() == 0) return;
        if (out.length() > 0) out.append(' ');
        out.append(piece);
    }

    private static boolean isArticle(String core) {
        for (String a : ARTICLES) if (a.equalsIgnoreCase(core)) return true;
        return false;
    }

    private String arabicOf(String core) {
        return arabicOf(core, new boolean[1]);
    }

    /**
     * The Arabic of one word: a number, a word we keep in Latin, or a dictionary word.
     * A part the dictionary does not hold is written by the letter rules, and hit[0] says
     * whether any part of it came from the dictionary.
     */
    private String arabicOf(String core, boolean[] hit) {
        if (allDigits(core)) return Fmt.n(core);
        for (String k : KEEP_LATIN) if (k.equalsIgnoreCase(core)) return core;
        String whole = lookup(core);
        if (whole != null) { hit[0] = true; return whole; }
        // MBC2, CCTV7, TV5: letters and digits in one word
        List<String> runs = runs(core);
        if (runs.size() >= 2) {
            StringBuilder b = new StringBuilder();
            for (String run : runs) {
                if (allDigits(run)) { b.append(Fmt.n(run)); continue; }
                boolean[] part = new boolean[1];
                String ar = arabicOf(run, part);
                if (part[0]) hit[0] = true;
                b.append(ar == null ? Translit.toArabic(run) : ar);
            }
            return b.toString();
        }
        // Kaufbei.tv, CGTN-E: a word with a dot, a colon or a dash inside it, read part by part
        if (!plain(core)) {
            StringBuilder b = new StringBuilder();
            int i = 0;
            while (i < core.length()) {
                char c = core.charAt(i);
                int j = i;
                if (Character.isLetterOrDigit(c)) {
                    while (j < core.length() && Character.isLetterOrDigit(core.charAt(j))) j++;
                    boolean[] part = new boolean[1];
                    String ar = arabicOf(core.substring(i, j), part);
                    if (part[0]) hit[0] = true;
                    b.append(ar == null ? Translit.toArabic(core.substring(i, j)) : ar);
                } else {
                    while (j < core.length() && !Character.isLetterOrDigit(core.charAt(j))) j++;
                    b.append(core, i, j);
                }
                i = j;
            }
            return b.toString();
        }
        return null;
    }

    private static boolean plain(String s) {
        for (int i = 0; i < s.length(); i++) {
            if (!Character.isLetterOrDigit(s.charAt(i))) return false;
        }
        return true;
    }

    private static boolean allDigits(String s) {
        if (s.length() == 0) return false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c < '0' || c > '9') return false;
        }
        return true;
    }

    /** Splits a word into its runs of letters and runs of digits. */
    private static List<String> runs(String s) {
        List<String> out = new ArrayList<String>();
        int i = 0;
        while (i < s.length()) {
            boolean digit = Character.isDigit(s.charAt(i));
            int j = i;
            while (j < s.length() && Character.isDigit(s.charAt(j)) == digit) j++;
            out.add(s.substring(i, j));
            i = j;
        }
        return out;
    }
}
