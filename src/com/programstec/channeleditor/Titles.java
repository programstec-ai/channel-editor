package com.programstec.channeleditor;

import android.app.Activity;
import android.view.View;
import android.widget.TextView;

/**
 * The title at the top of every screen is drawn by the screen itself, so a long name
 * wraps to a second line at a large font instead of being cut off with three dots.
 * The window title is set as well, so the task switcher and the screen reader keep it.
 */
public final class Titles {

    private Titles() {
    }

    public static void set(Activity a, int res) {
        a.setTitle(res);
        View v = a.findViewById(R.id.screenTitle);
        if (v instanceof TextView) ((TextView) v).setText(res);
    }

    /** The same, when the title is already text, as a guide section's own name is. */
    public static void set(Activity a, CharSequence title) {
        a.setTitle(title);
        View v = a.findViewById(R.id.screenTitle);
        if (v instanceof TextView) ((TextView) v).setText(title);
    }
}
