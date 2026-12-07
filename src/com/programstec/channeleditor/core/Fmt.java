package com.programstec.channeleditor.core;

/** Numbers: Arabic-Indic digits in Arabic, Western digits in English and French. */
public final class Fmt {
    private static final char[] AR = {'\u0660','\u0661','\u0662','\u0663','\u0664','\u0665','\u0666','\u0667','\u0668','\u0669'};
    private static boolean arabicDigits = true;

    private Fmt() {}

    public static void setArabicDigits(boolean on) { arabicDigits = on; }

    public static boolean arabicDigits() { return arabicDigits; }

    public static String n(int v) { return n(String.valueOf(v)); }

    public static String n(long v) { return n(String.valueOf(v)); }

    public static String n(String s) {
        if (!arabicDigits || s == null) return s == null ? "" : s;
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= '0' && c <= '9') b.append(AR[c - '0']); else b.append(c);
        }
        return b.toString();
    }

    /** A version like 1.1 with Arabic-Indic digits and the Arabic decimal separator. */
    public static String version(String s) {
        if (s == null) return "";
        String t = n(s);
        return arabicDigits ? t.replace('.', '\u066B') : t;
    }

    /** Accepts Arabic-Indic and Western digits. Returns -1 when the text is not a number. */
    public static int parse(String text) {
        if (text == null) return -1;
        String t = text.trim();
        if (t.isEmpty()) return -1;
        StringBuilder b = new StringBuilder(t.length());
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            if (c >= '\u0660' && c <= '\u0669') b.append((char) ('0' + (c - '\u0660')));
            else if (c >= '\u06F0' && c <= '\u06F9') b.append((char) ('0' + (c - '\u06F0')));
            else if (c >= '0' && c <= '9') b.append(c);
            else return -1;
        }
        try {
            long v = Long.parseLong(b.toString());
            if (v > Integer.MAX_VALUE) return -1;
            return (int) v;
        } catch (NumberFormatException e) {
            return -1;
        }
    }
}
