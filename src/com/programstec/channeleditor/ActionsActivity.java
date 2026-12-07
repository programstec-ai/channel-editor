package com.programstec.channeleditor;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;

/**
 * Everything the channel screen used to keep in rows of buttons under the list, on one
 * full screen so the list itself gets the whole screen back. One action is chosen, the
 * screen closes, and the channel screen runs it.
 */
public class ActionsActivity extends Activity {

    public static final String EXTRA_ACTION = "action";
    public static final String EXTRA_VIEW_LABEL = "view_label";
    public static final String EXTRA_SEARCH_LABEL = "search_label";
    public static final String EXTRA_SELECT_LABEL = "select_label";
    public static final String EXTRA_CAN_UNDO = "can_undo";

    public static final int A_VIEW = 1;
    public static final int A_CHAN_ACTION = 2;
    public static final int A_RUN = 3;
    public static final int A_SEARCH = 4;
    public static final int A_SEARCH_NUM = 5;
    public static final int A_ARABIZE = 6;
    public static final int A_SCAN = 7;
    public static final int A_SELECT_ALL = 8;
    public static final int A_DUPLICATES = 9;
    public static final int A_UNDO = 10;

    @Override
    protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(LocaleHelper.wrap(base));
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        com.programstec.channeleditor.core.Fmt.setArabicDigits(Prefs.arabicDigits(this));
        setContentView(R.layout.activity_actions);
        Titles.set(this, R.string.actions_title);

        Intent in = getIntent();
        String viewLabel = in == null ? null : in.getStringExtra(EXTRA_VIEW_LABEL);
        String searchLabel = in == null ? null : in.getStringExtra(EXTRA_SEARCH_LABEL);
        String selectLabel = in == null ? null : in.getStringExtra(EXTRA_SELECT_LABEL);
        boolean canUndo = in != null && in.getBooleanExtra(EXTRA_CAN_UNDO, false);

        LinearLayout box = (LinearLayout) findViewById(R.id.actions);
        add(box, viewLabel == null ? getString(R.string.actions_title) : viewLabel, A_VIEW);
        add(box, getString(R.string.chan_actions_btn), A_CHAN_ACTION);
        add(box, getString(R.string.btn_run), A_RUN);
        add(box, searchLabel == null ? getString(R.string.btn_search) : searchLabel, A_SEARCH);
        add(box, getString(R.string.btn_search_num), A_SEARCH_NUM);
        add(box, getString(R.string.arabize), A_ARABIZE);
        add(box, getString(R.string.btn_scan), A_SCAN);
        add(box, selectLabel == null ? getString(R.string.sel_all) : selectLabel, A_SELECT_ALL);
        add(box, getString(R.string.dup_button), A_DUPLICATES);
        if (canUndo) add(box, getString(R.string.undo_button), A_UNDO);

        findViewById(R.id.btnBack).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                setResult(RESULT_CANCELED);
                finish();
            }
        });
    }

    private void add(LinearLayout box, String label, final int action) {
        Button btn = new Button(this);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        lp.setMargins(0, 0, 0, dp(4));
        btn.setLayoutParams(lp);
        btn.setMinHeight(0);
        btn.setMinimumHeight(0);
        btn.setPadding(dp(6), 0, dp(6), 0);
        btn.setTextSize(16f);
        btn.setText(label);
        btn.setAllCaps(false);
        btn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                Intent out = new Intent();
                out.putExtra(EXTRA_ACTION, action);
                setResult(RESULT_OK, out);
                finish();
            }
        });
        box.addView(btn);
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }
}
