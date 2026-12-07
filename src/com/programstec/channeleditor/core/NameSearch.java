package com.programstec.channeleditor.core;

/**
 * Matching a typed name against channel names.
 * Arabic writes the same name in more than one way, so the letters are folded before comparing:
 * harakat, tatweel and the hamza forms of alef are dropped or unified, and case is ignored.
 */
public final class NameSearch {

    private NameSearch() {
    }

    /** The form two names are compared in. */
    public static String fold(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= 0x064B && c <= 0x065F) continue;   // harakat
            if (c == 0x0670) continue;                   // superscript alef
            if (c == 0x0640) continue;                   // tatweel
            if (c == 0x0623 || c == 0x0625 || c == 0x0622 || c == 0x0671) c = 0x0627; // أ إ آ ٱ
            else if (c == 0x0649) c = 0x064A;            // ى
            else if (c == 0x0629) c = 0x0647;            // ة
            else if (c == 0x0624) c = 0x0648;            // ؤ
            else if (c == 0x0626) c = 0x064A;            // ئ
            b.append(Character.toLowerCase(c));
        }
        return b.toString().trim();
    }

    /** True when the name holds the query, or the query is empty. */
    public static boolean matches(String name, String query) {
        String q = fold(query);
        if (q.length() == 0) return true;
        return fold(name).contains(q);
    }
}
