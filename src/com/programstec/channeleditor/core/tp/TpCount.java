package com.programstec.channeleditor.core.tp;

import com.programstec.channeleditor.core.Fmt;
import com.programstec.channeleditor.core.Lang;

/**
 * The counted phrase the app puts in front of a number of transponders. Arabic
 * changes the word with the count, so the screen must not glue a number to one
 * fixed form: one transponder, two, three to ten, and eleven upwards each take a
 * different word. English and French carry their own word, so the sentence that
 * holds this phrase must not repeat it.
 */
public final class TpCount {
    private TpCount() {}

    /** The counted phrase in the app's language, ready to drop into a sentence. */
    public static String of(int n, String lang) {
        String code = Lang.normalize(lang);
        if (Lang.FR.equals(code)) return french(n);
        if (Lang.EN.equals(code)) return english(n);
        return arabic(n);
    }

    /**
     * One takes its own word, two takes the dual, three to ten take the plural
     * counted word, and eleven upwards take the singular accusative.
     */
    public static String arabic(int n) {
        int v = Math.abs(n);
        if (v == 1) return "\u062a\u0631\u062f\u062f \u0648\u0627\u062d\u062f";
        if (v == 2) return "\u062a\u0631\u062f\u062f\u064a\u0646";
        if (v >= 3 && v <= 10) return word(v) + " \u062a\u0631\u062f\u062f\u0627\u062a";
        if (v == 0) return Fmt.n(0) + " \u062a\u0631\u062f\u062f";
        return Fmt.n(n) + " \u062a\u0631\u062f\u062f\u064b\u0627";
    }

    /** The numerals three to ten, in the masculine form that "تردد" takes. */
    private static String word(int n) {
        switch (n) {
            case 3: return "\u062b\u0644\u0627\u062b\u0629";
            case 4: return "\u0623\u0631\u0628\u0639\u0629";
            case 5: return "\u062e\u0645\u0633\u0629";
            case 6: return "\u0633\u062a\u0629";
            case 7: return "\u0633\u0628\u0639\u0629";
            case 8: return "\u062b\u0645\u0627\u0646\u064a\u0629";
            case 9: return "\u062a\u0633\u0639\u0629";
            default: return "\u0639\u0634\u0631\u0629";
        }
    }

    public static String english(int n) {
        return n == 1 ? "1 transponder" : n + " transponders";
    }

    public static String french(int n) {
        return n > 1 ? n + " transpondeurs" : n + " transpondeur";
    }

    /** A bare number, for callers that add their own word. */
    public static String plain(int n) { return String.valueOf(n); }
}
