package com.programstec.channeleditor.core.tp;

import java.io.IOException;
import java.nio.charset.Charset;
import java.util.HashMap;
import java.util.Map;

/**
 * Our own transponder list, read defensively. The document is never trusted: it
 * is a flat run of elements, every attribute is read as text, anything that does
 * not look like a transponder is skipped, and a document with no usable
 * transponder at all is refused so the caller can fall back to what it has.
 *
 * Layout:
 *   <tplist version="7" date="2026-12-03" satellites_version="3" transponders_version="7">
 *     <satellite position="7.0W" name="Nilesat">
 *       <tp freq="11727" sr="27500" pol="H" std="DVB-S" updated="2026-11-30"/>
 *     </satellite>
 *   </tplist>
 */
public final class TpXml {
    public static final Charset UTF8 = Charset.forName("UTF-8");
    public static final int MAX_DOCUMENT = 2 * 1024 * 1024;
    public static final int MAX_ENTRIES = 40000;
    private static final int MAX_ATTRS = 24;

    private TpXml() {}

    /** The header of a list or of the small version document; no transponders are read. */
    public static TpList readVersion(byte[] data) throws IOException {
        if (data == null) throw new IOException("no document");
        String s = new String(data, UTF8);
        if (s.length() > MAX_DOCUMENT) throw new IOException("document too large");
        int lt = s.indexOf("<tplist");
        if (lt < 0) throw new IOException("not a transponder list");
        int gt = s.indexOf('>', lt);
        if (gt < 0) throw new IOException("unterminated root element");
        Map<String, String> a = attrs(s.substring(lt + 1, gt));
        TpList list = new TpList();
        list.version = intOf(a.get("version"));
        list.satellitesVersion = intOf(a.get("satellites_version"));
        list.transpondersVersion = intOf(a.get("transponders_version"));
        list.date = text(a.get("date"), 32);
        return list;
    }

    public static TpList parse(byte[] data, int maxEntries) throws IOException {
        if (data == null) throw new IOException("no document");
        String s = new String(data, UTF8);
        if (s.length() > MAX_DOCUMENT) throw new IOException("document too large");
        TpList list = readVersion(data);
        int limit = maxEntries <= 0 ? MAX_ENTRIES : Math.min(maxEntries, MAX_ENTRIES);

        int pos = TpPos.NONE;
        String satName = "";
        int i = 0;
        while (i < s.length()) {
            int lt = s.indexOf('<', i);
            if (lt < 0) break;
            if (s.startsWith("<!--", lt)) {
                int end = s.indexOf("-->", lt);
                if (end < 0) break;
                i = end + 3;
                continue;
            }
            if (s.startsWith("<!", lt) || s.startsWith("<?", lt)) {
                int end = s.indexOf('>', lt);
                if (end < 0) break;
                i = end + 1;
                continue;
            }
            int gt = s.indexOf('>', lt);
            if (gt < 0) break;
            String tag = s.substring(lt + 1, gt);
            i = gt + 1;
            boolean closing = tag.startsWith("/");
            String name = tagName(tag);
            if (name.equals("satellite")) {
                if (closing) {
                    pos = TpPos.NONE;
                    satName = "";
                } else {
                    Map<String, String> a = attrs(tag);
                    pos = TpPos.parse(a.get("position"));
                    satName = text(a.get("name"), 64);
                }
            } else if (name.equals("tp") && !closing) {
                Map<String, String> a = attrs(tag);
                int freq = intOf(a.get("freq"));
                int sr = intOf(a.get("sr"));
                if (freq < 1000 || freq > 40000 || sr < 1000 || sr > 60000) continue;
                // Without a polarity the transponder cannot be placed correctly, so it is dropped
                // rather than guessed as horizontal.
                int polar = polarStrict(a.get("pol"));
                if (polar < 0) continue;
                list.entries.add(new TpEntry(pos, satName, freq, sr, polar,
                        text(a.get("std"), 16), text(a.get("updated"), 32)));
                if (list.entries.size() > limit) throw new IOException("too many transponders");
            }
        }
        if (list.entries.isEmpty()) throw new IOException("no transponders in the document");
        return list;
    }

    static String tagName(String tag) {
        String t = tag.trim();
        if (t.startsWith("/")) t = t.substring(1).trim();
        int i = 0;
        while (i < t.length()) {
            char c = t.charAt(i);
            if (c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == '/' || c == '>') break;
            i++;
        }
        return t.substring(0, i).toLowerCase();
    }

    static Map<String, String> attrs(String tag) {
        Map<String, String> out = new HashMap<String, String>();
        int i = 0;
        int n = tag.length();
        while (i < n && out.size() < MAX_ATTRS) {
            int eq = tag.indexOf('=', i);
            if (eq < 0) break;
            int ns = eq - 1;
            while (ns >= i && isSpace(tag.charAt(ns))) ns--;
            int nameStart = ns;
            while (nameStart >= i && isNameChar(tag.charAt(nameStart))) nameStart--;
            String name = tag.substring(nameStart + 1, ns + 1).toLowerCase();
            int q = eq + 1;
            while (q < n && isSpace(tag.charAt(q))) q++;
            if (q >= n) break;
            char quote = tag.charAt(q);
            if (quote != '"' && quote != '\'') { i = q; continue; }
            int vs = q + 1;
            int ve = tag.indexOf(quote, vs);
            if (ve < 0) break;
            if (name.length() > 0 && name.length() <= 32 && !out.containsKey(name)) {
                out.put(name, tag.substring(vs, ve));
            }
            i = ve + 1;
        }
        return out;
    }

    private static boolean isSpace(char c) { return c == ' ' || c == '\t' || c == '\n' || c == '\r'; }

    private static boolean isNameChar(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9')
                || c == '_' || c == '-' || c == ':';
    }

    /** H, V, L or R, or -1 when the attribute is missing or says something else. */
    static int polarStrict(String s) {
        if (s == null) return -1;
        String p = s.trim().toUpperCase();
        if (p.equals("H")) return TpEntry.H;
        if (p.equals("V")) return TpEntry.V;
        if (p.equals("L")) return TpEntry.L;
        if (p.equals("R")) return TpEntry.R;
        return -1;
    }

    static int intOf(String s) {
        if (s == null) return 0;
        String t = s.trim();
        if (t.length() == 0 || t.length() > 9) return 0;
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            if (c < '0' || c > '9') return 0;
        }
        try { return Integer.parseInt(t); } catch (NumberFormatException e) { return 0; }
    }

    static String text(String s, int max) {
        if (s == null) return "";
        String t = s.trim();
        return t.length() > max ? t.substring(0, max) : t;
    }
}
