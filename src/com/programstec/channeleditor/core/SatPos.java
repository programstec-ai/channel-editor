package com.programstec.channeleditor.core;

/**
 * A satellite's orbital position, said the way Arabic says it: «سبع درجات غرب».
 * The files keep the position in tenths of a degree, east positive.
 */
public final class SatPos {
    private SatPos() {}

    /** Counting 3 to 10, which takes the masculine form before a feminine plural. */
    private static final String[] MASC = {
            "", "واحد", "اثنان", "ثلاث", "أربع", "خمس", "ست", "سبع", "ثمان", "تسع", "عشر"};
    /** Counting 11 and up, and the units inside 21 to 99, before a singular noun. */
    private static final String[] FEM = {
            "صفر", "إحدى", "اثنتا", "ثلاث", "أربع", "خمس", "ست", "سبع", "ثماني", "تسع",
            "عشر", "إحدى عشرة", "اثنتا عشرة", "ثلاث عشرة", "أربع عشرة", "خمس عشرة",
            "ست عشرة", "سبع عشرة", "ثماني عشرة", "تسع عشرة"};
    private static final String[] TENS = {
            "", "عشرة", "عشرون", "ثلاثون", "أربعون", "خمسون", "ستون", "سبعون", "ثمانون", "تسعون"};

    /** 0 to 99 in words, masculine; other numbers are left as digits, in his digits. */
    public static String words(int n) {
        int v = n < 0 ? -n : n;
        if (v < 20) return v < FEM.length ? FEM[v] : String.valueOf(v);
        if (v > 99) return Fmt.n(String.valueOf(v));
        int t = v / 10, o = v % 10;
        return o == 0 ? TENS[t] : FEM[o] + " و" + TENS[t];
    }

    public static boolean hasPosition(int posTenths) {
        return posTenths != Satellite.NO_POSITION;
    }

    /** The position as an Arabic phrase, or "" when the file stores none. */
    public static String arabic(int posTenths) {
        if (posTenths == Satellite.NO_POSITION) return "";
        int t = posTenths;
        boolean west = false;
        if (t < 0) { west = true; t = -t; }
        if (t > 1800) { t = 3600 - t; west = !west; }
        int deg = t / 10, frac = t % 10;
        StringBuilder b = new StringBuilder();
        if (deg > 0) b.append(degree(deg));
        if (frac != 0) {
            if (deg == 0) {
                b.append(frac == 5 ? "نصف درجة" : FEM[frac] + " أعشار درجة");
            } else {
                b.append(" و");
                b.append(frac == 5 ? "نصف" : MASC[frac] + " من عشرة");
            }
        }
        b.append(west ? " غرب" : " شرق");
        return b.toString();
    }

    private static String degree(int d) {
        if (d == 1) return "درجة واحدة";
        if (d == 2) return "درجتان";
        if (d >= 3 && d <= 10) return MASC[d] + " درجات";
        return words(d) + " درجة";
    }

    /** The position as a number with its direction letter, for English and French. */
    public static String numeric(int posTenths, String east, String west) {
        if (posTenths == Satellite.NO_POSITION) return "";
        int t = posTenths;
        boolean isWest = false;
        if (t < 0) { isWest = true; t = -t; }
        if (t > 1800) { t = 3600 - t; isWest = !isWest; }
        String deg = (t / 10) + "." + (t % 10);
        return deg + "° " + (isWest ? west : east);
    }
}
