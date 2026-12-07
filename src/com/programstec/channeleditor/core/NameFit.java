package com.programstec.channeleditor.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Shorter forms of a name that does not fit the file's own room, worked out by rules, in the
 * app, with no network and no model. Every candidate is built from the original's own words:
 * the words that are almost always droppable here are removed first, then trailing words, and
 * only then a small fixed table of shorter synonyms. A candidate is never a mid-word cut and
 * never a word the original did not have, and a candidate that still does not fit is dropped.
 */
public final class NameFit {

    /** Words that carry almost nothing in a channel name: the same in Arabic and in Latin. */
    private static final Set<String> DROP = new HashSet<String>(Arrays.asList(
            "قناة", "القناة", "قناه", "بث", "مباشر", "تلفزيون",
            "hd", "sd", "tv", "fhd", "uhd", "4k", "8k", "channel", "live"));

    /** The only substitutions allowed, and only after the words above are gone. */
    private static final String[][] SYNONYMS = {
            {"الوثائقية", "وثائقية"},
            {"الإخبارية", "أخبار"},
            {"الرياضية", "رياضة"},
            {"الفضائية", "فضائية"},
    };

    /** How many forms one name may be offered. */
    private static final int MOST = 3;

    private NameFit() {
    }

    /**
     * Two or three shorter forms, longest first, or an empty list when the name is already
     * short enough or nothing can be built from its own words.
     */
    public static List<String> candidates(String name, NameField f) {
        List<String> out = new ArrayList<String>();
        if (name == null || f == null) return out;
        String n = clean(name);
        if (n.length() == 0 || f.fits(n)) return out;

        List<String> words = new ArrayList<String>();
        for (String w : n.split(" ")) if (!DROP.contains(w.toLowerCase())) words.add(w);

        add(out, join(words), n, f);
        for (int i = words.size() - 1; i >= 1; i--) add(out, join(words.subList(0, i)), n, f);

        List<String> syn = new ArrayList<String>();
        for (String w : words) syn.add(shorten(w));
        if (!syn.equals(words)) {
            add(out, join(syn), n, f);
            for (int i = syn.size() - 1; i >= 1; i--) add(out, join(syn.subList(0, i)), n, f);
        }

        final NameField field = f;
        Collections.sort(out, new Comparator<String>() {
            public int compare(String a, String b) { return field.bytes(b) - field.bytes(a); }
        });
        while (out.size() > MOST) out.remove(out.size() - 1);
        return out;
    }

    /** Tatweel out, spaces collapsed: the same shape the file's own name would take. */
    static String clean(String s) {
        return s.replace("\u0640", "").trim().replaceAll("\\s+", " ");
    }

    private static String join(List<String> words) {
        StringBuilder b = new StringBuilder();
        for (String w : words) {
            if (b.length() > 0) b.append(' ');
            b.append(w);
        }
        return b.toString();
    }

    private static String shorten(String word) {
        for (String[] pair : SYNONYMS) if (pair[0].equals(word)) return pair[1];
        return word;
    }

    private static void add(List<String> out, String candidate, String original, NameField f) {
        String c = clean(candidate);
        if (c.length() == 0 || c.equals(original)) return;
        if (!f.fits(c)) return;
        if (!out.contains(c)) out.add(c);
    }
}
