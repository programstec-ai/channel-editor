package com.programstec.channeleditor;

import com.programstec.channeleditor.core.ArabicDict;
import com.programstec.channeleditor.core.ArabicWords;
import com.programstec.channeleditor.core.Arabize;
import com.programstec.channeleditor.core.Channel;

import java.util.List;

/** Hands the review screen the proposals it is reviewing, in this process only. */
public final class ArabizeSession {
    public static List<Arabize.Proposal> proposals;
    /** The name field of the file being arabized, so the review screen fits names the same way. */
    public static com.programstec.channeleditor.core.NameField field;
    public static boolean accepted;

    /** What the review screen needs to work the names out again with another method. */
    public static ArabicDict dict;
    public static ArabicWords words;
    public static List<Channel> channels;

    private ArabizeSession() {}
}
