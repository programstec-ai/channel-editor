package com.programstec.channeleditor.core;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.List;

/**
 * Hello Box 8 "presetdata" file: an LZMA-alone container holding a flat list of
 * records, each a list of [id byte][UTF-16LE text][00 00] fields.
 */
public final class Hb8 {

    public static final String MAGIC = "presetdata";
    private static final Charset UTF16LE = Charset.forName("UTF-16LE");

    // channel columns
    public static final int CH_NAME = 0;
    public static final int CH_FREQ = 5;
    public static final int CH_SYM = 6;
    public static final int CH_POL = 7;
    public static final int CH_SCRAMBLED = 10;
    public static final int CH_S_TYPE = 14;
    public static final int CH_LOGIC = 28;
    public static final int CH_FAV = 30;

    // satellite columns
    public static final int SAT_NAME = 0;

    private Hb8() {
    }

    public static final class Field {
        public int id;
        public String text;

        public Field(int id, String text) {
            this.id = id;
            this.text = text;
        }
    }

    public static final class Rec {
        public final List<Field> fields = new ArrayList<Field>();

        public String get(int index) {
            return index < fields.size() ? fields.get(index).text : "";
        }

        public int firstId() {
            return fields.isEmpty() ? -1 : fields.get(0).id;
        }

        public String first() {
            return fields.isEmpty() ? "" : fields.get(0).text;
        }

        public void set(int index, String text) {
            while (fields.size() <= index) fields.add(new Field(fields.size(), ""));
            fields.get(index).text = text;
        }

        public boolean isSatellite() {
            return firstId() == 0 && first().startsWith("*");
        }

        public boolean isTransponder() {
            return firstId() == 5;
        }
    }

    public static final class Doc {
        public int columns;
        public final List<Rec> recs = new ArrayList<Rec>();

        public byte[] serialize() {
            ByteArrayOutputStream out = new ByteArrayOutputStream(1 << 18);
            byte[] magic = MAGIC.getBytes(Charset.forName("US-ASCII"));
            out.write(magic, 0, magic.length);
            out.write((recs.size() >>> 8) & 0xFF);
            out.write(recs.size() & 0xFF);
            out.write((columns >>> 8) & 0xFF);
            out.write(columns & 0xFF);
            for (Rec r : recs) {
                for (int i = 0; i < r.fields.size(); i++) {
                    Field f = r.fields.get(i);
                    int id = i == 0 ? (f.id | 0x80) : f.id;
                    out.write(id & 0xFF);
                    byte[] text = f.text.getBytes(UTF16LE);
                    out.write(text, 0, text.length);
                    out.write(0);
                    out.write(0);
                }
            }
            return out.toByteArray();
        }

        public static Doc parse(byte[] raw) throws IOException {
            if (raw.length < 14) throw new IOException("short");
            String magic = new String(raw, 0, 10, Charset.forName("US-ASCII"));
            if (!MAGIC.equals(magic)) throw new IOException("not presetdata");
            Doc d = new Doc();
            int nrec = ((raw[10] & 0xFF) << 8) | (raw[11] & 0xFF);
            d.columns = ((raw[12] & 0xFF) << 8) | (raw[13] & 0xFF);
            int p = 14;
            int n = raw.length;
            Rec cur = null;
            while (p < n) {
                int b = raw[p++] & 0xFF;
                if ((b & 0x80) != 0) {
                    cur = new Rec();
                    d.recs.add(cur);
                }
                if (cur == null) throw new IOException("record without start");
                int id = b & 0x7F;
                int q = p;
                while (q + 1 < n && !(raw[q] == 0 && raw[q + 1] == 0 && ((q - p) & 1) == 0)) q++;
                String text = new String(raw, p, q - p, UTF16LE);
                cur.fields.add(new Field(id, text));
                p = q + 2;
            }
            if (d.recs.size() != nrec) throw new IOException("record count " + d.recs.size() + " not " + nrec);
            return d;
        }
    }

    /** True when the bytes are an LZMA-alone stream whose content is presetdata. */
    public static boolean looksLike(byte[] file) {
        if (!Lzma.looksLikeAlone(file)) return false;
        try {
            byte[] raw = Lzma.decodeAlone(file);
            if (raw.length < 10) return false;
            return MAGIC.equals(new String(raw, 0, 10, Charset.forName("US-ASCII")));
        } catch (Throwable t) {
            return false;
        }
    }

    public static byte[] decode(byte[] file) throws IOException {
        return Lzma.decodeAlone(file);
    }

    public static byte[] encode(byte[] raw) {
        return Lzma.encodeAlone(raw);
    }
}
