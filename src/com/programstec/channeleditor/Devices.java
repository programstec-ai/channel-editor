package com.programstec.channeleditor;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Typeface;
import android.os.Build;
import android.util.TypedValue;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * The receivers whose files the editor opens. This is information only: it never
 * opens a file, and every device is its own line so a screen reader reads them all.
 */
public class Devices {

    public static void show(Activity a) {
        ScrollView scroll = new ScrollView(a);
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(a, 18);
        box.setPadding(pad, dp(a, 8), pad, dp(a, 8));

        addText(a, box, a.getString(R.string.devices_intro), 16, false, false);
        // One device on one line under the format it uses, and only the devices whose
        // files were opened and written back here: no name without a file behind it.
        addHeading(a, box, R.string.dev_head_icon);
        addText(a, box, a.getString(R.string.dev_icon), 16, false, true);
        addHeading(a, box, R.string.dev_head_sunplus);
        addText(a, box, a.getString(R.string.dev_sunplus), 16, false, true);
        addHeading(a, box, R.string.dev_head_db);
        addText(a, box, a.getString(R.string.dev_icon_d20), 16, false, true);
        addHeading(a, box, R.string.dev_head_db15s);
        addText(a, box, a.getString(R.string.dev_db15s), 16, false, true);
        addHeading(a, box, R.string.dev_head_sqlbox);
        addText(a, box, a.getString(R.string.dev_sqlbox), 16, false, true);
        addText(a, box, a.getString(R.string.dev_twin), 16, false, true);
        addText(a, box, a.getString(R.string.dev_starnet), 16, false, true);
        addHeading(a, box, R.string.dev_head_chl);
        addText(a, box, a.getString(R.string.dev_chl), 16, false, true);

        scroll.addView(box);
        new AlertDialog.Builder(a)
                .setTitle(R.string.devices_title)
                .setView(scroll)
                .setPositiveButton(R.string.btn_close, null)
                .show();
    }

    private static int dp(Activity a, int value) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value,
                a.getResources().getDisplayMetrics());
    }

    private static void addHeading(Activity a, LinearLayout box, int text) {
        TextView v = new TextView(a);
        v.setText(text);
        v.setTextSize(17);
        v.setTypeface(null, Typeface.BOLD);
        v.setTextColor(a.getResources().getColor(R.color.heading));
        v.setPadding(0, dp(a, 14), 0, dp(a, 2));
        v.setFocusable(true);
        if (Build.VERSION.SDK_INT >= 28) v.setAccessibilityHeading(true);
        box.addView(v);
    }

    private static void addText(Activity a, LinearLayout box, String text, int size, boolean bold,
                                boolean focusable) {
        TextView v = new TextView(a);
        v.setText(text);
        v.setTextSize(size);
        if (bold) v.setTypeface(null, Typeface.BOLD);
        v.setTextColor(a.getResources().getColor(R.color.text_main));
        v.setPadding(0, dp(a, 4), 0, dp(a, 4));
        v.setFocusable(focusable);
        box.addView(v);
    }
}
