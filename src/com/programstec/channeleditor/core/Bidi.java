package com.programstec.channeleditor.core;

/** Keeps a name taken from the file from being reordered by the Arabic line around it. */
public final class Bidi {

    private Bidi() {}

    /**
     * The name as it stands, trimmed, with a left-to-right mark at each end. The marks are
     * zero width: they do not change the letters, they stop the equals sign and the digits
     * that receivers put in front of a satellite name from jumping to the other end of the line.
     */
    public static String name(String raw) {
        if (raw == null) return "";
        String t = raw.trim();
        if (t.length() == 0) return "";
        return "\u200E" + t + "\u200E";
    }
}
