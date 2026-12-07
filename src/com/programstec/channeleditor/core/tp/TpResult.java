package com.programstec.channeleditor.core.tp;

/** The outcome of one fetch. A failure never throws into the editing screen. */
public final class TpResult {
    /** A fresh document was read and parsed. */
    public static final int OK = 0;
    /** The server said nothing changed; the list handed back is the one already held. */
    public static final int NOT_MODIFIED = 1;
    /** The download did not give a usable document, so the copy already held is handed back. */
    public static final int FROM_CACHE = 2;
    /** Nothing usable came back and nothing was held. */
    public static final int FAILED = 3;
    /** Something came back but it was not the kind of document this source promises. */
    public static final int BAD_RESPONSE = 4;

    public final int status;
    public final TpList list;
    /** The document exactly as it arrived, so it can be saved to the device unchanged. */
    public final byte[] raw;

    public TpResult(int status, TpList list) {
        this(status, list, null);
    }

    public TpResult(int status, TpList list, byte[] raw) {
        this.status = status;
        this.list = list;
        this.raw = raw;
    }

    public boolean hasList() { return list != null; }
}
