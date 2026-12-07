package com.programstec.channeleditor.core.tp;

import java.io.IOException;

/**
 * The one small request made when the app opens: it asks only for the version
 * document and never for the list itself. A server answer of "nothing changed",
 * a missing network, a wrong content type or a document that does not read all
 * end in silence; nothing here ever raises an error to the screen.
 */
public final class TpVersionCheck {
    public static final int NONE = 0;
    public static final int CHANNELS = 1;
    public static final int SATELLITES = 2;
    public static final int MAX_BYTES = 8 * 1024;
    public static final String CACHE_ID = "version";

    /** What the version document said, so the caller can remember it without asking twice. */
    public static final class Update {
        public int mask = NONE;
        public int version;
        public int channelsVersion;
        public int satellitesVersion;
        public String date = "";
    }

    private TpVersionCheck() {}

    /**
     * The same check, with the versions it read, so the caller can store them once
     * the message has been shown instead of making a second request.
     */
    public static Update checkForUpdate(Http http, String versionUrl, KnownVersions known, TpCache cache) {
        Update out = new Update();
        if (http == null || versionUrl == null || versionUrl.length() == 0 || known == null) return out;
        String etag = cache == null ? "" : cache.etag(CACHE_ID);
        try {
            HttpReply reply = http.get(versionUrl, etag, MAX_BYTES);
            if (reply == null || reply.status != 200) return out;
            if (reply.contentType == null || !reply.contentType.toLowerCase().contains("xml")) return out;
            TpList v = TpXml.readVersion(reply.body);
            out.version = v.version;
            out.date = v.date;
            out.channelsVersion = v.transpondersVersion;
            out.satellitesVersion = v.satellitesVersion;
            if (v.transpondersVersion > known.channelsVersion()) out.mask |= CHANNELS;
            if (v.satellitesVersion > known.satellitesVersion()) out.mask |= SATELLITES;
            if (out.mask != NONE && cache != null) cache.store(CACHE_ID, reply.etag, reply.body);
            return out;
        } catch (IOException e) {
            return out;
        } catch (RuntimeException e) {
            return out;
        }
    }

    /** Which parts of our list are newer than the versions already known; NONE when silent. */
    public static int check(Http http, String versionUrl, KnownVersions known, TpCache cache) {
        return checkForUpdate(http, versionUrl, known, cache).mask;
    }

    /** Called once the message has been shown, so the same version is not announced twice. */
    public static void remember(Http http, String versionUrl, KnownVersions known, TpCache cache) {
        if (http == null || versionUrl == null || known == null) return;
        try {
            HttpReply reply = http.get(versionUrl, "", MAX_BYTES);
            if (reply == null || reply.status != 200) return;
            if (reply.contentType == null || !reply.contentType.toLowerCase().contains("xml")) return;
            TpList v = TpXml.readVersion(reply.body);
            known.remember(v.transpondersVersion, v.satellitesVersion);
            if (cache != null) cache.store(CACHE_ID, reply.etag, reply.body);
        } catch (IOException ignored) {
            // The next open asks again.
        } catch (RuntimeException ignored) {
            // The next open asks again.
        }
    }
}
