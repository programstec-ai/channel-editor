package com.programstec.channeleditor.core.tp;

/** What one request came back with. The body is never larger than the caller's cap. */
public final class HttpReply {
    public final int status;
    public final String contentType;
    public final byte[] body;
    public final String etag;

    public HttpReply(int status, String contentType, byte[] body, String etag) {
        this.status = status;
        this.contentType = contentType == null ? "" : contentType;
        this.body = body;
        this.etag = etag;
    }
}
