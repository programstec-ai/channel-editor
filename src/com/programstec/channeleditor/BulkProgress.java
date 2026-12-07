package com.programstec.channeleditor;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Handler;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import com.programstec.channeleditor.core.Fmt;

/**
 * A percentage bar for the long jobs: renaming the whole list, locking or skipping a big
 * selection, moving a big one. The work runs in slices on the screen's own thread, so the
 * bar moves, the percentage is spoken every ten percent, and the job is not slowed down by
 * a second thread. It says when it is done.
 */
public class BulkProgress {

    /** One slice of the job: does the items from..to-1 and returns how many it finished. */
    public interface Step {
        int run(int from, int to);
    }

    private static final int CHUNK = 150;
    private static final int SAY_EVERY = 10;
    private static final long LEAVE_MS = 600;

    private final Activity activity;
    private final Handler handler = new Handler();
    private AlertDialog dialog;
    private ProgressBar bar;
    private TextView label;
    private int total;
    private int done;
    private int said;
    private Step step;
    private Runnable onDone;

    public BulkProgress(Activity activity) {
        this.activity = activity;
    }

    public void start(CharSequence title, int total, Step step, Runnable onDone) {
        this.total = total < 1 ? 1 : total;
        this.step = step;
        this.onDone = onDone;
        this.done = 0;
        this.said = 0;

        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (16 * activity.getResources().getDisplayMetrics().density);
        box.setPadding(pad, pad, pad, pad);

        label = new TextView(activity);
        label.setText(said(0));
        box.addView(label);

        bar = new ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        bar.setProgress(0);
        bar.setContentDescription(said(0));
        box.addView(bar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        dialog = new AlertDialog.Builder(activity)
                .setTitle(title)
                .setView(box)
                .setCancelable(false)
                .show();
        say(said(0));
        handler.post(tick);
    }

    private String said(int percent) {
        return activity.getString(R.string.progress_percent, Fmt.n(percent));
    }

    /** Says it through the label inside the dialog, which is the window the reader is in. */
    private void say(String text) {
        if (label == null) return;
        label.setText(text);
        label.announceForAccessibility(text);
    }

    private final Runnable tick = new Runnable() {
        public void run() {
            int to = Math.min(done + CHUNK, total);
            try {
                if (step != null) step.run(done, to);
            } catch (Throwable ignored) {
                // a slice that fails must not leave the bar stuck
            }
            done = to;
            int percent = (int) (done * 100L / total);
            if (bar != null) {
                bar.setProgress(percent);
                bar.setContentDescription(said(percent));
            }
            if (percent >= said + SAY_EVERY || percent >= 100) {
                said = percent;
                say(said(percent));
            }
            if (done < total) { handler.post(this); return; }
            say(activity.getString(R.string.progress_done));
            handler.postDelayed(new Runnable() {
                public void run() {
                    if (dialog != null && dialog.isShowing()) dialog.dismiss();
                    if (onDone != null) onDone.run();
                }
            }, LEAVE_MS);
        }
    };
}
