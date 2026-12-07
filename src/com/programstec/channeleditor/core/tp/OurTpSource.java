package com.programstec.channeleditor.core.tp;

import java.io.IOException;

/**
 * Our own transponder list: one XML document over HTTPS in our own schema, with an
 * ETag so an unchanged list costs one empty answer. A reply that is not the
 * document we asked for is refused and the copy already held is used instead.
 */
public final class OurTpSource implements TpSource {
    public static final String ID = "own";
    public static final int MAX_BYTES = 2 * 1024 * 1024;

    private final String url;

    public OurTpSource(String url) {
        this.url = url;
    }

    public String id() { return ID; }

    public String expectedContentType() { return "xml"; }

    public int maxBytes() { return MAX_BYTES; }

    public TpResult fetch(Http http, TpCache cache) {
        String etag = cache == null ? "" : cache.etag(ID);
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
        TpList list;
        try {
            list = TpXml.parse(reply.body, 0);
        } catch (IOException e) {
            return fallback(cache, TpResult.BAD_RESPONSE);
        } catch (RuntimeException e) {
            return fallback(cache, TpResult.BAD_RESPONSE);
        }
        list.sourceId = ID;
        list.sourceName = "";
        if (cache != null) cache.store(ID, reply.etag, reply.body);
        return new TpResult(TpResult.OK, list, reply.body);
    }

    private static boolean contentTypeOk(String type) {
        if (type == null) return false;
        String t = type.toLowerCase();
        return t.contains("xml");
    }

    private static TpResult fallback(TpCache cache, int status) {
        TpResult cached = fromCache(cache, TpResult.FROM_CACHE);
        if (cached.hasList()) return cached;
        return new TpResult(status, null);
    }

    private static TpResult fromCache(TpCache cache, int status) {
        if (cache == null) return new TpResult(status, null);
        byte[] body = cache.body(ID);
        if (body == null) return new TpResult(status, null);
        try {
            TpList list = TpXml.parse(body, 0);
            list.sourceId = ID;
            list.sourceName = "";
            return new TpResult(status, list, body);
        } catch (IOException e) {
            return new TpResult(status, null);
        } catch (RuntimeException e) {
            return new TpResult(status, null);
        }
    }
}
