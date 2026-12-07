package com.programstec.channeleditor;

import android.view.View;
import android.widget.TextView;

/**
 * One way to say a sentence so that it is heard whole. The live region was silent on his
 * reader, so this speaks plainly, after a wait long enough for the reader to finish what
 * it is already saying: the list it reads when a file opens. The sentence is also put in
 * the screen's line straight away, so the screen shows it while the reader catches up.
 */
public final class Speak {

    /**
     * How long the reader gets before the sentence is spoken. His word: one and a half
     * seconds, so the sentence follows the press more closely. A short row still finishes
     * inside that, a long row does not: the sentence then cuts in before the row is done.
     */
    public static final long WAIT_MS = 1500;

    private Speak() {
    }

    /** Puts the sentence on the screen now and speaks it once the reader has finished. */
    public static void after(View anchor, CharSequence text) {
        after(anchor, text, WAIT_MS);
    }

    public static void after(final View anchor, final CharSequence text, long delayMs) {
        if (anchor == null || text == null || text.length() == 0) return;
        if (anchor instanceof TextView) ((TextView) anchor).setText(text);
        anchor.postDelayed(new Runnable() {
            public void run() {
                if (anchor == null || anchor.getWindowToken() == null) return;
                anchor.announceForAccessibility(text);
            }
        }, delayMs);
    }
}
