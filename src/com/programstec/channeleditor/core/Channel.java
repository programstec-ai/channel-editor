package com.programstec.channeleditor.core;

public class Channel {
    /** No service id or PID is stored in this file. */
    public static final int NO_ID = -1;

    public long id;
    public int type;        // 0 = TV, 1 = radio
    public int tpId;        // _tpInfo.id
    public int satId;       // _satInfo.id, resolved from the transponder
    public int idx;         // svc_idx: 0-based position inside its own type
    public byte[] rawName;
    public String name;
    public int cas;         // svc_is_cas: 1 = encrypted
    public int hd;
    public int fav;         // bit mask over the favourite groups
    public int renamed;     // svc_is_renamed
    public int skip;        // svc_is_skip: 1 = skipped when zapping
    public int lock;        // svc_is_lock: 1 = locked behind the receiver's PIN
    public boolean selected;

    /** Service id (DVB program number), or NO_ID when the file does not store it. */
    public int sid = NO_ID;
    /** Elementary stream PIDs, or NO_ID when the file does not store them. */
    public int videoPid = NO_ID;
    public int audioPid = NO_ID;
    public int pmtPid = NO_ID;

    public boolean dirtyIdx;
    public boolean dirtyName;
    public boolean dirtyFav;
    public boolean dirtySkip;
    public boolean dirtyLock;

    public boolean isDirty() { return dirtyIdx || dirtyName || dirtyFav || dirtySkip || dirtyLock; }

    public String positionLabel() { return Fmt.n(idx + 1); }
}
