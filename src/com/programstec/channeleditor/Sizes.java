package com.programstec.channeleditor;

import android.content.Context;

import com.programstec.channeleditor.core.Fmt;

/** A file size in the words of the screen: بايت، ك.ب، م.ب. */
public final class Sizes {

    private Sizes() {
    }

    public static String human(Context c, long bytes) {
        if (bytes < 1024) return Fmt.n(bytes) + " " + c.getString(R.string.size_b);
        if (bytes < 1024L * 1024L) {
            long kb = Math.round(bytes / 1024.0);
            return Fmt.n(kb) + " " + c.getString(R.string.size_kb);
        }
        String mb = String.format(java.util.Locale.US, "%.1f", bytes / (1024.0 * 1024.0));
        return Fmt.n(mb) + " " + c.getString(R.string.size_mb);
    }
}
