package com.programstec.channeleditor.core;

import java.io.IOException;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The channel list of the Magic Lantern T21 Pro Max XML file. The file is edited
 * as text: only the attributes that change are replaced, so every other byte of
 * the document stays as the box wrote it.
 */
public class XmlBoxDb implements ChannelDb {

    private static final Charset UTF8 = Charset.forName("UTF-8");

    /** One element of the document, with the exact span of each attribute value. */
    static final class El {
        int start, end;
        final LinkedHashMap<String, String> attrs = new LinkedHashMap<String, String>();
        final Map<String, int[]> spans = new HashMap<String, int[]>();
    }

    private final String text;
    private final int innerStart, innerEnd;
    private final List<El> chans = new ArrayList<El>();
    private final List<El> radios = new ArrayList<El>();
    private final int radioStart, radioEnd;
    private final List<El> favEls = new ArrayList<El>();
    private int favStart, favEnd;
    private final List<String> satNames = new ArrayList<String>();
    private final List<String> satAngles = new ArrayList<String>();
    private final List<String> favNames = new ArrayList<String>();
    private int lcnBase = -1;
    private byte[] current;

    private Map<String, Integer> angleToSat;
    private Map<String, Integer> tpByKey;
    private List<Transponder> tps;

    private XmlBoxDb(byte[] data) {
        this.current = data;
        this.text = new String(data, UTF8);
        int fs = text.indexOf("<fav_group>");
        int fe = text.indexOf("</fav_group>");
        favStart = fs < 0 ? -1 : fs + "<fav_group>".length();
        favEnd = fe < 0 ? -1 : fe;
        int vs = text.indexOf("<dvbs_video_list>");
        int ve = text.indexOf("</dvbs_video_list>");
        if (vs < 0) vs = 0;
        innerStart = vs < 0 ? 0 : vs + "<dvbs_video_list>".length();
        innerEnd = ve < 0 ? text.length() : ve;
        int rs = text.indexOf("<dvbs_radio_list>");
        int rend = text.indexOf("</dvbs_radio_list>");
        radioStart = rs < 0 ? -1 : rs + "<dvbs_radio_list>".length();
        radioEnd = rend < 0 ? -1 : rend;
        parseChannels();
        if (radioStart >= 0 && radioEnd > radioStart) parseInto(radios, radioStart, radioEnd);
        parseSatellites();
        parseFavourites();
        prepare();
    }

    public static XmlBoxDb parse(byte[] data) {
        return new XmlBoxDb(data);
    }

    /** True when the bytes look like this box's channel list. */
    public static boolean looksLike(byte[] data) {
        if (data == null || data.length < 200) return false;
        int n = Math.min(data.length, 400);
        String head = new String(data, 0, n, UTF8);
        return head.contains("<?xml") && head.contains("<LIST>");
    }

    private void parseChannels() {
        parseInto(chans, innerStart, innerEnd);
    }

    /** Reads the channel elements between two offsets into the given list. */
    private void parseInto(List<El> target, int from, int to) {
        int p = from;
        while (true) {
            int s = text.indexOf("<channel ", p);
            if (s < 0 || s >= to) break;
            int e = text.indexOf("/>", s);
            if (e < 0) break;
            El el = new El();
            el.start = s;
            el.end = e + 2;
            parseAttrs(el, s + 9, e);
            target.add(el);
            p = el.end;
        }
    }

    private void parseSatellites() {
        int p = 0;
        while (true) {
            int s = text.indexOf("<sat ", p);
            if (s < 0) break;
            int e = text.indexOf('>', s);
            if (e < 0) break;
            El el = new El();
            el.start = s;
            el.end = e + 1;
            parseAttrs(el, s + 5, e);
            String name = el.attrs.get("name");
            String angle = el.attrs.get("angle");
            satNames.add(name == null ? "" : decode(name));
            satAngles.add(angle == null ? "" : angle);
            p = el.end;
        }
    }

    private void parseFavourites() {
        int p = 0;
        while (true) {
            int s = text.indexOf("<fav ", p);
            if (s < 0) break;
            int e = text.indexOf("/>", s);
            if (e < 0) break;
            El el = new El();
            el.start = s;
            el.end = e + 2;
            parseAttrs(el, s + 5, e);
            String name = el.attrs.get("favName");
            favNames.add(name == null ? "" : decode(name));
            favEls.add(el);
            p = el.end;
        }
    }

    private static boolean isNameChar(char c) {
        return Character.isLetterOrDigit(c) || c == '_' || c == '-' || c == '.';
    }

    private void parseAttrs(El el, int from, int to) {
        int i = from;
        while (i < to) {
            while (i < to && text.charAt(i) != '=') {
                if (text.charAt(i) == '>') return;
                i++;
            }
            if (i >= to) return;
            int eq = i;
            int ns = eq - 1;
            while (ns >= from && isNameChar(text.charAt(ns))) ns--;
            String name = text.substring(ns + 1, eq);
            i = eq + 1;
            while (i < to && text.charAt(i) != '"') i++;
            if (i >= to) return;
            int vs = i + 1;
            int ve = text.indexOf('"', vs);
            if (ve < 0 || ve > to) return;
            el.attrs.put(name, text.substring(vs, ve));
            el.spans.put(name, new int[]{vs, ve});
            i = ve + 1;
        }
    }

    private void prepare() {
        angleToSat = new HashMap<String, Integer>();
        for (int i = 0; i < satAngles.size(); i++) {
            String a = satAngles.get(i);
            if (!angleToSat.containsKey(a)) angleToSat.put(a, i + 1);
        }
        tpByKey = new HashMap<String, Integer>();
        tps = new ArrayList<Transponder>();
        for (El el : chans) {
            int sat = satOf(el);
            String key = sat + "|" + val(el, "freq") + "|" + val(el, "symbolrate") + "|" + val(el, "polar");
            if (tpByKey.containsKey(key)) continue;
            int id = tps.size() + 1;
            tpByKey.put(key, id);
            tps.add(new Transponder(id, sat, num(val(el, "freq")), num(val(el, "symbolrate")), polar(val(el, "polar"))));
        }
        for (El el : chans) {
            int l = num(val(el, "lcn"));
            if (lcnBase < 0 || l < lcnBase) lcnBase = l;
        }
    }

    private int satOf(El el) {
        Integer s = angleToSat.get(val(el, "angel"));
        return s == null ? 0 : s;
    }

    private static String val(El el, String name) {
        String v = el.attrs.get(name);
        return v == null ? "" : decode(v);
    }

    /**
     * The names in these files are written as entities, and some files carry them twice over
     * (&amp;#127466; for what should be &#127466;). Decoding repeats until the text stops changing,
     * so the screen and the screen reader get the name itself and not the entity text.
     */
    static String decode(String s) {
        if (s == null || s.indexOf('&') < 0) return s;
        String cur = s;
        for (int pass = 0; pass < 3; pass++) {
            String next = decodeOnce(cur);
            if (next.equals(cur)) return cur;
            cur = next;
        }
        return cur;
    }

    private static String decodeOnce(String s) {
        StringBuilder b = new StringBuilder(s.length());
        int i = 0;
        while (i < s.length()) {
            char c = s.charAt(i);
            if (c != '&') { b.append(c); i++; continue; }
            int semi = s.indexOf(';', i + 1);
            if (semi < 0 || semi - i > 10) { b.append(c); i++; continue; }
            String body = s.substring(i + 1, semi);
            String rep = null;
            if (body.equals("amp")) rep = "&";
            else if (body.equals("lt")) rep = "<";
            else if (body.equals("gt")) rep = ">";
            else if (body.equals("quot")) rep = "\"";
            else if (body.equals("apos")) rep = "'";
            else if (body.length() > 1 && body.charAt(0) == '#') {
                try {
                    int cp = body.charAt(1) == 'x' || body.charAt(1) == 'X'
                            ? Integer.parseInt(body.substring(2), 16)
                            : Integer.parseInt(body.substring(1));
                    if (Character.isValidCodePoint(cp)) rep = new String(Character.toChars(cp));
                } catch (Exception e) {
                    rep = null;
                }
            }
            if (rep == null) { b.append(c); i++; continue; }
            b.append(rep);
            i = semi + 1;
        }
        return b.toString();
    }

    private static int num(String s) {
        try {
            return Integer.parseInt(s.trim());
        } catch (Exception e) {
            return 0;
        }
    }

    private static int polar(String s) {
        String p = s == null ? "" : s.trim().toUpperCase();
        if (p.startsWith("V")) return 1;
        if (p.startsWith("R")) return 3;
        return 0;
    }

    private static boolean scrambled(String caType) {
        String v = caType == null ? "0" : caType.trim();
        return !(v.equals("0") || v.equals("-2147483648") || v.isEmpty());
    }

    public List<Satellite> loadSatellites() {
        List<Satellite> out = new ArrayList<Satellite>();
        for (int i = 0; i < satNames.size(); i++) {
            int pos = i < satAngles.size() ? com.programstec.channeleditor.core.tp.TpPos.parse(satAngles.get(i))
                    : Satellite.NO_POSITION;
            out.add(new Satellite(i + 1, satNames.get(i), i, pos));
        }
        return out;
    }

    public List<Transponder> loadTransponders() {
        return new ArrayList<Transponder>(tps);
    }

    public List<String> loadFavoriteNames() {
        return new ArrayList<String>(favNames);
    }

    public List<Channel> loadChannels() {
        List<Channel> out = new ArrayList<Channel>();
        int[] next = new int[2];
        for (int i = 0; i < chans.size(); i++) {
            El el = chans.get(i);
            Channel c = new Channel();
            c.id = i + 1;
            c.name = val(el, "name");
            c.rawName = null;
            c.type = ChannelStore.TV;
            c.satId = satOf(el);
            Integer tp = tpByKey.get(c.satId + "|" + val(el, "freq") + "|" + val(el, "symbolrate") + "|" + val(el, "polar"));
            c.tpId = tp == null ? 0 : tp;
            c.cas = scrambled(val(el, "ca_type")) ? 1 : 0;
            c.hd = "1".equals(val(el, "HD")) ? 1 : 0;
            c.fav = num(val(el, "fav"));
            c.renamed = 0;
            c.idx = next[c.type]++;
            out.add(c);
        }
        for (int i = 0; i < radios.size(); i++) {
            El el = radios.get(i);
            Channel c = new Channel();
            c.id = chans.size() + i + 1;
            c.name = val(el, "name");
            c.rawName = null;
            c.type = ChannelStore.RADIO;
            c.satId = satOf(el);
            Integer tp = tpByKey.get(c.satId + "|" + val(el, "freq") + "|" + val(el, "symbolrate") + "|" + val(el, "polar"));
            c.tpId = tp == null ? 0 : tp;
            c.cas = scrambled(val(el, "ca_type")) ? 1 : 0;
            c.hd = "1".equals(val(el, "HD")) ? 1 : 0;
            c.fav = num(val(el, "fav"));
            c.renamed = 0;
            c.idx = next[c.type]++;
            out.add(c);
        }
        return out;
    }

    /** One of the document's two channel lists. */
    private static final class Region {
        final List<El> els;
        final int start, end, idBase, type;
        Region(List<El> els, int start, int end, int idBase, int type) {
            this.els = els; this.start = start; this.end = end; this.idBase = idBase; this.type = type;
        }
    }

    public void save(List<Channel> channels, List<Long> deletedIds) {
        Set<Long> gone = new HashSet<Long>(deletedIds);
        int[] newPos = null;
        if (pendingGroupOrder != null) {
            newPos = new int[pendingGroupOrder.length];
            for (int i = 0; i < pendingGroupOrder.length; i++) newPos[pendingGroupOrder[i]] = i;
        }
        String tvInner = rebuild(new Region(chans, innerStart, innerEnd, 0, ChannelStore.TV),
                channels, gone, newPos);
        String radioInner = null;
        if (!radios.isEmpty() && radioStart >= 0 && radioEnd > radioStart) {
            radioInner = rebuild(new Region(radios, radioStart, radioEnd, chans.size(), ChannelStore.RADIO),
                    channels, gone, newPos);
        }
        boolean favChanged = pendingGroupOrder != null && favStart >= 0 && favEnd >= favStart;
        if (tvInner == null && radioInner == null && !favChanged) return;
        String head = text.substring(0, innerStart);
        if (favChanged) {
            StringBuilder favInner = new StringBuilder();
            favInner.append('\n');
            for (int i = 0; i < favEls.size(); i++) {
                El el = favEls.get(i);
                Map<String, String> p = new HashMap<String, String>();
                if (i < pendingGroupNames.size()) p.put("favName", escape(pendingGroupNames.get(i)));
                p.put("numble", String.valueOf(i + 1));
                favInner.append(patch(el, p));
                favInner.append('\n');
            }
            head = text.substring(0, favStart) + favInner + text.substring(favEnd, innerStart);
        }
        String video = tvInner == null ? text.substring(innerStart, innerEnd) : tvInner;
        String tail = radioInner == null
                ? text.substring(innerEnd)
                : text.substring(innerEnd, radioStart) + radioInner + text.substring(radioEnd);
        current = (head + video + tail).getBytes(UTF8);
        pendingGroupOrder = null;
        pendingGroupNames = null;
    }

    /** The new text of one channel list, or null when nothing in it changed. */
    private String rebuild(Region r, List<Channel> channels, Set<Long> gone, int[] newPos) {
        List<El> order = new ArrayList<El>();
        for (Channel c : channels) {
            if (c.type != r.type || gone.contains(c.id)) continue;
            int i = (int) (c.id - r.idBase - 1);
            if (i < 0 || i >= r.els.size()) continue;
            order.add(r.els.get(i));
        }
        Set<Integer> goneIdx = new HashSet<Integer>();
        for (Long id : gone) {
            int i = (int) (id - r.idBase - 1);
            if (i >= 0 && i < r.els.size()) goneIdx.add(i);
        }
        boolean reordered = false;
        int k = 0;
        for (El el : order) {
            while (k < r.els.size() && goneIdx.contains(k)) k++;
            if (k >= r.els.size() || r.els.get(k) != el) { reordered = true; break; }
            k++;
        }
        Map<El, Map<String, String>> patches = new LinkedHashMap<El, Map<String, String>>();
        int pos = 0;
        for (Channel c : channels) {
            if (c.type != r.type || gone.contains(c.id)) continue;
            int i = (int) (c.id - r.idBase - 1);
            if (i < 0 || i >= r.els.size()) continue;
            El el = r.els.get(i);
            Map<String, String> p = new HashMap<String, String>();
            if (c.dirtyName) p.put("name", escape(c.name == null ? "" : c.name));
            if (c.dirtyFav) p.put("fav", String.valueOf(c.fav));
            if (newPos != null) {
                int old = num(val(el, "fav"));
                if (old != 0) {
                    int mask = 0;
                    for (int g = 0; g < newPos.length; g++) if ((old & (1 << g)) != 0) mask |= 1 << newPos[g];
                    if (mask != old) p.put("fav", String.valueOf(mask));
                }
            }
            if (reordered && lcnBase >= 0) {
                String want = String.valueOf(lcnBase + pos);
                if (!want.equals(val(el, "lcn"))) p.put("lcn", want);
            }
            if (!p.isEmpty()) patches.put(el, p);
            pos++;
        }
        if (!reordered && patches.isEmpty() && goneIdx.isEmpty()) return null;
        StringBuilder inner = new StringBuilder();
        inner.append('\n');
        for (El el : order) {
            inner.append(patch(el, patches.get(el)));
            inner.append('\n');
        }
        return inner.toString();
    }

    /** The bytes to write to the file. */
    public byte[] toBytes() {
        return current;
    }

    private String patch(El el, Map<String, String> map) {
        if (map == null || map.isEmpty()) return text.substring(el.start, el.end);
        List<int[]> spans = new ArrayList<int[]>();
        List<String> values = new ArrayList<String>();
        for (Map.Entry<String, String> e : map.entrySet()) {
            int[] sp = el.spans.get(e.getKey());
            if (sp == null) continue;
            spans.add(sp);
            values.add(e.getValue());
        }
        if (spans.isEmpty()) return text.substring(el.start, el.end);
        for (int i = 1; i < spans.size(); i++) {
            for (int j = i; j > 0 && spans.get(j)[0] < spans.get(j - 1)[0]; j--) {
                int[] tmp = spans.get(j);
                spans.set(j, spans.get(j - 1));
                spans.set(j - 1, tmp);
                String tv = values.get(j);
                values.set(j, values.get(j - 1));
                values.set(j - 1, tv);
            }
        }
        StringBuilder b = new StringBuilder();
        int last = el.start;
        for (int i = 0; i < spans.size(); i++) {
            int s = spans.get(i)[0];
            if (s < last) continue;
            b.append(text, last, s);
            b.append(values.get(i));
            last = spans.get(i)[1];
        }
        b.append(text, last, el.end);
        return b.toString();
    }

    private static String escape(String s) {
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '&') b.append("&amp;");
            else if (c == '<') b.append("&lt;");
            else if (c == '>') b.append("&gt;");
            else if (c == '"') b.append("&quot;");
            else b.append(c);
        }
        return b.toString();
    }

    public List<Long> loadFavouriteOrder(int group) {
        return new ArrayList<Long>();
    }

    public void setFavouriteOrder(int group, List<Long> ids) {
    }

    public boolean canEditFavouriteGroups() {
        return true;
    }

    private int[] pendingGroupOrder;
    private List<String> pendingGroupNames;

    public void setFavouriteGroups(int[] newOrder, List<String> names) {
        pendingGroupOrder = newOrder;
        pendingGroupNames = new ArrayList<String>(names);
    }

    public void close() {
    }
}
