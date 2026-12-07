package com.programstec.channeleditor.core;

public class ViewMode {
    public static final int TV_ALL = 0;
    public static final int RADIO_ALL = 1;
    public static final int TV_FREE = 2;
    public static final int TV_ENC = 3;
    public static final int RADIO_FREE = 4;
    public static final int RADIO_ENC = 5;
    public static final int SAT_TV = 6;
    public static final int SAT_RADIO = 7;
    public static final int TP_TV = 8;
    public static final int TP_RADIO = 9;

    public int mode = TV_ALL;
    public int satId = -1;
    public int tpId = -1;
    /** The satellite the whole screen works inside: -1 means every satellite. */
    public int satScope = -1;
    /** Keeps only the channels whose name holds a test word. */
    public boolean onlyTest;
    /** Keeps only the channels that count as broken. */
    public boolean onlyBroken;

    public int type() {
        switch (mode) {
            case RADIO_ALL:
            case RADIO_FREE:
            case RADIO_ENC:
            case SAT_RADIO:
            case TP_RADIO:
                return ChannelStore.RADIO;
            default:
                return ChannelStore.TV;
        }
    }

    public boolean needsSat() { return mode >= SAT_TV; }
    public boolean needsTp() { return mode >= TP_TV; }
    public boolean isSatelliteView() { return mode == SAT_TV || mode == SAT_RADIO; }
}
