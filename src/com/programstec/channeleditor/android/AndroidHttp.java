package com.programstec.channeleditor.android;

import com.programstec.channeleditor.core.tp.Http;
import com.programstec.channeleditor.core.tp.HttpReply;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * The one place the editor touches the network. Only HTTPS is used, redirects are
 * not followed so a reply can never lead somewhere else, both timeouts are short,
 * and reading stops as soon as the caller's cap is passed instead of buffering
 * whatever the server sends.
 */
public final class AndroidHttp implements Http {
    private static final int CONNECT_TIMEOUT_MS = 15000;
    private static final int READ_TIMEOUT_MS = 20000;

    public HttpReply get(String url, String etag, int maxBytes) throws IOException {
        if (url == null || url.length() == 0) throw new IOException("no address");
        URL target = new URL(url);
        if (!"https".equalsIgnoreCase(target.getProtocol())) throw new IOException("https only");
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) target.openConnection();
            c.setConnectTimeout(CONNECT_TIMEOUT_MS);
            c.setReadTimeout(READ_TIMEOUT_MS);
            c.setInstanceFollowRedirects(false);
            c.setUseCaches(false);
            c.setRequestProperty("Accept-Encoding", "identity");
            if (etag != null && etag.length() > 0) c.setRequestProperty("If-None-Match", etag);
            int code = c.getResponseCode();
            if (code == 304) return new HttpReply(304, c.getContentType(), new byte[0], etag);
            if (code != 200) return new HttpReply(code, c.getContentType(), new byte[0], "");
            long declared = c.getContentLength();
            if (declared > maxBytes) throw new IOException("document too large");
            InputStream in = c.getInputStream();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            try {
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                    if (out.size() > maxBytes) throw new IOException("document too large");
                }
            } finally {
                try { in.close(); } catch (IOException ignored) { }
            }
            return new HttpReply(200, c.getContentType(), out.toByteArray(), c.getHeaderField("ETag"));
        } finally {
            if (c != null) c.disconnect();
        }
    }
}
