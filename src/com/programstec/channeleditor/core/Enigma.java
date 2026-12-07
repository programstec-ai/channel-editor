package com.programstec.channeleditor.core;

import java.io.IOException;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.List;

/**
 * An Enigma2 channel list: the lamedb text file, both the version 4 layout and
 * the version 5 one whose keys carry a leading t: or s:. Everything the editor
 * does not touch is kept as the exact lines it was read from.
 */
public final class Enigma {
    public static final Charset UTF8 = Charset.forName("UTF-8");

    private Enigma() {}

    public static boolean looksLike(byte[] data) {
        if (data == null || data.length < 20) return false;
        String head = new String(data, 0, Math.min(40, data.length), UTF8);
        return head.startsWith("eDVB services /");
    }

    public static final class Svc {
        public int ns, tsid, onid, sid, stype;
        public String name = "";
        public final List<String> lines = new ArrayList<String>();
        public int nameAt = -1;
        public boolean scrambled;
    }

    public static final class Tp {
        public int ns, tsid, onid, freq, symbolRate, polar;
    }

    public static final class Doc {
        public final List<String> before = new ArrayList<String>();
        public final List<Tp> tps = new ArrayList<Tp>();
        public final List<Svc> services = new ArrayList<Svc>();
        public final List<String> after = new ArrayList<String>();
        public boolean v5;
    }

    public static Doc parse(byte[] data) throws IOException {
        if (!looksLike(data)) throw new IOException("not an Enigma2 lamedb");
        String text = new String(data, UTF8);
        String[] lines = text.split("\n", -1);
        Doc doc = new Doc();
        doc.v5 = lines.length > 0 && lines[0].contains("/5/");

        int at = indexOf(lines, "transponders", 0);
        int servicesAt = indexOf(lines, "services", at < 0 ? 0 : at);
        if (servicesAt < 0) throw new IOException("no services section");
        if (at >= 0 && at < servicesAt) parseTransponders(doc, lines, at, servicesAt);

        int i = servicesAt + 1;
        while (i < lines.length && !lines[i].trim().equals("end")) {
            String t = lines[i].trim();
            if (t.length() == 0) { i++; continue; }
            Svc s = new Svc();
            parseServiceKey(s, t);
            s.lines.add(lines[i]);
            i++;
            if (i < lines.length) {
                s.name = lines[i].trim();
                s.nameAt = s.lines.size();
                s.lines.add(lines[i]);
                i++;
            }
            while (i < lines.length) {
                String opt = lines[i].trim();
                if (opt.length() == 0 || opt.equals("end") || opt.equals("/") || looksLikeServiceKey(opt)) break;
                if (opt.startsWith("c:") && hasRealCa(opt)) s.scrambled = true;
                s.lines.add(lines[i]);
                i++;
            }
            if (i < lines.length && lines[i].trim().equals("/")) { s.lines.add(lines[i]); i++; }
            doc.services.add(s);
        }
        for (int k = 0; k <= servicesAt; k++) doc.before.add(lines[k]);
        for (int k = i; k < lines.length; k++) doc.after.add(lines[k]);
        return doc;
    }

    private static void parseTransponders(Doc doc, String[] lines, int from, int to) {
        int i = from + 1;
        while (i < to && !lines[i].trim().equals("end")) {
            String t = lines[i].trim();
            if (t.length() == 0) { i++; continue; }
            Tp tp = new Tp();
            String key = t.startsWith("t:") ? t.substring(2) : t;
            String[] f = key.split(":");
            if (f.length >= 3) {
                tp.ns = hex(f[0]);
                tp.tsid = hex(f[1]);
                tp.onid = hex(f[2]);
                if (i + 1 < to) {
                    String param = lines[i + 1].trim();
                    if (param.startsWith("s ")) param = param.substring(2).trim();
                    String[] p = param.split(":");
                    if (p.length >= 3) {
                        tp.freq = dec(p[0]) / 1000;
                        tp.symbolRate = dec(p[1]) / 1000;
                        tp.polar = dec(p[2]);
                    }
                    i++;
                }
                doc.tps.add(tp);
            }
            i++;
        }
    }

    /** A service key is five or six colon separated hexadecimal fields, sometimes behind an s: prefix. */
    static boolean looksLikeServiceKey(String line) {
        String key = line.startsWith("s:") ? line.substring(2) : line;
        String[] f = key.split(":");
        if (f.length < 5) return false;
        for (String part : f) {
            if (part.length() == 0 || part.length() > 8) return false;
            for (int i = 0; i < part.length(); i++) {
                char ch = part.charAt(i);
                boolean hex = (ch >= '0' && ch <= '9') || (ch >= 'a' && ch <= 'f') || (ch >= 'A' && ch <= 'F');
                if (!hex) return false;
            }
        }
        return true;
    }

    private static int indexOf(String[] lines, String needle, int from) {
        for (int i = Math.max(0, from); i < lines.length; i++) {
            if (lines[i].trim().equals(needle)) return i;
        }
        return -1;
    }

    /**
     * The service key is sid:namespace:tsid:onid:type:number, and some images
     * write the namespace first; the namespace is the field whose low 16 bits are zero.
     */
    private static void parseServiceKey(Svc s, String key) {
        if (key.startsWith("s:")) key = key.substring(2);
        String[] f = key.split(":");
        if (f.length < 5) return;
        int a = hex(f[0]);
        int b = hex(f[1]);
        boolean secondIsNamespace = (b & 0xFFFF) == 0 && b > 0xFFFF;
        if (secondIsNamespace) {
            // sid:namespace:tsid:onid:type:number, the layout every image writes
            s.sid = a; s.ns = b; s.tsid = hex(f[2]); s.onid = hex(f[3]); s.stype = hex(f[4]);
        } else {
            s.ns = a; s.tsid = hex(f[2]); s.onid = hex(f[3]); s.sid = hex(f[4]);
            s.stype = f.length > 5 ? hex(f[5]) : 1;
        }
    }

    /** A c: option lists the CA ids that scramble the service; 000000 means free. */
    private static boolean hasRealCa(String line) {
        String body = line.substring(2);
        for (String part : body.split(",")) {
            String p = part.trim();
            if (p.startsWith("c:")) p = p.substring(2);
            if (p.length() == 0) continue;
            boolean zero = true;
            for (int i = 0; i < p.length(); i++) if (p.charAt(i) != '0') { zero = false; break; }
            if (!zero) return true;
        }
        return false;
    }

    public static byte[] toBytes(Doc doc) {
        List<String> out = new ArrayList<String>(doc.before.size() + doc.after.size() + 64);
        out.addAll(doc.before);
        for (Svc s : doc.services) out.addAll(s.lines);
        out.addAll(doc.after);
        StringBuilder b = new StringBuilder(1 << 16);
        for (int i = 0; i < out.size(); i++) {
            if (i > 0) b.append('\n');
            b.append(out.get(i));
        }
        return b.toString().getBytes(UTF8);
    }

    /** The orbital position a namespace stands for, in tenths of a degree, west negative. */
    public static int position(int ns) {
        int raw = (ns >>> 16) & 0xFFFF;
        if (raw >= 0x8000) raw -= 0x10000;
        return raw;
    }

    public static String positionLabel(int ns) {
        int pos = position(ns);
        int abs = Math.abs(pos);
        String dir = pos < 0 ? "W" : "E";
        return Fmt.n(abs / 10) + "." + Fmt.n(abs % 10) + dir;
    }

    static int hex(String s) {
        try {
            return (int) Long.parseLong(s.trim(), 16);
        } catch (Exception e) {
            return 0;
        }
    }

    static int dec(String s) {
        try {
            return (int) Long.parseLong(s.trim());
        } catch (Exception e) {
            return 0;
        }
    }
}
