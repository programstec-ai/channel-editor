package com.programstec.channeleditor;

import android.content.Context;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

/**
 * A one-finger horizontal swipe: right goes to the move list, left goes back to
 * the channel list. Vertical scrolling, item presses and the key handling are
 * left alone; the listener only consumes the event once a real sideways swipe
 * has passed the threshold.
 */
public class SwipeTabs implements View.OnTouchListener {

    public interface Listener {
        void onSwipe(boolean toTheRight);
    }

    private final int slop;
    private final Listener listener;
    private boolean tracking;
    private boolean fired;
    private float startX;
    private float startY;

    public SwipeTabs(Context c, Listener l) {
        slop = ViewConfiguration.get(c).getScaledTouchSlop() * 3;
        listener = l;
    }

    public boolean onTouch(View v, MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                startX = e.getX();
                startY = e.getY();
                tracking = true;
                fired = false;
                return false;
            case MotionEvent.ACTION_POINTER_DOWN:
                tracking = false;
                return false;
            case MotionEvent.ACTION_MOVE:
                if (!tracking || fired || e.getPointerCount() > 1) return false;
                float dx = e.getX() - startX;
                float dy = e.getY() - startY;
                if (Math.abs(dx) >= slop && Math.abs(dx) > Math.abs(dy) * 1.5f) {
                    fired = true;
                    tracking = false;
                    listener.onSwipe(dx > 0);
                    return true;
                }
                return false;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                tracking = false;
                return false;
            default:
                return false;
        }
    }
}
