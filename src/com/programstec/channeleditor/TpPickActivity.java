package com.programstec.channeleditor;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.ListView;
import android.widget.TextView;

import com.programstec.channeleditor.core.Fmt;
import com.programstec.channeleditor.core.tp.TpCount;
import com.programstec.channeleditor.core.tp.TpList;
import com.programstec.channeleditor.core.tp.TpPos;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The satellites a loaded transponder list speaks about, one row each, and none of
 * them chosen. He marks the ones he wants and continues; the merge is worked out on
 * those alone, so a list that holds every satellite no longer writes all of them.
 */
public class TpPickActivity extends Activity {

    public static final String EXTRA_POSITIONS = "positions";

    /** The list being chosen from: the channels screen sets it before opening this page. */
    public static TpList pending;

    private static final long ANNOUNCE_MS = 250;

    private final List<Integer> positions = new ArrayList<Integer>();
    private final List<String> rows = new ArrayList<String>();
    private ListView list;
    private TextView status;
    private String shownLook;

    @Override
    protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(LocaleHelper.wrap(base));
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Fmt.setArabicDigits(Prefs.arabicDigits(this));
        setContentView(R.layout.activity_tp_pick);
        Titles.set(this, R.string.tp_pick_title);
        if (pending == null) { finish(); return; }
        status = (TextView) findViewById(R.id.status);
        list = (ListView) findViewById(R.id.list);
        Map<Integer, String> names = pending.satelliteNames();
        String lang = LocaleHelper.getLang(this);
        for (Integer pos : pending.positions()) {
            positions.add(pos);
            String name = names.get(pos);
            String where = Fmt.n(TpPos.label(pos.intValue()));
            if (name == null || name.length() == 0) name = where;
            rows.add(getString(R.string.tp_sat_row, name, where,
                    TpCount.of(pending.entriesOf(pos.intValue()).size(), lang)));
        }
        if (rows.isEmpty()) { finish(); return; }
        list.setAdapter(new ArrayAdapter<String>(this,
                android.R.layout.simple_list_item_multiple_choice, rows));
        list.setChoiceMode(ListView.CHOICE_MODE_MULTIPLE);
        list.setOnItemClickListener(new android.widget.AdapterView.OnItemClickListener() {
            public void onItemClick(android.widget.AdapterView<?> parent, View view, int at, long id) {
                // the box is already flipped here; the line follows it a moment later
                list.post(new Runnable() {
                    public void run() { showChosen(false); }
                });
            }
        });
        ((Button) findViewById(R.id.btnPickAll)).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { checkAll(true); }
        });
        ((Button) findViewById(R.id.btnPickNone)).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { checkAll(false); }
        });
        ((Button) findViewById(R.id.btnPickGo)).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { done(); }
        });
        shownLook = Sections.lookKey(this);
        showChosen(false);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (Sections.staleLook(this, shownLook)) recreate();
    }

    /** The positions whose row is ticked, in the order the list shows them. */
    private List<Integer> chosen() {
        List<Integer> out = new ArrayList<Integer>();
        if (list == null) return out;
        for (int i = 0; i < positions.size(); i++) {
            if (list.isItemChecked(i)) out.add(positions.get(i));
        }
        return out;
    }

    /** The line under the list: the chosen satellites by name and position. */
    private void showChosen(boolean announce) {
        StringBuilder b = new StringBuilder();
        Map<Integer, String> names = pending.satelliteNames();
        for (Integer pos : chosen()) {
            if (b.length() > 0) b.append(", ");
            String name = names.get(pos);
            String where = Fmt.n(TpPos.label(pos.intValue()));
            if (name == null || name.length() == 0) b.append(where);
            else b.append(name).append(" ").append(where);
        }
        final String text = b.length() == 0 ? ""
                : getString(R.string.tp_selected_sats, b.toString());
        status.setText(text);
        if (announce && text.length() > 0) {
            status.postDelayed(new Runnable() {
                public void run() { status.announceForAccessibility(text); }
            }, ANNOUNCE_MS);
        }
    }

    private void checkAll(boolean on) {
        for (int i = 0; i < positions.size(); i++) list.setItemChecked(i, on);
        showChosen(true);
    }

    private void done() {
        List<Integer> picked = chosen();
        if (picked.isEmpty()) {
            String msg = getString(R.string.tp_pick_none);
            status.setText(msg);
            status.announceForAccessibility(msg);
            return;
        }
        int[] out = new int[picked.size()];
        for (int i = 0; i < out.length; i++) out[i] = picked.get(i).intValue();
        Intent result = new Intent();
        result.putExtra(EXTRA_POSITIONS, out);
        setResult(RESULT_OK, result);
        finish();
    }
}
