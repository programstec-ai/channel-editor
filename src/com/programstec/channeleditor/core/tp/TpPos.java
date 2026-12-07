package com.programstec.channeleditor.core.tp;

import com.programstec.channeleditor.core.Satellite;

/**
 * Orbital positions, kept as tenths of a degree with east positive, so 13.0E is
 * 130 and 7.0W is -70. Everything that matches a satellite against a list goes
 * through this class; a satellite is never matched by its name.
 */
public final class TpPos {
    public static final int NONE = Satellite.NO_POSITION;

    private TpPos() {}

    /** Reads "7.0W", "7W", "13.0E", "13e", "0.8W", or a bare number already in tenths such as "-70". */
    public static int parse(String raw) {
        if (raw == null) return NONE;
        String s = raw.trim().toUpperCase();
        if (s.length() == 0 || s.length() > 12) return NONE;
        int sign = 1;
        if (s.charAt(0) == '-') { sign = -1; s = s.substring(1).trim(); }
        if (s.length() == 0) return NONE;
        char last = s.charAt(s.length() - 1);
        boolean hasDir = false;
        if (last == 'W') { sign = -1; hasDir = true; s = s.substring(0, s.length() - 1).trim(); }
        else if (last == 'E') { hasDir = true; s = s.substring(0, s.length() - 1).trim(); }
        if (s.length() == 0) return NONE;
        int dot = s.indexOf('.');
        String whole = dot < 0 ? s : s.substring(0, dot);
        String frac = dot < 0 ? "" : s.substring(dot + 1);
        if (!digits(whole) || !digitsOrEmpty(frac) || frac.length() > 1) return NONE;
        int w;
        try { w = Integer.parseInt(whole); } catch (NumberFormatException e) { return NONE; }
        int f = frac.length() == 0 ? 0 : (frac.charAt(0) - '0');
        int tenths = (dot < 0 && !hasDir) ? w : w * 10 + f;
        if (tenths > 1800) return NONE;
        return sign * tenths;
    }

    /** "7.0W", "13.0E", in plain digits; the screen formats its own digits. */
    public static String label(int tenths) {
        if (tenths == NONE) return "";
        int abs = Math.abs(tenths);
        return (abs / 10) + "." + (abs % 10) + (tenths < 0 ? "W" : "E");
    }

    public static boolean known(int tenths) { return tenths != NONE; }

    private static boolean digits(String s) {
        if (s.length() == 0) return false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c < '0' || c > '9') return false;
        }
        return true;
    }

    private static boolean digitsOrEmpty(String s) { return s.length() == 0 || digits(s); }
}
