package com.programstec.channeleditor.core;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;

/** DVB-SI service name byte strings: leading charset byte, then the text bytes. */
public final class DvbText {
    public static final byte PREFIX_UTF8 = 0x15;
    /** Marker the receiver uses for a name that is plain Latin text. */
    public static final byte PREFIX_LATIN = 0x05;
    /**
     * The text the name field takes, after its marker byte. His own files carry names of
     * exactly 32 text bytes, so 32 is what the firmware accepts; the marker sits outside.
     */
    public static final int MAX_NAME_BYTES = 32;
    private static final Charset UTF8 = Charset.forName("UTF-8");
    private static final Charset LATIN1 = Charset.forName("ISO-8859-1");
    /** Arabic written by older tools without a Unicode marker: one byte per letter. */
    private static final Charset ARABIC_LEGACY = Charset.forName("ISO-8859-6");
    /** Turkish written by older tools without a Unicode marker: one byte per letter. */
    private static final Charset TURKISH_LEGACY = Charset.forName("ISO-8859-9");

    private DvbText() {}

    public static String decode(byte[] raw) {
        if (raw == null || raw.length == 0) return "";
        int start = 0;
        if ((raw[0] & 0xff) < 0x20) start = 1;
        String s = tryUtf8(raw, start, raw.length - start);
        if (s == null) {
            String latin = new String(raw, start, raw.length - start, LATIN1);
            // His own file carries names written in ISO-8859-6 Arabic by an older tool. Read
            // as Latin they are gibberish: «ÇäåÌÏ HD» where the file means «المجد HD». When
            // the Latin reading holds no Arabic at all and the ISO-8859-6 reading is mostly
            // Arabic, the file means the Arabic one.
            String legacy = tryCharset(raw, start, raw.length - start, ARABIC_LEGACY);
            if (legacy != null && looksArabic(legacy) && !hasArabic(latin)) {
                s = legacy;
            } else if (looksTurkishLegacy(latin)) {
                // Same story in Turkish: «EKOTÜRK» written in ISO-8859-9 reads as
                // «EKOTÞRK» in Latin. The six letters where ISO-8859-9 differs from
                // Latin-1 (Ğ İ Ş ğ ı ş, read as Ð Ý Þ ð ý þ) are the tell.
                String turkish = tryCharset(raw, start, raw.length - start, TURKISH_LEGACY);
                s = turkish != null ? turkish : latin;
            } else {
                s = latin;
            }
        }
        return s.trim();
    }

    /**
     * True when the text reads as Arabic words rather than as letters that merely happen to
     * fall inside the Arabic block. Bytes that are not Arabic at all still map to Arabic
     * letters under ISO-8859-6, and reading those as Arabic would trade one gibberish for
     * another: such a reading carries far more of the rare letters than Arabic prose does.
     */
    private static boolean looksArabic(String s) {
        int arabic = 0, other = 0, common = 0, rare = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= 0x0600 && c <= 0x06FF) {
                arabic++;
                if (RARE.indexOf(c) >= 0) rare++;
                else if (Character.isLetter(c)) common++;
            } else if (c > 0x7f || Character.isLetterOrDigit(c)) {
                other++;
            }
        }
        return arabic >= 2 && arabic >= other && rare <= common / 2;
    }

    /**
     * True when a Latin-1 reading is really ISO-8859-9 Turkish: at least one of the six
     * letters where the two tables differ (Ð Ý Þ ð ý þ for Ğ İ Ş ğ ı ş), and no more than
     * one accented letter outside the Turkish set, because a Greek or other legacy text
     * read as Latin carries many of those and is not Turkish.
     */
    private static boolean looksTurkishLegacy(String s) {
        boolean sign = false;
        int foreign = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if ("\u00D0\u00DD\u00DE\u00F0\u00FD\u00FE".indexOf(c) >= 0) sign = true;
            else if (c > 0x7f && TURKISH_LETTERS.indexOf(c) < 0) foreign++;
        }
        return sign && foreign <= 1;
    }

    /** The letters ISO-8859-9 adds to ASCII, in both cases. */
    private static final String TURKISH_LETTERS =
            "\u00E7\u00C7\u015F\u015E\u011F\u011E\u0131\u0130\u00F6\u00D6\u00FC\u00DC";

    /** The Arabic letters that carry the words of a channel name, and the ones that do not. */
    private static final String RARE = "ثذصضطظغءؤئة";

    private static boolean hasArabic(String s) {
        for (int i = 0; i < s.length(); i++) {
            if (s.charAt(i) >= 0x0600 && s.charAt(i) <= 0x06FF) return true;
        }
        return false;
    }

    private static String tryCharset(byte[] b, int off, int len, Charset cs) {
        if (len <= 0) return "";
        CharsetDecoder dec = cs.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT);
        try {
            return dec.decode(ByteBuffer.wrap(b, off, len)).toString();
        } catch (CharacterCodingException e) {
            return null;
        }
    }

    /** Encodes a name with the marker its own content calls for. */
    public static byte[] encode(String name) {
        return encode(name, hasNonAscii(name) ? PREFIX_UTF8 : PREFIX_LATIN);
    }

    /** True when the name needs the UTF-8 marker rather than the plain Latin one. */
    public static boolean hasNonAscii(String name) {
        for (int i = 0; i < name.length(); i++) {
            if (name.charAt(i) > 0x7f) return true;
        }
        return false;
    }

    /** True when the name fits the field, marker not counted. */
    public static boolean fits(String name) {
        return textBytes(name) <= MAX_NAME_BYTES;
    }

    /**
     * The name cut down to fit the field: whole words first, then characters.
     * Returns the name unchanged when it already fits.
     */
    public static String fit(String name) {
        if (name == null) return "";
        String n = name.trim();
        if (fits(n)) return n;
        int budget = MAX_NAME_BYTES;
        String[] words = n.split("\\s+");
        StringBuilder keep = new StringBuilder();
        for (String w : words) {
            String cand = keep.length() == 0 ? w : keep + " " + w;
            if (cand.getBytes(UTF8).length <= budget) {
                keep.setLength(0);
                keep.append(cand);
            } else {
                break;
            }
        }
        if (keep.length() > 0) return keep.toString();
        String cut = n;
        while (cut.length() > 1 && cut.getBytes(UTF8).length > budget) {
            cut = cut.substring(0, cut.length() - 1);
        }
        return cut.trim();
    }

    public static byte[] encode(String name, byte prefix) {
        byte[] u = Pad.strip(name).getBytes(UTF8);
        byte[] out = new byte[u.length + 1];
        out[0] = prefix;
        System.arraycopy(u, 0, out, 1, u.length);
        return out;
    }

    /** The text bytes alone, which is what the 32-byte limit counts. */
    public static int textBytes(String name) {
        return name == null ? 0 : name.getBytes(UTF8).length;
    }

    /** Byte length the name would occupy inside the file, marker included. */
    public static int byteLength(String name) {
        return textBytes(name) + 1;
    }

    public static boolean isUtf8(byte[] raw) {
        if (raw == null || raw.length == 0) return true;
        int start = ((raw[0] & 0xff) < 0x20) ? 1 : 0;
        return tryUtf8(raw, start, raw.length - start) != null;
    }

    private static String tryUtf8(byte[] b, int off, int len) {
        if (len <= 0) return "";
        CharsetDecoder dec = UTF8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT);
        try {
            return dec.decode(ByteBuffer.wrap(b, off, len)).toString();
        } catch (CharacterCodingException e) {
            return null;
        }
    }

    public static byte[] concat(byte[] a, byte[] b) {
        ByteArrayOutputStream o = new ByteArrayOutputStream(a.length + b.length);
        o.write(a, 0, a.length);
        o.write(b, 0, b.length);
        return o.toByteArray();
    }
}
