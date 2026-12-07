package com.programstec.channeleditor;

import android.content.Context;

import com.programstec.channeleditor.core.Channel;
import com.programstec.channeleditor.core.ChannelStore;
import com.programstec.channeleditor.core.Fmt;

/** The one line that says what replacing two channels will do. */
public final class Replace {

    private Replace() { }

    public static String review(Context c, ChannelStore store, Channel a, Channel b, boolean delete) {
        if (a == null || b == null) return "";
        if (a == b) return c.getString(R.string.replace_same_number);
        // The numbers here are the ones the screen shows against the two rows.
        String numA = Fmt.n(store.displayNumber(a));
        String numB = Fmt.n(store.displayNumber(b));
        String line;
        if (delete) {
            line = c.getString(R.string.replace_review_delete, a.name, numA, b.name,
                    numB, Fmt.n(store.replaceImpact(a, b)));
        } else {
            line = c.getString(R.string.replace_review_swap, a.name, numB, b.name, numA);
        }
        if (a.name != null && a.name.equalsIgnoreCase(b.name)) {
            return c.getString(R.string.replace_same_name) + " " + line;
        }
        return line;
    }
}
