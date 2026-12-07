package com.programstec.channeleditor.core;

import java.io.IOException;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A Bego channel file (.chl): JSON objects written one after another with nothing
 * between them, all on one line. Five record types: index, sat, tp, ch and fav.
 *
 * The parser records where each object starts and ends in the file, and where each
 * value sits inside it, so a write can patch only the values that changed and copy
 * every other byte the receiver wrote exactly as it was.
 */
public final class ChlDoc {

    private static final Charset UTF8 = Charset.forName("UTF-8");

    /** A token the parser does not read as a number, a string or a list: kept as written. */
    public static final class Raw {
        public final String text;

        Raw(String text) {
            this.text = text;
        }
    }

    /** One record: its byte span in the file, plus its fields. */
    public static final class Obj {
        public final int start;
        public final int end;
        public final String type;
        final Map<String, Object> fields;
        /** Where each top-level value sits in the file, so a write can patch it in place. */
        final Map<String, int[]> spans;
        /** Values this session changed, written in place of the ones in the file. */
        final Map<String, Object> changes = new LinkedHashMap<String, Object>();
        /** True for a record this session added: it has no span and is written out in full. */
        public boolean isNew;

        Obj(int start, int end, String type, Map<String, Object> fields, Map<String, int[]> spans) {
            this.start = start;
            this.end = end;
            this.type = type;
            this.fields = fields;
            this.spans = spans;
        }

        public String str(String key) {
            Object v = get(key);
            return v instanceof String ? (String) v : "";
        }

        public int num(String key) {
            Object v = get(key);
            if (v instanceof Integer) return ((Integer) v).intValue();
            if (v instanceof Double) return (int) Math.round(((Double) v).doubleValue());
            if (v instanceof String) {
                try {
                    return Integer.parseInt(((String) v).trim());
                } catch (Exception e) {
                    return 0;
                }
            }
            return 0;
        }

        /** The strings of a list field, empty when the field is missing or holds objects. */
        @SuppressWarnings("unchecked")
        public List<String> list(String key) {
            List<String> out = new ArrayList<String>();
            Object v = get(key);
            if (v instanceof List) {
                for (Object o : (List<Object>) v) if (o instanceof String) out.add((String) o);
            }
            return out;
        }

        /** The objects of a list field, such as the audio tracks of a channel. */
        @SuppressWarnings("unchecked")
        public List<Obj> objects(String key) {
            List<Obj> out = new ArrayList<Obj>();
            Object v = get(key);
            if (v instanceof List) {
                for (Object o : (List<Object>) v) if (o instanceof Obj) out.add((Obj) o);
            }
            return out;
        }

        /** The value of a field as this session last set it, or as the file holds it. */
        public Object get(String key) {
            return changes.containsKey(key) ? changes.get(key) : fields.get(key);
        }

        /** The value the file itself holds, whatever this session changed. */
        public Object original(String key) {
            return fields.get(key);
        }

        /** Remembers a new value for one field; written with the next save. */
        public void set(String key, Object value) {
            changes.put(key, value);
        }

        public boolean isDirty() {
            return !changes.isEmpty();
        }
    }

    public final byte[] data;
    public Obj index;
    public final List<Obj> sats = new ArrayList<Obj>();
    public final List<Obj> tps = new ArrayList<Obj>();
    public final List<Obj> chans = new ArrayList<Obj>();
    public final List<Obj> favs = new ArrayList<Obj>();
    /** Every record in the order the file holds them, so a write can keep the file's own layout. */
    public final List<Obj> sequence = new ArrayList<Obj>();

    private ChlDoc(byte[] data) {
        this.data = data;
    }

    /**
     * True when the bytes are one of these files. The first record of every file is
     * the index record, so that is what is tested, before any other reader looks at
     * the file.
     */
    public static boolean looksLike(byte[] data) {
        if (data == null || data.length < 40) return false;
        int i = 0;
        if ((data[0] & 0xFF) == 0xEF) i = 3;                 // byte order mark
        while (i < data.length && (data[i] == ' ' || data[i] == '\n' || data[i] == '\r' || data[i] == '\t')) i++;
        if (i >= data.length || data[i] != '{') return false;
        // Some of these files write their keys in their own order, so the whole
        // first record is read rather than a fixed slice of it.
        int end = endOfObject(data, i);
        if (end < 0) return false;
        String first = new String(data, i, Math.min(end, i + 1024) - i, UTF8);
        return first.contains("\"Type\"") && first.contains("index") && first.contains("ChTV");
    }

    public static ChlDoc parse(byte[] data) throws IOException {
        if (!looksLike(data)) throw new IOException("not a chl file");
        ChlDoc doc = new ChlDoc(data);
        int i = 0;
        if (data.length > 3 && (data[0] & 0xFF) == 0xEF) i = 3;
        while (i < data.length) {
            while (i < data.length && data[i] != '{') i++;
            if (i >= data.length) break;
            int start = i;
            int end = endOfObject(data, start);
            if (end < 0) throw new IOException("broken record at " + start);
            Map<String, int[]> spans = new LinkedHashMap<String, int[]>();
            Map<String, Object> fields = fields(data, start, end, spans);
            Object t = fields.get("Type");
            String type = t instanceof String ? (String) t : "";
            Obj o = new Obj(start, end, type, fields, spans);
            doc.sequence.add(o);
            if (doc.index == null && "index".equals(type)) doc.index = o;
            if ("sat".equals(type)) doc.sats.add(o);
            else if ("tp".equals(type)) doc.tps.add(o);
            else if ("ch".equals(type)) doc.chans.add(o);
            else if ("fav".equals(type)) doc.favs.add(o);
            i = end;
        }
        if (doc.index == null) throw new IOException("no index record");
        return doc;
    }

    /** A record this session adds: no span, and every field is written out. */
    public static Obj newRecord(String type, Map<String, Object> fields) {
        Map<String, Object> f = new LinkedHashMap<String, Object>(fields);
        f.put("Type", type);
        Obj o = new Obj(-1, -1, type, f, null);
        o.isNew = true;
        return o;
    }

    /** The byte just past the object that opens at {@code start}, or -1 when it never closes. */
    private static int endOfObject(byte[] d, int start) {
        int depth = 0;
        boolean inStr = false;
        boolean esc = false;
        for (int i = start; i < d.length; i++) {
            int c = d[i] & 0xFF;
            if (inStr) {
                if (esc) esc = false;
                else if (c == '\\') esc = true;
                else if (c == '"') inStr = false;
                continue;
            }
            if (c == '"') inStr = true;
            else if (c == '{') depth++;
            else if (c == '}') {
                depth--;
                if (depth == 0) return i + 1;
            }
        }
        return -1;
    }

    /**
     * The fields of one object, values as String, Integer, Double, List or Obj. When
     * {@code spans} is given, each top-level value's byte range is recorded there.
     */
    private static Map<String, Object> fields(byte[] d, int start, int end, Map<String, int[]> spans) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        int i = start + 1;
        while (i < end) {
            while (i < end && d[i] != '"') i++;
            if (i >= end) break;
            int[] span = new int[2];
            String key = readString(d, i, end, span);
            i = span[1];
            while (i < end && (d[i] == ' ' || d[i] == ':' || d[i] == '\t')) i++;
            if (i >= end) break;
            int from = i;
            int c = d[i] & 0xFF;
            if (c == '"') {
                String v = readString(d, i, end, span);
                i = span[1];
                out.put(key, v);
                if (spans != null) spans.put(key, new int[]{from, i});
            } else if (c == '[') {
                List<Object> items = new ArrayList<Object>();
                i++;
                while (i < end && d[i] != ']') {
                    int cc = d[i] & 0xFF;
                    if (cc == '"') {
                        String v = readString(d, i, end, span);
                        i = span[1];
                        items.add(v);
                    } else if (cc == '{') {
                        int stop = endOfObject(d, i);
                        if (stop < 0) { i = end; break; }
                        Map<String, Object> inner = fields(d, i, stop, null);
                        Object it = inner.get("Type");
                        items.add(new Obj(i, stop, it instanceof String ? (String) it : "", inner, null));
                        i = stop;
                    } else if (cc == ',' || cc == ' ') {
                        i++;
                    } else {
                        int vs = i;
                        while (i < end && d[i] != ',' && d[i] != ']') i++;
                        items.add(token(new String(d, vs, i - vs, UTF8).trim()));
                    }
                }
                if (i < end) i++;
                out.put(key, items);
                if (spans != null) spans.put(key, new int[]{from, i});
            } else if (c == '{') {
                int stop = endOfObject(d, i);
                i = stop < 0 ? end : stop;
                out.put(key, token(new String(d, from, i - from, UTF8).trim()));
                if (spans != null) spans.put(key, new int[]{from, i});
            } else {
                int vs = i;
                while (i < end && d[i] != ',' && d[i] != '}') i++;
                out.put(key, token(new String(d, vs, i - vs, UTF8).trim()));
                if (spans != null) spans.put(key, new int[]{from, i});
            }
            while (i < end && d[i] != ',') i++;
            if (i < end) i++;
        }
        return out;
    }

    /** A bare token: a number when it reads as one, otherwise kept exactly as written. */
    private static Object token(String raw) {
        String s = raw == null ? "" : raw.trim();
        try {
            return Integer.valueOf(Integer.parseInt(s));
        } catch (Exception ignored) {
            // not a whole number
        }
        try {
            return Double.valueOf(Double.parseDouble(s));
        } catch (Exception ignored) {
            // not a number at all
        }
        return new Raw(s);
    }

    /** A JSON string starting at the quote at {@code at}; span[1] is set past the closing quote. */
    private static String readString(byte[] d, int at, int end, int[] span) {
        StringBuilder b = new StringBuilder();
        int i = at + 1;
        while (i < end) {
            int c = d[i] & 0xFF;
            if (c == '\\' && i + 1 < end) {
                int e = d[i + 1] & 0xFF;
                switch (e) {
                    case 'n': b.append('\n'); i += 2; continue;
                    case 'r': b.append('\r'); i += 2; continue;
                    case 't': b.append('\t'); i += 2; continue;
                    case 'b': b.append('\b'); i += 2; continue;
                    case 'f': b.append('\f'); i += 2; continue;
                    case 'u':
                        if (i + 6 <= end) {
                            try {
                                b.append((char) Integer.parseInt(
                                        new String(d, i + 2, 4, Charset.forName("US-ASCII")), 16));
                                i += 6;
                                continue;
                            } catch (Exception ignored) {
                                // fall through to the literal
                            }
                        }
                        b.append((char) e);
                        i += 2;
                        continue;
                    default:
                        b.append((char) e);
                        i += 2;
                        continue;
                }
            }
            if (c == '"') {
                span[1] = i + 1;
                return b.toString();
            }
            // copy the whole UTF-8 sequence of this character
            int len = 1;
            if ((c & 0xE0) == 0xC0) len = 2;
            else if ((c & 0xF0) == 0xE0) len = 3;
            else if ((c & 0xF8) == 0xF0) len = 4;
            if (i + len > end) len = 1;
            b.append(new String(d, i, len, UTF8));
            i += len;
        }
        span[1] = end;
        return b.toString();
    }

    public int count() {
        return chans.size();
    }
}
