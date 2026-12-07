package com.programstec.channeleditor.core.tp;

import java.io.IOException;

/**
 * The only door to the network in this editor. Every caller gives a byte cap, and
 * an implementation must stop reading once the cap is passed instead of buffering
 * whatever the server sends.
 */
public interface Http {
    /** Sends GET with If-None-Match when etag is not empty. Never follows to another host. */
    HttpReply get(String url, String etag, int maxBytes) throws IOException;
}
