package com.programstec.channeleditor;

import com.programstec.channeleditor.core.ChannelDb;
import com.programstec.channeleditor.core.ChannelStore;

/** The open file handed to the satellite page, so it edits the same list the screen holds. */
public final class SatSession {
    public static ChannelStore store;
    public static ChannelDb db;
    public static boolean changed;

    private SatSession() {
    }
}
