package com.programstec.channeleditor;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewTreeObserver;

/**
 * The five-section bar at the bottom belongs to the screen, not to whatever is open on top
 * of it. While a dialog or a menu is up, the bar leaves the screen completely: it is not
 * drawn, it is not a stop for the keyboard, and the screen reader does not read it. When
 * the dialog closes the bar comes back exactly as it was, because nothing about it was
 * changed but its visibility.
 *
 * A dialog is its own window, so the screen behind it loses window focus the moment the
 * dialog appears and takes it back when the dialog closes. That is the signal used here,
 * which means every dialog is covered, including the ones opened from another dialog and
 * the ones the system shows, without any screen having to remember to say so.
 *
 * The one thing this must never do is strand him with no bar: he has no working touch on
 * the receiver and drives everything from a keyboard, so a bar that went away and did not
 * come back would leave him with no way out of the screen. Two guards make that
 * impossible. The bar comes back the moment the screen has window focus again, and while
 * it is hidden a short watchdog keeps asking whether the screen has focus, so a missed
 * focus event costs at most one tick instead of the rest of the session.
 */
public final class Bars {

    /** The mark on a bar that is already watched, so a second resume adds no second listener. */
    private static final String WATCHED = "channeleditor.bar.watched";

    /**
     * Long enough for one dialog to hand over to the next without the bar flashing back
     * between them, short enough that the bar is there when he closes the last one.
     */
    private static final int RETURN_MS = 150;

    /** While the bar is hidden, how often it asks whether the screen has focus again. */
    private static final int WATCHDOG_MS = 400;

    private Bars() {
    }

    /** Watches one screen's bar. Called for every screen; screens without a bar do nothing. */
    public static void install(final Activity a) {
        final View bar = a.findViewById(R.id.bottomBar);
        if (bar == null) return;

        if (WATCHED.equals(bar.getTag())) {
            // Already watched: only make sure a bar left behind by a dialog is back.
            if (a.hasWindowFocus()) show(bar);
            return;
        }
        bar.setTag(WATCHED);

        final Handler handler = new Handler(Looper.getMainLooper());

        // Comes back once the screen has focus again, unless another dialog took it first.
        final Runnable give = new Runnable() {
            public void run() {
                if (a.hasWindowFocus()) show(bar);
            }
        };

        // Never leaves him without a bar: while it is hidden, keep asking.
        final Runnable watchdog = new Runnable() {
            public void run() {
                if (bar.getVisibility() == View.VISIBLE) return;
                if (a.hasWindowFocus()) {
                    show(bar);
                    return;
                }
                handler.postDelayed(this, WATCHDOG_MS);
            }
        };

        a.getWindow().getDecorView().getViewTreeObserver()
                .addOnWindowFocusChangeListener(new ViewTreeObserver.OnWindowFocusChangeListener() {
                    public void onWindowFocusChanged(boolean hasFocus) {
                        handler.removeCallbacks(give);
                        handler.removeCallbacks(watchdog);
                        if (hasFocus) {
                            handler.postDelayed(give, RETURN_MS);
                        } else {
                            hide(bar);
                            handler.postDelayed(watchdog, WATCHDOG_MS);
                        }
                    }
                });
    }

    /** Off the screen and out of the way: not drawn, not focusable, not read out. */
    private static void hide(View bar) {
        if (bar.getVisibility() == View.GONE) return;
        bar.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        bar.setVisibility(View.GONE);
    }

    private static void show(View bar) {
        if (bar.getVisibility() == View.VISIBLE) return;
        bar.setVisibility(View.VISIBLE);
        bar.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO);
    }
}
