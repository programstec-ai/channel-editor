package com.programstec.channeleditor.core;

/**
 * The padding some receiver files put inside a name. A great many arabizers fill a
 * name with tatweel (kashida) to make it look larger on screen, and some write a
 * control byte in front of the text. The editor drops both, so the name the user
 * reads and the name the app writes are the plain text.
 */
public final class Pad {

    private Pad() {}

    /** The name with tatweel, control bytes and bidi marks removed, spaces tidied. */
    public static String strip(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder(s.length());
        boolean space = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c < 0x20 || c == 0x7F) continue;          // control bytes
            if (c == 0x0640) continue;                     // tatweel / kashida
            if (c == 0x200E || c == 0x200F || c == 0x202A || c == 0x202B
                    || c == 0x202C || c == 0x202D || c == 0x202E) continue; // bidi marks
            if (c == ' ' || c == 0x00A0) { space = true; continue; }
            if (space && b.length() > 0) b.append(' ');
            space = false;
            b.append(c);
        }
        return b.toString();
    }

    /** True when the name carries padding the strip would remove. */
    public static boolean padded(String s) {
        if (s == null) return false;
        return !strip(s).equals(s);
    }
}
