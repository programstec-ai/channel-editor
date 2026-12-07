package com.programstec.channeleditor;

import android.content.Context;
import android.util.AttributeSet;
import android.view.KeyEvent;
import android.widget.ListView;

/** ListView that reports a held Enter key, for the quick menu. */
public class ChannelListView extends ListView {

    public interface OnKeyHoldListener {
        void onKeyHold(int position);
    }

    private OnKeyHoldListener holdListener;

    public ChannelListView(Context context) { super(context); }

    public ChannelListView(Context context, AttributeSet attrs) { super(context, attrs); }

    public ChannelListView(Context context, AttributeSet attrs, int defStyle) { super(context, attrs, defStyle); }

    public void setOnKeyHoldListener(OnKeyHoldListener l) { holdListener = l; }

    /** About five rows; the rest of the screen stays usable. */
    private static final int MAX_ROWS = 5;
    private static final int ROW_DP = 49;

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
        int cap = (int) (MAX_ROWS * ROW_DP * getResources().getDisplayMetrics().density);
        int h = Math.min(getMeasuredHeight(), cap);
        setMeasuredDimension(getMeasuredWidth(), h);
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        boolean enter = keyCode == KeyEvent.KEYCODE_ENTER
                || keyCode == KeyEvent.KEYCODE_DPAD_CENTER
                || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER;
        if (enter && event.getRepeatCount() > 0 && holdListener != null) {
            holdListener.onKeyHold(getSelectedItemPosition());
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }
}
