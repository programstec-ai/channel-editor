package com.programstec.channeleditor.core.tp;

import java.io.IOException;

/**
 * One public site's page for one satellite. The page is data and nothing else: it
 * is size capped, it must come back as HTML, and the only thing read out of it is
 * numbers that look like a frequency and a symbol rate next to a polarity letter.
 * Anything else on the page is ignored, and a page that does not read is refused
 * so the copy already held is used instead.
 */
public final class SiteTpSource implements TpSource {
    public static final int MAX_BYTES = 3 * 1024 * 1024;
    private static final int MAX_ROWS = 20000;
    private static final int MAX_CELLS = 40;

    private final String id;
    private final String url;
    private final int posTenths;
    private final String satName;

    public SiteTpSource(String id, String url, int posTenths, String satName) {
        this.id = id;
        this.url = url;
        this.posTenths = posTenths;
        this.satName = satName == null ? "" : satName;
    }

    public String id() { return id; }

    public String expectedContentType() { return "html"; }

    public int maxBytes() { return MAX_BYTES; }

    public TpResult fetch(Http http, TpCache cache) {
        String etag = cache == null ? "" : cache.etag(id);
        HttpReply reply;
        try {
            reply = http.get(url, etag, MAX_BYTES);
        } catch (IOException e) {
            return fallback(cache, TpResult.FAILED);
        } catch (RuntimeException e) {
            return fallback(cache, TpResult.FAILED);
        }
        if (reply == null) return fallback(cache, TpResult.FAILED);
        if (reply.status == 304) return fromCache(cache, TpResult.NOT_MODIFIED);
        if (reply.status != 200) return fallback(cache, TpResult.FAILED);
        if (!contentTypeOk(reply.contentType)) return fallback(cache, TpResult.BAD_RESPONSE);
        TpList list = parsePage(reply.body, posTenths, satName);
        if (list == null || list.entries.isEmpty()) return fallback(cache, TpResult.BAD_RESPONSE);
        list.sourceId = id;
        list.sourceName = satName;
        if (cache != null) cache.store(id, reply.etag, reply.body);
        return new TpResult(TpResult.OK, list, reply.body);
    }

    private static boolean contentTypeOk(String type) {
        if (type == null) return false;
        String t = type.toLowerCase();
        return t.contains("html") || t.contains("text/plain");
    }

    private TpResult fallback(TpCache cache, int status) {
        TpResult cached = fromCache(cache, TpResult.FROM_CACHE);
        if (cached.hasList()) return cached;
        return new TpResult(status, null);
    }

    private TpResult fromCache(TpCache cache, int status) {
        if (cache == null) return new TpResult(status, null);
        byte[] body = cache.body(id);
        if (body == null) return new TpResult(status, null);
        TpList list = parsePage(body, posTenths, satName);
        if (list == null || list.entries.isEmpty()) return new TpResult(status, null);
        list.sourceId = id;
        list.sourceName = satName;
        return new TpResult(status, list, body);
    }

    /** Reads table rows and keeps the ones that look like a frequency, a polarity and a symbol rate. */
    public static TpList parsePage(byte[] data, int posTenths, String satName) {
        if (data == null) return null;
        String html = new String(data, TpXml.UTF8);
        if (html.length() > MAX_BYTES) return null;
        TpList list = new TpList();
        int rows = 0;
        int i = 0;
        while (rows < MAX_ROWS) {
            int rowStart = lowerIndexOf(html, "<tr", i);
            if (rowStart < 0) break;
            int rowEnd = lowerIndexOf(html, "</tr", rowStart);
            if (rowEnd < 0) break;
            i = rowEnd + 4;
            rows++;
            String row = html.substring(rowStart, rowEnd);
            int[] found = readRow(row);
            if (found == null) continue;
            list.entries.add(new TpEntry(posTenths, satName, found[0], found[1], found[2], "", null));
        }
        return list;
    }

    /**
     * Returns frequency in MHz, symbol rate in kSym/s and the polarity, or null when
     * the row does not hold a whole transponder.
     */
    public static int[] readRow(String row) {
        String text = cellText(row);
        if (text.length() == 0 || text.length() > 4000) return null;
        String[] tokens = text.split("[\\s\\u00a0]+");
        if (tokens.length < 3 || tokens.length > MAX_CELLS * 8) return null;
        int freq = 0;
        int freqAt = -1;
        int polar = -1;
        for (int i = 0; i < tokens.length; i++) {
            String t = tokens[i].trim();
            if (t.length() < 4) continue;
            // the site writes the polarity on the frequency itself: 10719.10V
            int attached = -1;
            char last = Character.toUpperCase(t.charAt(t.length() - 1));
            if ((last == 'H' || last == 'V' || last == 'L' || last == 'R')
                    && Character.isDigit(t.charAt(t.length() - 2))) {
                attached = TpEntry.polarOf(String.valueOf(last));
                t = t.substring(0, t.length() - 1);
            }
            int v = plainInt(t);
            if (v == 0) v = plainDecimal(t);   // the site writes 10719.10, not 10719
            if (v >= 1000 && v <= 40000) { freq = v; freqAt = i; polar = attached; break; }
        }
        if (freqAt < 0) return null;
        if (polar < 0) {
            for (int i = freqAt + 1; i < tokens.length && i <= freqAt + 4; i++) {
                String t = tokens[i].trim().toUpperCase();
                if (t.equals("H") || t.equals("V") || t.equals("L") || t.equals("R")) {
                    polar = TpEntry.polarOf(t);
                    break;
                }
            }
        }
        if (polar < 0) return null;
        int sr = 0;
        for (int i = freqAt + 1; i < tokens.length; i++) {
            int v = plainInt(tokens[i]);
            if (v >= 1000 && v <= 60000 && v != freq) { sr = v; break; }
        }
        if (sr == 0) return null;
        return new int[]{freq, sr, polar};
    }

    /** The row's cell text, tags removed and entities kept as they are. */
    static String cellText(String row) {
        StringBuilder b = new StringBuilder(row.length());
        boolean inTag = false;
        for (int i = 0; i < row.length(); i++) {
            char c = row.charAt(i);
            if (c == '<') { inTag = true; b.append(' '); continue; }
            if (c == '>') { inTag = false; b.append(' '); continue; }
            if (inTag) continue;
            b.append(c);
        }
        return b.toString().trim();
    }

    /** A frequency written with a decimal part, such as 10719.10, as whole MHz. */
    static int plainDecimal(String s) {
        String t = s == null ? "" : s.trim();
        if (t.length() < 6 || t.length() > 9) return 0;
        int dot = t.indexOf('.');
        if (dot < 0) dot = t.indexOf(',');
        if (dot < 4) return 0;
        int whole = plainInt(t.substring(0, dot));
        String frac = t.substring(dot + 1);
        if (whole == 0 || frac.length() == 0 || frac.length() > 3) return 0;
        for (int i = 0; i < frac.length(); i++) {
            if (!Character.isDigit(frac.charAt(i))) return 0;
        }
        return whole;
    }

    static int plainInt(String s) {
        if (s == null) return 0;
        String t = s.trim();
        if (t.length() == 0 || t.length() > 6) return 0;
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            if (c < '0' || c > '9') return 0;
        }
        try { return Integer.parseInt(t); } catch (NumberFormatException e) { return 0; }
    }

    private static int lowerIndexOf(String haystack, String needle, int from) {
        if (from < 0) from = 0;
        int n = needle.length();
        for (int i = from; i + n <= haystack.length(); i++) {
            if (haystack.regionMatches(true, i, needle, 0, n)) return i;
        }
        return -1;
    }
}
