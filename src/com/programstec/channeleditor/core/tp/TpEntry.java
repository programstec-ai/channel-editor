package com.programstec.channeleditor.core.tp;

/** One transponder as a list states it, with the satellite it belongs to. */
public class TpEntry {
    public static final int H = 0;
    public static final int V = 1;
    public static final int L = 2;
    public static final int R = 3;

    /** Orbital position in tenths of a degree, east positive; TpPos.NONE when the list does not say. */
    public final int posTenths;
    public final String satName;
    public final int freqMHz;
    public final int srKsym;
    public final int polar;
    public final String standard;
    public final String updated;

    public TpEntry(int posTenths, String satName, int freqMHz, int srKsym, int polar, String standard) {
        this(posTenths, satName, freqMHz, srKsym, polar, standard, null);
    }

    public TpEntry(int posTenths, String satName, int freqMHz, int srKsym, int polar, String standard,
                   String updated) {
        this.posTenths = posTenths;
        this.satName = satName == null ? "" : satName;
        this.freqMHz = freqMHz;
        this.srKsym = srKsym;
        this.polar = polar;
        this.standard = standard == null ? "" : standard;
        this.updated = updated;
    }

    /** Frequency and polarity are what identify a transponder; the symbol rate is a parameter of it. */
    public String key() { return posTenths + "|" + freqMHz + "|" + polar; }

    public static String polarText(int polar) {
        switch (polar) {
            case V: return "V";
            case L: return "L";
            case R: return "R";
            default: return "H";
        }
    }

    public static int polarOf(String s) {
        if (s == null) return H;
        String p = s.trim().toUpperCase();
        if (p.startsWith("V")) return V;
        if (p.startsWith("L")) return L;
        if (p.startsWith("R")) return R;
        return H;
    }

    public String params() { return freqMHz + " / " + srKsym + " / " + polarText(polar); }

    public String toString() { return TpPos.label(posTenths) + " " + params(); }
}
