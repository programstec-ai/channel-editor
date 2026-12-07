package com.programstec.channeleditor;

import com.programstec.channeleditor.core.tp.TpPos;

/**
 * Where the transponder lists come from. Our own list is one XML document in our
 * own schema plus a tiny version document beside it; both are empty until the list
 * is hosted, and an empty address simply makes that source fail quietly.
 */
public final class TpConfig {
    /** Our own list; set this when the list is hosted. */
    public static final String LIST_URL = "https://programstec-ai.github.io/channel-editor-list/tplist.xml";
    /** The small version document beside our list, asked for once when the app opens. */
    public static final String VERSION_URL = "https://programstec-ai.github.io/channel-editor-list/version.xml";

    /** The public site: one page per satellite, chosen by orbital position. */
    public static final String SITE_URL_PREFIX = "https://en.kingofsat.net/freqs.php?pos=";
    public static final String SITE_ID = "site";

    private TpConfig() {}

    public static boolean hasOwnList() { return LIST_URL != null && LIST_URL.length() > 0; }

    public static boolean hasVersionCheck() { return VERSION_URL != null && VERSION_URL.length() > 0; }

    /** The site's own way of writing a position: 7W, 13E, 0.8W. */
    public static String siteUrl(int posTenths) {
        if (posTenths == TpPos.NONE) return "";
        int abs = Math.abs(posTenths);
        String text = (abs % 10 == 0) ? String.valueOf(abs / 10) : (abs / 10) + "." + (abs % 10);
        return SITE_URL_PREFIX + text + (posTenths < 0 ? "W" : "E");
    }
}
