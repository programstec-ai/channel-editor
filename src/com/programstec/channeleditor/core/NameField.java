package com.programstec.channeleditor.core;

import java.nio.charset.Charset;

/**
 * How much room one file gives a channel name, and in which encoding. The iCon
 * files take a marker byte and 32 bytes of text; the other boxes take more, and
 * each in its own encoding, so a name is always fitted to the file it goes into.
 */
public final class NameField {
    private static final Charset UTF8 = Charset.forName("UTF-8");
    private static final Charset CP1256 = Charset.forName("windows-1256");
    private static final Charset UTF16LE = Charset.forName("UTF-16LE");

    private static final NameField ICON = new NameField(DvbText.MAX_NAME_BYTES, UTF8, true, "icon");
    private static final NameField SUNPLUS = new NameField(42, CP1256, false, "db15");
    private static final NameField ENIGMA = new NameField(80, UTF8, false, "enigma");
    private static final NameField HELLO = new NameField(120, UTF16LE, false, "hb8");
    private static final NameField TEXT = new NameField(120, UTF8, false, "text");

    /** Text bytes the field takes, marker not counted. */
    public final int maxBytes;
    public final Charset charset;
    /** The iCon files keep a charset byte in front of the text. */
    public final boolean marker;
    /** Where this field belongs, for tests and notes. */
    public final String name;

    private NameField(int maxBytes, Charset charset, boolean marker, String name) {
        this.maxBytes = maxBytes;
        this.charset = charset;
        this.marker = marker;
        this.name = name;
    }

    /** iCon .nsvc and .ngz: marker byte, then 32 bytes of UTF-8. */
    public static NameField icon() { return ICON; }

    /** Sunplus db15: 42 bytes of windows-1256, one byte to an Arabic letter. */
    public static NameField sunplus() { return SUNPLUS; }

    /** Enigma2 lamedb: one UTF-8 line, no fixed field. */
    public static NameField enigma() { return ENIGMA; }

    /** Hello Box 8: UTF-16LE field of a record. */
    public static NameField helloBox() { return HELLO; }

    /** The files that keep names as plain text: XML, and the SQLite boxes. */
    public static NameField text() { return TEXT; }

    public int bytes(String s) {
        String v = s == null ? "" : s;
        return v.getBytes(charset).length;
    }

    public boolean fits(String s) {
        return bytes(s) <= maxBytes;
    }

    /**
     * The name cut down to fit the field: whole words first, then characters.
     * Returns the name unchanged when it already fits.
     */
    public String fit(String s) {
        if (s == null) return "";
        String n = s.trim();
        if (fits(n)) return n;
        String[] words = n.split("\\s+");
        StringBuilder keep = new StringBuilder();
        for (String w : words) {
            String cand = keep.length() == 0 ? w : keep + " " + w;
            if (bytes(cand) <= maxBytes) {
                keep.setLength(0);
                keep.append(cand);
            } else {
                break;
            }
        }
        if (keep.length() > 0) return keep.toString();
        String cut = n;
        while (cut.length() > 1 && bytes(cut) > maxBytes) {
            cut = cut.substring(0, cut.length() - 1);
        }
        return cut.trim();
    }

    /**
     * The bytes a raw name column takes, or null when the file keeps no raw name.
     * Only the iCon files carry one.
     */
    public byte[] raw(String s) {
        return marker ? DvbText.encode(s) : null;
    }
}
