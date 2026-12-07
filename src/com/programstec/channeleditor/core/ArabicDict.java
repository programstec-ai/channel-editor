package com.programstec.channeleditor.core;

import java.util.HashMap;
import java.util.Map;

/**
 * The built-in channel name dictionary: Latin name to Arabic name, with a short
 * Arabic form for names that would not fit the receiver's field.
 *
 * One entry per line, three fields separated by a vertical bar:
 *   latin|arabic|short
 * The short field may be empty. Blank lines and lines starting with # are ignored.
 */
public final class ArabicDict {

    public static final class Entry {
        public final String latin;
        public final String arabic;
        public final String shortForm;

        Entry(String latin, String arabic, String shortForm) {
            this.latin = latin;
            this.arabic = arabic;
            this.shortForm = shortForm;
        }
    }

    private final Map<String, Entry> byKey = new HashMap<String, Entry>();

    public static ArabicDict parse(String text) {
        ArabicDict d = new ArabicDict();
        if (text == null) return d;
        for (String line : text.split("\n")) {
            String l = line.trim();
            if (l.length() == 0 || l.startsWith("#")) continue;
            String[] f = l.split("\\|", -1);
            if (f.length < 2) continue;
            String latin = f[0].trim();
            String arabic = f[1].trim();
            String shortForm = f.length > 2 ? f[2].trim() : "";
            if (latin.length() == 0 || arabic.length() == 0) continue;
            d.byKey.put(key(latin), new Entry(latin, arabic, shortForm));
        }
        return d;
    }

    /** Folds case, spacing and punctuation so MBC 2, mbc-2 and MBC2 all match. */
    public static String key(String name) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if (Character.isLetterOrDigit(c)) sb.append(Character.toLowerCase(c));
        }
        return sb.toString();
    }

    public Entry lookup(String latinName) {
        if (latinName == null) return null;
        return byKey.get(key(latinName));
    }

    public int size() { return byKey.size(); }
}
