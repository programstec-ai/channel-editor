package com.programstec.channeleditor.core;

import java.io.IOException;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.List;

/**
 * The Sunplus DK channel database ("db15"): a 24-byte header, then satellites,
 * transponders, TV channels and radio channels as packed fixed-size records.
 * Four record layouts are in the field. The oldest writes 36-byte satellites,
 * 36-byte transponders and 92, 96 or 100-byte channels; a newer one keeps the
 * satellites but writes 32-byte transponders and 88-byte channels; the
 * country/language firmware writes 32-byte satellites (country entries first),
 * 52-byte transponders and 108 or 112-byte channels; and the db15S firmware
 * writes 32-byte satellites, 32-byte transponders that carry a network name,
 * and 88-byte channels. The first 88 bytes of a channel record are the same in
 * every layout that writes 88 bytes.
 */
public final class Db15 {
    public static final int HEADER = 24;
    public static final int SAT_SIZE = 36;
    /** The country/language firmware writes 32-byte satellite records. */
    public static final int SAT_SIZE_32 = 32;
    public static final int TP_SIZE = 36;
    /** The newer firmware writes 32-byte transponders. */
    public static final int TP_SIZE_32 = 32;
    /** The db15S firmware writes 32-byte satellites and 32-byte transponders that carry a network name. */
    /** The country/language firmware writes 52-byte transponders. */
    public static final int TP_SIZE_52 = 52;
    public static final int NAME_AT = 2;      // channel name, 42 bytes
    public static final int NAME_SIZE = 42;
    /** The country/language firmware puts the name at the start of the record, 40 bytes. */
    public static final int NAME_AT_WIDE = 0;
    public static final int NAME_SIZE_WIDE = 40;
    /** Its channel records carry the kind at this byte instead of the second one. */
    public static final int KIND_AT_WIDE = 41;
    public static final int BLOCK = 44;       // service block shared by every record size

    public static final Charset ARABIC = Charset.forName("windows-1256");
    /** Some Sunplus files store their Arabic names in ISO-8859-6 instead. */
    public static final Charset ARABIC_ISO = Charset.forName("ISO-8859-6");

    private Db15() {}

    public static boolean looksLike(byte[] d) {
        return d != null && d.length >= HEADER + 92
                && d[0] == 'd' && d[1] == 'b' && d[2] == '1' && d[3] == '5';
    }

    public static final class Doc {
        public final byte[] head = new byte[HEADER];
        public final List<byte[]> sats = new ArrayList<byte[]>();
        public final List<byte[]> tps = new ArrayList<byte[]>();
        public final List<byte[]> tv = new ArrayList<byte[]>();
        public final List<byte[]> radio = new ArrayList<byte[]>();
        public int channelSize = 92;
        /** The satellite record size this file uses: 36 in most files, 32 in the country/language ones. */
        public int satSize = SAT_SIZE;
        /** The transponder record size this file uses: 36 in older files, 32 in newer ones, 52 in the country/language ones. */
        public int tpSize = TP_SIZE;
        /** True for the country/language layout, whose satellite array starts with country entries. */
        public boolean satCountries;
        /** The encoding this file's names are written in, decided when it is read. */
        public Charset charset = ARABIC;
    }

    public static Doc parse(byte[] data) throws IOException {
        if (!looksLike(data)) throw new IOException("not db15");
        Doc doc = new Doc();
        System.arraycopy(data, 0, doc.head, 0, HEADER);
        int ntp = u32(data, 8), ntv = u32(data, 12), nrad = u32(data, 16), nsat = u32(data, 20);
        int channels = ntv + nrad;
        if (channels <= 0) throw new IOException("db15 size does not match its counts");
        // Three record layouts are in the field: the older one has 36-byte satellites, 36-byte
        // transponders and 92, 96 or 100-byte channels; the newer one keeps the satellites but
        // writes 32-byte transponders and 88-byte channels; the country/language one writes
        // 32-byte satellites, 52-byte transponders and 108 or 112-byte channels. The transponder
        // frequencies decide between them when more than one divides evenly.
        int tpSize = 0, size = 0, satSize = SAT_SIZE;
        int[][] layouts = {
                { SAT_SIZE, TP_SIZE }, { SAT_SIZE, TP_SIZE_32 }, { SAT_SIZE_32, TP_SIZE_52 },
                { SAT_SIZE_32, TP_SIZE_32 }
        };
        for (int[] lay : layouts) {
            long rest = data.length - HEADER - (long) nsat * lay[0] - (long) ntp * lay[1];
            if (rest <= 0 || rest % channels != 0) continue;
            int s = (int) (rest / channels);
            if (s != 88 && s != 92 && s != 96 && s != 100 && s != 108 && s != 112) continue;
            if (!tpFreqsLookReal(data, nsat, ntp, lay[0], lay[1])) continue;
            satSize = lay[0];
            tpSize = lay[1];
            size = s;
            break;
        }
        if (tpSize == 0) throw new IOException("db15 size does not match its counts");
        doc.satSize = satSize;
        doc.tpSize = tpSize;
        doc.channelSize = size;
        doc.satCountries = satSize == SAT_SIZE_32 && tpSize == TP_SIZE_52;
        int at = HEADER;
        for (int i = 0; i < nsat; i++) { doc.sats.add(slice(data, at, satSize)); at += satSize; }
        for (int i = 0; i < ntp; i++) { doc.tps.add(slice(data, at, tpSize)); at += tpSize; }
        for (int i = 0; i < ntv; i++) { doc.tv.add(slice(data, at, size)); at += size; }
        for (int i = 0; i < nrad; i++) { doc.radio.add(slice(data, at, size)); at += size; }
        doc.charset = detectCharset(doc);
        return doc;
    }

    /** True when most of the first transponders carry a frequency a satellite could use. */
    private static boolean tpFreqsLookReal(byte[] data, int nsat, int ntp, int satSize, int tpSize) {
        int n = Math.min(ntp, 20);
        if (n == 0) return true;
        int freqAt = tpSize == TP_SIZE_52 ? 20 : 16;
        int real = 0;
        for (int i = 0; i < n; i++) {
            int at = HEADER + nsat * satSize + i * tpSize;
            if (at + freqAt + 2 > data.length) return false;
            int freq = u16(data, at + freqAt);
            if (freq >= 1000 && freq <= 22000) real++;
        }
        return real * 2 > n;
    }

    /**
     * Which encoding the names are in. The two differ in what the bytes 0xC0-0xFF
     * become: ISO-8859-6 gives Arabic letters and tatweel where windows-1256 gives
     * Latin letters with accents, so the count of real Arabic letters decides it.
     */
    private static Charset detectCharset(Doc doc) {
        int cp = 0, iso = 0;
        for (byte[] rec : doc.tv) {
            cp += arabicScore(name(rec, ARABIC));
            iso += arabicScore(name(rec, ARABIC_ISO));
        }
        for (byte[] rec : doc.radio) {
            cp += arabicScore(name(rec, ARABIC));
            iso += arabicScore(name(rec, ARABIC_ISO));
        }
        for (byte[] rec : doc.sats) {
            cp += arabicScore(satName(rec, ARABIC));
            iso += arabicScore(satName(rec, ARABIC_ISO));
        }
        return iso > cp ? ARABIC_ISO : ARABIC;
    }

    /** Real Arabic letters in a name, minus the Latin letters with accents a wrong encoding leaves. */
    private static int arabicScore(String s) {
        int n = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= 0x0600 && c <= 0x06FF) n++;
            else if (c >= 0x00C0 && c <= 0x00FF) n -= 2;
        }
        return n;
    }

    public static byte[] toBytes(Doc doc) {
        int n = HEADER + doc.sats.size() * doc.satSize + doc.tps.size() * doc.tpSize
                + (doc.tv.size() + doc.radio.size()) * doc.channelSize;
        byte[] out = new byte[n];
        System.arraycopy(doc.head, 0, out, 0, HEADER);
        w32(out, 8, doc.tps.size());
        w32(out, 12, doc.tv.size());
        w32(out, 16, doc.radio.size());
        w32(out, 20, doc.sats.size());
        int at = HEADER;
        for (byte[] b : doc.sats) { System.arraycopy(b, 0, out, at, b.length); at += b.length; }
        for (byte[] b : doc.tps) { System.arraycopy(b, 0, out, at, b.length); at += b.length; }
        for (byte[] b : doc.tv) { System.arraycopy(b, 0, out, at, b.length); at += b.length; }
        for (byte[] b : doc.radio) { System.arraycopy(b, 0, out, at, b.length); at += b.length; }
        return out;
    }

    // --- record accessors ---

    /** True when the record comes from the country/language layout, whose channel names start at byte 0. */
    private static boolean wide(byte[] rec) { return rec.length >= 108; }

    /** Where this record keeps its name, and how many bytes it may use. */
    public static int nameAt(byte[] rec) { return wide(rec) ? NAME_AT_WIDE : NAME_AT; }

    public static int nameSize(byte[] rec) { return wide(rec) ? NAME_SIZE_WIDE : NAME_SIZE; }

    /** 1 = TV, 2 = radio. */
    public static int kind(byte[] rec) { return wide(rec) ? (rec[KIND_AT_WIDE] & 0xFF) : (rec[1] & 0xFF); }

    public static String name(byte[] rec) { return text(rec, nameAt(rec), nameSize(rec)); }

    public static String name(byte[] rec, Charset cs) { return text(rec, nameAt(rec), nameSize(rec), cs); }

    public static boolean setName(byte[] rec, String value) { return setName(rec, value, ARABIC); }

    public static boolean setName(byte[] rec, String value, Charset cs) {
        int size = nameSize(rec);
        byte[] enc = encode(value, size, cs);
        if (enc == null) return false;
        System.arraycopy(enc, 0, rec, nameAt(rec), size);
        return true;
    }

    public static int tpIndex(byte[] rec) { return u16(rec, BLOCK); }

    public static int serviceId(byte[] rec) { return u16(rec, BLOCK + 2); }

    public static int tsId(byte[] rec) { return u16(rec, BLOCK + 4); }

    public static int networkId(byte[] rec) { return u16(rec, BLOCK + 6); }

    /** One bit per favourite group; 0 means the channel is in no group. */
    public static int favourite(byte[] rec) { return rec[BLOCK + 8] & 0xFF; }

    public static void setFavourite(byte[] rec, int mask) { rec[BLOCK + 8] = (byte) mask; }

    /** Bit 0x10 of the service flags: the box's scan marks scrambled services with it. */
    public static boolean scrambled(byte[] rec) { return (rec[BLOCK + 9] & 0x10) != 0; }

    public static int definition(byte[] rec) { return u16(rec, BLOCK + 10); }

    public static int videoPid(byte[] rec) { return u16(rec, BLOCK + 12) & 0x1FFF; }

    public static int audioPid(byte[] rec) { return u16(rec, BLOCK + 20) & 0x1FFF; }

    public static int pcrPid(byte[] rec) { return u16(rec, BLOCK + 36) & 0x1FFF; }

    public static int pmtPid(byte[] rec) { return u16(rec, BLOCK + 38) & 0x1FFF; }

    /** True when the service has neither a picture nor a sound stream. */
    public static boolean hasNoStreams(byte[] rec) {
        boolean silent = isNoPid(audioPid(rec)) && isNoPid(u16(rec, BLOCK + 28) & 0x1FFF);
        return kind(rec) == 2 ? silent : silent && isNoPid(videoPid(rec));
    }

    private static boolean isNoPid(int pid) { return pid == 0 || pid == 0x1FFF; }

    // --- satellite records ---

    /**
     * True when this record is one of the country/language entries that layout puts in front of
     * the satellites. The db15S layout also writes 32-byte satellites, but its records are all
     * satellites, so only the country/language layout is filtered this way.
     */
    public static boolean satPlaceholder(byte[] rec, Doc doc) {
        return doc != null && doc.satCountries && rec.length == SAT_SIZE_32 && (rec[1] & 0xFF) != 2;
    }

    public static String satName(byte[] rec) { return satName(rec, ARABIC); }

    public static String satName(byte[] rec, Charset cs) {
        return rec.length == SAT_SIZE_32 ? text(rec, 4, 16, cs) : text(rec, 4, 20, cs);
    }

    /** Orbital position in tenths of a degree, without direction. */
    public static int satPosition(byte[] rec) {
        return rec.length == SAT_SIZE_32 ? u32(rec, 20) : u32(rec, 24);
    }

    /**
     * Bit 0x10 of the first byte marks a western position in every layout except db15S, which
     * keeps the same flags without that bit and sets 0x08 of the second byte for the west.
     */
    public static boolean satWest(byte[] rec, Doc doc) {
        boolean db15s = doc != null && !doc.satCountries && doc.satSize == SAT_SIZE_32 && doc.tpSize == TP_SIZE_32;
        return db15s ? (rec[1] & 0x08) != 0 : (rec[0] & 0x10) != 0;
    }

    public static String satLabel(byte[] rec, Doc doc) { return satLabel(rec, doc, ARABIC); }

    public static String satLabel(byte[] rec, Doc doc, Charset cs) {
        int pos = satPosition(rec);
        String dir = satWest(rec, doc) ? "W" : "E";
        String number = Fmt.n(pos / 10) + "." + Fmt.n(pos % 10);
        String name = satName(rec, cs);
        return name == null || name.length() == 0 ? number + dir : name;
    }

    // --- transponder records ---

    /** True when the record comes from the country/language layout, which writes 52-byte transponders. */
    private static boolean tpWide(byte[] rec) { return rec.length == TP_SIZE_52; }

    public static String tpName(byte[] rec) { return text(rec, 0, 16); }

    public static int tpFreq(byte[] rec) { return u16(rec, tpWide(rec) ? 20 : 16); }

    public static int tpSymbolRate(byte[] rec) { return u16(rec, tpWide(rec) ? 24 : 18); }

    public static int tpSatIndex(byte[] rec) { return u16(rec, tpWide(rec) ? 26 : 20); }

    public static int tpId(byte[] rec) { return u16(rec, tpWide(rec) ? 16 : 22); }

    /** 0 = horizontal, 1 = vertical; the country/language layout keeps it in a single byte of its own. */
    public static int tpPolar(byte[] rec) { return rec[tpWide(rec) ? 19 : 24] & 0xFF; }

    // --- transponder writing ---

    /** A transponder record for a satellite the file already has; it carries no services. */
    public static byte[] newTp(int satIndex, int freq, int symbolRate, int polar, int tpId) {
        return newTp(satIndex, freq, symbolRate, polar, tpId, TP_SIZE);
    }

    public static byte[] newTp(int satIndex, int freq, int symbolRate, int polar, int tpId, int tpSize) {
        byte[] rec = new byte[tpSize];
        if (tpSize == TP_SIZE_52) {
            w16(rec, 16, tpId);
            rec[18] = 1;
            rec[19] = (byte) polar;
            w16(rec, 20, freq);
            w16(rec, 24, symbolRate);
            w16(rec, 26, satIndex);
            return rec;
        }
        w16(rec, 16, freq);
        w16(rec, 18, symbolRate);
        w16(rec, 20, satIndex);
        w16(rec, 22, tpId);
        rec[24] = (byte) polar;
        return rec;
    }

    public static void setTpFreq(byte[] rec, int freq) { w16(rec, tpWide(rec) ? 20 : 16, freq); }

    public static void setTpSymbolRate(byte[] rec, int symbolRate) { w16(rec, tpWide(rec) ? 24 : 18, symbolRate); }

    public static void setTpPolar(byte[] rec, int polar) { rec[tpWide(rec) ? 19 : 24] = (byte) polar; }

    // --- bytes and text ---

    static byte[] slice(byte[] data, int at, int size) {
        byte[] out = new byte[size];
        System.arraycopy(data, at, out, 0, size);
        return out;
    }

    static int u16(byte[] b, int at) {
        return (b[at] & 0xFF) | ((b[at + 1] & 0xFF) << 8);
    }

    static int u32(byte[] b, int at) {
        return (b[at] & 0xFF) | ((b[at + 1] & 0xFF) << 8) | ((b[at + 2] & 0xFF) << 16) | ((b[at + 3] & 0xFF) << 24);
    }

    static void w16(byte[] b, int at, int v) {
        b[at] = (byte) v;
        b[at + 1] = (byte) (v >> 8);
    }

    static void w32(byte[] b, int at, int v) {
        b[at] = (byte) v;
        b[at + 1] = (byte) (v >> 8);
        b[at + 2] = (byte) (v >> 16);
        b[at + 3] = (byte) (v >> 24);
    }

    public static String text(byte[] rec, int at, int size) { return text(rec, at, size, ARABIC); }

    public static String text(byte[] rec, int at, int size, Charset cs) {
        int end = at;
        while (end < at + size && rec[end] != 0) end++;
        String s = new String(rec, at, end - at, cs);
        return s.trim();
    }

    /** The text as a fixed field, or null when it does not fit. */
    public static byte[] encode(String value, int size) { return encode(value, size, ARABIC); }

    /**
     * The text as a fixed field in the file's own encoding. A letter the encoding
     * cannot hold is left out rather than written as a question mark, so a name is
     * never spoiled by a character the receiver could not show anyway.
     */
    public static byte[] encode(String value, int size, Charset cs) {
        String v = value == null ? "" : value.trim();
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        for (int i = 0; i < v.length(); i++) {
            String one = v.substring(i, i + 1);
            byte[] raw = one.getBytes(cs);
            if (raw.length != 1) continue;                       // not in this encoding
            if (!new String(raw, cs).equals(one)) continue;      // not round-trip safe
            if (out.size() + 1 > size) return null;
            out.write(raw[0]);
        }
        byte[] text = out.toByteArray();
        byte[] field = new byte[size];
        System.arraycopy(text, 0, field, 0, text.length);
        return field;
    }
}
