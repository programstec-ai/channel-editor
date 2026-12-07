package com.programstec.channeleditor;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;

/**
 * A box of writing in a dialog must be ready to type in the moment the dialog opens.
 * Asking once, after show(), was not enough: at that moment the window has not taken
 * input focus yet, so the request is dropped and the field looks dead. So the window
 * asks for the keyboard before it is shown, the first field takes focus when it appears,
 * the request is repeated three times, and every field asks again when it is touched.
 */
public final class AskInput {

    /** After the first request, which goes with the dialog's own show. */
    private static final int[] RETRY_MS = {100, 350, 700};

    private AskInput() {
    }

    /**
     * Shows the dialog and opens the keyboard on its first field. The fields come in the
     * order they should take focus, and every one of them opens the keyboard when touched.
     */
    public static AlertDialog show(AlertDialog.Builder builder, final EditText... fields) {
        for (EditText f : fields) prepare(f);
        final AlertDialog dialog = builder.create();
        final EditText first = fields.length > 0 ? fields[0] : null;
        askWindow(dialog);
        dialog.setOnShowListener(new DialogInterface.OnShowListener() {
            public void onShow(DialogInterface d) {
                askWindow(dialog);
                if (first == null) return;
                first.requestFocus();
                ask(first);
                for (int delay : RETRY_MS) retry(dialog, first, delay);
            }
        });
        dialog.show();
        return dialog;
    }

    /** The window itself asks for the keyboard before it is shown, which is the part that was missing. */
    private static void askWindow(AlertDialog dialog) {
        Window w = dialog.getWindow();
        if (w == null) return;
        w.clearFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM);
        w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE
                | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
    }

    /** A field that takes focus by itself and asks for the keyboard every time it is touched. */
    private static void prepare(final EditText f) {
        if (f == null) return;
        f.setFocusable(true);
        f.setFocusableInTouchMode(true);
        f.setEnabled(true);
        f.setShowSoftInputOnFocus(true);
        f.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                f.requestFocus();
                ask(f);
            }
        });
        f.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            public void onFocusChange(View v, boolean hasFocus) {
                if (hasFocus) ask(f);
            }
        });
    }

    /** Three more requests after the first, for the moment the window takes input focus. */
    private static void retry(final AlertDialog dialog, final EditText f, int delayMs) {
        new Handler(Looper.getMainLooper()).postDelayed(new Runnable() {
            public void run() {
                if (!dialog.isShowing()) return;
                if (!f.hasFocus()) f.requestFocus();
                ask(f);
            }
        }, delayMs);
    }

    private static void ask(EditText f) {
        if (f == null || f.getWindowToken() == null) return;
        InputMethodManager imm = (InputMethodManager)
                f.getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm == null) return;
        imm.showSoftInput(f, InputMethodManager.SHOW_IMPLICIT);
    }
}
