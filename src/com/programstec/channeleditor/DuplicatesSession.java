package com.programstec.channeleditor;

import com.programstec.channeleditor.core.ChannelDb;
import com.programstec.channeleditor.core.ChannelStore;

/** Hands the duplicates screen the list it is working on, in this process only. */
public final class DuplicatesSession {
    public static ChannelStore store;
    public static ChannelDb db;

    private DuplicatesSession() { }
}
