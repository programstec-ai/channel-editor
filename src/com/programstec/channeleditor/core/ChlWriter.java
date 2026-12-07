package com.programstec.channeleditor.core;

import java.io.ByteArrayOutputStream;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Writes a .chl file back out of the record model.
 *
 * Every record the session did not touch is copied byte for byte from the file that
 * was opened, and inside a record only the values that changed are rewritten, so a
 * save with no edits returns exactly the bytes that were opened. The index record is
 * always brought in line with the records that follow it.
 */
public final class ChlWriter {

    private static final Charset UTF8 = Charset.forName("UTF-8");

    private ChlWriter() {}

    /** The whole file: index, then the satellites, transponders, favourites and channels. */
    public static byte[] toBytes(ChlDoc doc) {
        recount(doc);
        ByteArrayOutputStream out = new ByteArrayOutputStream(doc.data.length + 8192);
        if (doc.sequence.isEmpty()) {
            put(out, doc, doc.index);
            for (ChlDoc.Obj o : doc.sats) put(out, doc, o);
            for (ChlDoc.Obj o : doc.tps) put(out, doc, o);
            for (ChlDoc.Obj o : doc.favs) put(out, doc, o);
            for (ChlDoc.Obj o : doc.chans) put(out, doc, o);
            return out.toByteArray();
        }
        // Keep the layout the file had: each record of a kind fills the next slot that
        // kind had in the file, and records this session added follow the last one.
        String[] kinds = {"index", "sat", "tp", "fav", "ch"};
        int[] slots = new int[kinds.length];
        for (ChlDoc.Obj o : doc.sequence) {
            int k = kindIndex(kinds, o.type);
            if (k >= 0) slots[k]++;
        }
        int[] filled = new int[kinds.length];
        for (ChlDoc.Obj o : doc.sequence) {
            int k = kindIndex(kinds, o.type);
            if (k < 0) { put(out, doc, o); continue; }
            List<ChlDoc.Obj> list = listOf(doc, k);
            int at = filled[k]++;
            if (at < list.size()) put(out, doc, list.get(at));
            if (filled[k] == slots[k]) {
                for (int j = filled[k]; j < list.size(); j++) put(out, doc, list.get(j));
                filled[k] = list.size();
            }
        }
        for (int k = 0; k < kinds.length; k++) {
            List<ChlDoc.Obj> list = listOf(doc, k);
            for (int j = filled[k]; j < list.size(); j++) put(out, doc, list.get(j));
        }
        return out.toByteArray();
    }

    private static int kindIndex(String[] kinds, String type) {
        for (int i = 0; i < kinds.length; i++) if (kinds[i].equals(type)) return i;
        return -1;
    }

    private static List<ChlDoc.Obj> listOf(ChlDoc doc, int kind) {
        switch (kind) {
            case 0: {
                List<ChlDoc.Obj> one = new ArrayList<ChlDoc.Obj>();
                if (doc.index != null) one.add(doc.index);
                return one;
            }
            case 1: return doc.sats;
            case 2: return doc.tps;
            case 3: return doc.favs;
            default: return doc.chans;
        }
    }

    /** True when writing the model would leave the opened file exactly as it was. */
    public static boolean unchanged(ChlDoc doc) {
        byte[] now = toBytes(doc);
        if (now.length != doc.data.length) return false;
        for (int i = 0; i < now.length; i++) if (now[i] != doc.data[i]) return false;
        return true;
    }

    /** The index record always counts the records that follow it. */
    private static void recount(ChlDoc doc) {
        ChlDoc.Obj index = doc.index;
        if (index == null) return;
        int tv = 0;
        int radio = 0;
        for (ChlDoc.Obj o : doc.chans) {
            if ("TV".equals(o.str("TVType"))) tv++;
            else radio++;
        }
        count(index, "Sat", doc.sats.size());
        count(index, "TP", doc.tps.size());
        count(index, "ChTV", tv);
        count(index, "CHRadio", radio);
        count(index, "FAV", doc.favs.size());
    }

    private static void count(ChlDoc.Obj index, String key, int value) {
        if (index.original(key) == null) {
            index.set(key, Integer.valueOf(value));
            return;
        }
        if (index.num(key) != value) index.set(key, Integer.valueOf(value));
    }

    private static void put(ByteArrayOutputStream out, ChlDoc doc, ChlDoc.Obj o) {
        if (o == null) return;
        if (o.isNew) {
            byte[] b = record(o).getBytes(UTF8);
            out.write(b, 0, b.length);
            return;
        }
        if (!o.isDirty() || o.spans == null) {
            out.write(doc.data, o.start, o.end - o.start);
            return;
        }
        // The changed values, in the order they sit in the record.
        List<Object[]> patches = new ArrayList<Object[]>();
        List<String> added = new ArrayList<String>();
        for (Map.Entry<String, Object> e : o.changes.entrySet()) {
            int[] span = o.spans.get(e.getKey());
            if (span == null) {
                added.add(e.getKey());
                continue;
            }
            patches.add(new Object[]{span, e.getValue()});
        }
        Collections.sort(patches, new Comparator<Object[]>() {
            public int compare(Object[] a, Object[] b) {
                int sa = ((int[]) a[0])[0];
                int sb = ((int[]) b[0])[0];
                return sa < sb ? -1 : sa > sb ? 1 : 0;
            }
        });
        int at = o.start;
        for (Object[] p : patches) {
            int[] span = (int[]) p[0];
            if (span[0] < at) continue;                  // overlapping patch: the earlier one wins
            if (span[0] > at) out.write(doc.data, at, span[0] - at);
            byte[] v = value(p[1]).getBytes(UTF8);
            out.write(v, 0, v.length);
            at = span[1];
        }
        int close = o.end - 1;                           // the record's closing brace
        if (close > at) out.write(doc.data, at, close - at);
        for (String key : added) {
            byte[] v = (", " + quote(key) + ": " + value(o.changes.get(key))).getBytes(UTF8);
            out.write(v, 0, v.length);
        }
        out.write('}');
    }

    /** One record written out in full, the way these files write them: keys in order, one space after each comma. */
    static String record(ChlDoc.Obj o) {
        List<String> keys = new ArrayList<String>(o.fields.keySet());
        Collections.sort(keys);
        StringBuilder b = new StringBuilder("{");
        boolean first = true;
        for (String k : keys) {
            if (!first) b.append(", ");
            first = false;
            b.append(quote(k)).append(": ").append(value(o.get(k)));
        }
        return b.append('}').toString();
    }

    static String value(Object v) {
        if (v == null) return "null";
        if (v instanceof Integer || v instanceof Long) return v.toString();
        if (v instanceof Double) {
            double d = ((Double) v).doubleValue();
            if (d == Math.rint(d) && !Double.isInfinite(d)) return String.valueOf((long) d);
            return String.valueOf(d);
        }
        if (v instanceof String) return quote((String) v);
        if (v instanceof ChlDoc.Raw) return ((ChlDoc.Raw) v).text;
        if (v instanceof ChlDoc.Obj) return record((ChlDoc.Obj) v);
        if (v instanceof List) {
            StringBuilder b = new StringBuilder("[");
            List<?> items = (List<?>) v;
            for (int i = 0; i < items.size(); i++) {
                if (i > 0) b.append(", ");
                b.append(value(items.get(i)));
            }
            return b.append(']').toString();
        }
        return quote(String.valueOf(v));
    }

    static String quote(String s) {
        StringBuilder b = new StringBuilder(s.length() + 2);
        b.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '"' || c == '\\') b.append('\\').append(c);
            else if (c == '\n') b.append("\\n");
            else if (c == '\r') b.append("\\r");
            else if (c == '\t') b.append("\\t");
            else if (c < 0x20) b.append(String.format(Locale.ROOT, "\\u%04x", Integer.valueOf(c)));
            else b.append(c);
        }
        return b.append('"').toString();
    }
}
