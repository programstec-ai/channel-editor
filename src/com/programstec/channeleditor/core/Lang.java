package com.programstec.channeleditor.core;

/**
 * The app's interface language. Arabic is the default whatever the phone is set to;
 * English and French apply only when the user picks them inside the app.
 */
public final class Lang {

    public static final String AR = "ar";
    public static final String EN = "en";
    public static final String FR = "fr";

    /** Codes the app can display, in the order the choice list shows them. */
    public static final String[] SUPPORTED = {AR, EN, FR};

    /** Labels are written in their own language, so they read the same in every locale. */
    public static final String[] LABELS = {"\u0627\u0644\u0639\u0631\u0628\u064a\u0629", "English", "Fran\u00e7ais"};

    private Lang() {
    }

    /** Never returns null: an unset or unknown value falls back to Arabic. */
    public static String normalize(String code) {
        if (code == null) return AR;
        String c = code.trim().toLowerCase();
        if (c.length() > 2) c = c.substring(0, 2);
        for (String s : SUPPORTED) {
            if (s.equals(c)) return c;
        }
        return AR;
    }

    public static boolean isArabic(String code) {
        return AR.equals(normalize(code));
    }

    public static boolean isRightToLeft(String code) {
        return isArabic(code);
    }

    /** Position of a code in the choice list, Arabic first. */
    public static int indexOf(String code) {
        String c = normalize(code);
        for (int i = 0; i < SUPPORTED.length; i++) {
            if (SUPPORTED[i].equals(c)) return i;
        }
        return 0;
    }
}
