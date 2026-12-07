package com.programstec.channeleditor;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;

/**
 * The satellite chooser: a dropdown that holds the satellites, then تنفيذ. It is the same
 * box everywhere the app asks which satellite he works on, so the answer is chosen the
 * same way at the gate and on the channel screen. A reader lands on the dropdown, opens
 * it, hears the satellites one by one, hears the one it settles on, then presses تنفيذ.
 */
public final class SatPick {
    private SatPick() {}

    /** What to do with the row he settled on, and with a cancel. */
    public interface OnPick {
        void picked(int index);
    }

    public static void show(Activity a, int titleRes, CharSequence hint, final CharSequence[] labels,
                            int selected, final OnPick onPick, final Runnable onCancel) {
        final Spinner spin = new Spinner(a);
        ArrayAdapter<CharSequence> ad = new ArrayAdapter<CharSequence>(a,
                android.R.layout.simple_spinner_item, labels);
        ad.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spin.setAdapter(ad);
        if (selected >= 0 && selected < labels.length) spin.setSelection(selected, false);

        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = Math.round(16f * a.getResources().getDisplayMetrics().density);
        box.setPadding(pad, pad, pad, pad);
        if (hint != null && hint.length() > 0) {
            TextView h = new TextView(a);
            h.setText(hint);
            box.addView(h);
        }
        box.addView(spin, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));

        final AlertDialog dlg = new AlertDialog.Builder(a)
                .setTitle(titleRes)
                .setView(box)
                .setPositiveButton(R.string.btn_run, null)
                .setNegativeButton(R.string.cancel, null)
                .create();
        // The row he was given is not a row he chose, so the first one is not read twice.
        final boolean[] spoken = {false};
        spin.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            public void onItemSelected(AdapterView<?> parent, View v, int pos, long id) {
                if (!spoken[0]) { spoken[0] = true; return; }
                CharSequence said = (CharSequence) parent.getItemAtPosition(pos);
                spin.announceForAccessibility(said);
            }

            public void onNothingSelected(AdapterView<?> parent) { }
        });
        dlg.setOnShowListener(new DialogInterface.OnShowListener() {
            public void onShow(DialogInterface d) {
                spin.requestFocus();
                ((AlertDialog) d).getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(
                        new View.OnClickListener() {
                            public void onClick(View v) {
                                int which = spin.getSelectedItemPosition();
                                dlg.dismiss();
                                if (onPick != null) onPick.picked(which);
                            }
                        });
                ((AlertDialog) d).getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener(
                        new View.OnClickListener() {
                            public void onClick(View v) {
                                dlg.dismiss();
                                if (onCancel != null) onCancel.run();
                            }
                        });
            }
        });
        dlg.show();
    }
}
