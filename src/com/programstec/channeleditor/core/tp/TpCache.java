package com.programstec.channeleditor.core.tp;

/**
 * Where the last good document of a source is kept. The in-app destination uses
 * MemoryTpCache, which never touches the disk; saving to the device uses
 * FileTpCache.
 */
public interface TpCache {
    byte[] body(String sourceId);
    String etag(String sourceId);
    void store(String sourceId, String etag, byte[] body);
    void clear();
}
