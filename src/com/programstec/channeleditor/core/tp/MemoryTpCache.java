package com.programstec.channeleditor.core.tp;

import java.util.HashMap;
import java.util.Map;

/** Holds the last good document in memory only; nothing is written anywhere. */
public final class MemoryTpCache implements TpCache {
    private final Map<String, byte[]> bodies = new HashMap<String, byte[]>();
    private final Map<String, String> etags = new HashMap<String, String>();

    public byte[] body(String sourceId) {
        byte[] b = bodies.get(sourceId);
        return b == null ? null : b.clone();
    }

    public String etag(String sourceId) {
        String e = etags.get(sourceId);
        return e == null ? "" : e;
    }

    public void store(String sourceId, String etag, byte[] body) {
        bodies.put(sourceId, body == null ? null : body.clone());
        etags.put(sourceId, etag == null ? "" : etag);
    }

    public void clear() {
        bodies.clear();
        etags.clear();
    }
}
