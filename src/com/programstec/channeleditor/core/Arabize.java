package com.programstec.channeleditor.core;

import java.util.ArrayList;
import java.util.List;

/**
 * Turns Latin channel names into Arabic ones, inside the receiver's 32-byte field.
 * The dictionary answers first, the rules answer next, and every result carries
 * where it came from so the review screen can say so.
 */
public final class Arabize {

    public enum Source { DICTIONARY, WORDS, RULES, UNTRANSLATED, ALREADY_ARABIC }

    /** How a name is worked out: whole-name dictionary, word dictionary, or letter rules alone. */
    public enum Method { WORDS, DICT, RULES }

    public static final class Proposal {
        public final Channel channel;
        public final String original;
        public final String arabic;
        public final Source source;
        /** True when this name does not fit the file's room: it is never written as it is. */
        public final boolean tooLong;
        public final int bytes;
        /** Shorter forms built from the name's own words, longest first. */
        public final java.util.List<String> candidates;

        Proposal(Channel channel, String original, String arabic, Source source,
                 boolean tooLong, int bytes) {
            this(channel, original, arabic, source, tooLong, bytes,
                    java.util.Collections.<String>emptyList());
        }

        Proposal(Channel channel, String original, String arabic, Source source,
                 boolean tooLong, int bytes, java.util.List<String> candidates) {
            this.channel = channel;
            this.original = original;
            this.arabic = arabic;
            this.source = source;
            this.tooLong = tooLong;
            this.bytes = bytes;
            this.candidates = candidates == null
                    ? java.util.Collections.<String>emptyList() : candidates;
        }

        public boolean changesName() {
            return source != Source.UNTRANSLATED && source != Source.ALREADY_ARABIC;
        }
    }

    private Arabize() {}

    /** Works out a proposal for every channel, without touching any of them. */
    public static List<Proposal> run(List<Channel> channels, ArabicDict dict) {
        return run(channels, dict, NameField.icon());
    }

    /** The same, for a file whose name field is not the iCon one. */
    public static List<Proposal> run(List<Channel> channels, ArabicDict dict, NameField field) {
        return run(channels, dict, null, Method.WORDS, field);
    }

    /** The same, with the word dictionary and the method he chose on the review screen. */
    public static List<Proposal> run(List<Channel> channels, ArabicDict dict, ArabicWords words,
                                     Method method, NameField field) {
        NameField f = field == null ? NameField.icon() : field;
        List<Proposal> out = new ArrayList<Proposal>(channels.size());
        for (Channel c : channels) out.add(one(c, dict, words, method, f));
        return out;
    }

    public static Proposal one(Channel c, ArabicDict dict) {
        return one(c, dict, NameField.icon());
    }

    public static Proposal one(Channel c, ArabicDict dict, NameField field) {
        return one(c, dict, null, Method.WORDS, field);
    }

    public static Proposal one(Channel c, ArabicDict dict, ArabicWords words, Method method,
                               NameField field) {
        NameField f = field == null ? NameField.icon() : field;
        Method m = method == null ? Method.WORDS : method;
        String original = c.name == null ? "" : c.name.trim();
        if (original.length() == 0) {
            return new Proposal(c, original, "", Source.UNTRANSLATED, false, 0);
        }
        if (hasArabic(original)) {
            return new Proposal(c, original, original, Source.ALREADY_ARABIC, false,
                    f.bytes(original));
        }
        if (m != Method.RULES) {
            ArabicDict.Entry e = dict == null ? null : dict.lookup(original);
            String quality = "";
            if (e == null && dict != null) {
                // A name carrying HD, SD or 4K at the end still uses its plain entry, and the
                // marker is put back after the Arabic, so the entry covers the whole family.
                String[] split = splitQuality(original);
                if (split != null) {
                    e = dict.lookup(split[0]);
                    if (e != null) quality = split[1];
                }
            }
            if (e != null) {
                String full = quality.length() == 0 ? e.arabic : e.arabic + " " + quality;
                if (f.fits(full)) {
                    return new Proposal(c, original, full, Source.DICTIONARY, false, f.bytes(full));
                }
                if (e.shortForm.length() > 0 && f.fits(e.shortForm)) {
                    return new Proposal(c, original, e.shortForm, Source.DICTIONARY, true,
                            f.bytes(e.shortForm));
                }
                return fitted(c, original, full, Source.DICTIONARY, f);
            }
        }
        if (m == Method.WORDS && words != null) {
            String byWord = words.translate(original);
            if (byWord != null && hasArabic(byWord)) {
                return fitted(c, original, byWord, Source.WORDS, f);
            }
        }
        if (m == Method.DICT) {
            return new Proposal(c, original, "", Source.UNTRANSLATED, false, 0);
        }
        String rule = Translit.toArabic(original);
        if (rule.length() == 0 || !hasArabic(rule)) {
            return new Proposal(c, original, "", Source.UNTRANSLATED, false, 0);
        }
        return fitted(c, original, rule, Source.RULES, f);
    }


    /** The quality marker at the end of a name, or null: {name without it, the marker itself}. */
    static String[] splitQuality(String name) {
        String[] parts = name.split("\\s+");
        if (parts.length < 2) return null;
        int last = parts.length;
        while (last > 1 && isQuality(parts[last - 1])) last--;
        if (last == parts.length) return null;
        StringBuilder base = new StringBuilder();
        for (int i = 0; i < last; i++) {
            if (i > 0) base.append(' ');
            base.append(parts[i]);
        }
        StringBuilder tail = new StringBuilder();
        for (int i = last; i < parts.length; i++) {
            if (tail.length() > 0) tail.append(' ');
            tail.append(parts[i]);
        }
        return new String[]{base.toString(), tail.toString()};
    }

    private static boolean isQuality(String word) {
        String w = word.toUpperCase();
        return w.equals("HD") || w.equals("FHD") || w.equals("UHD") || w.equals("SD")
                || w.equals("4K") || w.equals("8K");
    }

    /** A name that fits the field as it is, or the shortened form when it does not. */
    private static Proposal fitted(Channel c, String original, String arabic, Source source,
                                   NameField f) {
        if (f.fits(arabic)) {
            return new Proposal(c, original, arabic, source, false, f.bytes(arabic));
        }
        // Too long for the file: the name is kept whole and never shortened behind his back.
        // Shorter forms are offered beside it for him to choose, and nothing is written.
        return new Proposal(c, original, arabic, source, true, f.bytes(arabic),
                NameFit.candidates(arabic, f));
    }

    /** Writes the accepted proposals into the channels, markers included. */
    public static int apply(List<Proposal> proposals) {
        return apply(proposals, NameField.icon());
    }

    /** The same, for a file whose name field is not the iCon one. */
    public static int apply(List<Proposal> proposals, NameField field) {
        NameField f = field == null ? NameField.icon() : field;
        int n = 0;
        for (Proposal p : proposals) {
            if (!p.changesName() || p.arabic.length() == 0) continue;
            if (p.arabic.equals(p.original)) continue;
            // A name that does not fit is never written, whatever asked for it.
            if (!f.fits(p.arabic)) continue;
            p.channel.rawName = f.raw(p.arabic);
            p.channel.name = p.arabic;
            if (f.marker) p.channel.renamed = 1;
            p.channel.dirtyName = true;
            n++;
        }
        return n;
    }

    /** The same proposal with a name the user typed himself. */
    public static Proposal withName(Proposal p, String name) {
        return withName(p, name, NameField.icon());
    }

    /** The same, for a file whose name field is not the iCon one. */
    public static Proposal withName(Proposal p, String name, NameField field) {
        NameField f = field == null ? NameField.icon() : field;
        String n = name == null ? "" : name.trim();
        if (n.length() == 0) return p;
        boolean tooLong = !f.fits(n);
        return new Proposal(p.channel, p.original, n, Source.RULES, tooLong, f.bytes(n),
                tooLong ? NameFit.candidates(n, f) : java.util.Collections.<String>emptyList());
    }

    public static boolean hasArabic(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= 0x0600 && c <= 0x06FF) return true;
        }
        return false;
    }
}
