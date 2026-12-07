package com.programstec.channeleditor;

import android.app.Activity;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import com.programstec.channeleditor.core.Arabize;
import com.programstec.channeleditor.core.Fmt;
import com.programstec.channeleditor.core.NameField;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The names that were too long for the file, each with two or three shorter forms built from
 * its own words. Tapping a form fills that row's box, and the box stays his to change; «احفظ»
 * is the only thing that writes. «تخطَّ» leaves the channel on its old name and says so.
 *
 * Nothing here writes a name that does not fit: a box that is still too long says by how much
 * and refuses to save.
 */
public class LongNamesActivity extends Activity {

    /** Indices into ArabizeSession.proposals, and the state of each row. */
    private final List<Integer> which = new ArrayList<Integer>();
    private final List<String> text = new ArrayList<String>();
    private final List<Boolean> skipped = new ArrayList<Boolean>();
    private final List<Boolean> saved = new ArrayList<Boolean>();

    private ListView list;
    private TextView summary;

    @Override
    protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(LocaleHelper.wrap(base));
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Fmt.setArabicDigits(Prefs.arabicDigits(this));
        setContentView(R.layout.activity_long_names);
        Titles.set(this, R.string.long_title);
        list = (ListView) findViewById(R.id.list);
        summary = (TextView) findViewById(R.id.summary);

        List<Arabize.Proposal> all = ArabizeSession.proposals;
        if (all != null) {
            for (int i = 0; i < all.size(); i++) {
                Arabize.Proposal p = all.get(i);
                if (!p.tooLong) continue;
                which.add(i);
                text.add(p.arabic);
                skipped.add(Boolean.FALSE);
                saved.add(Boolean.FALSE);
            }
        }
        if (which.isEmpty()) {
            findViewById(R.id.empty).setVisibility(View.VISIBLE);
            findViewById(R.id.btnAll).setVisibility(View.GONE);
        }
        list.setAdapter(adapter);

        ((Button) findViewById(R.id.btnAll)).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { saveFirstForAll(); }
        });
        ((Button) findViewById(R.id.btnBack)).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { finish(); }
        });
        updateSummary();
    }

    private NameField field() {
        return ArabizeSession.field == null ? NameField.icon() : ArabizeSession.field;
    }

    /** The line that says how far over the limit a name is. */
    private String overLine(String name) {
        NameField f = field();
        int bytes = f.bytes(name);
        int over = bytes - f.maxBytes;
        return getString(R.string.long_over, Fmt.n(bytes), Fmt.n(f.maxBytes), Fmt.n(over));
    }

    private void updateSummary() {
        int done = 0, left = 0;
        for (int i = 0; i < which.size(); i++) {
            if (saved.get(i)) done++;
            else if (skipped.get(i)) left++;
        }
        String line = getString(R.string.long_done, Fmt.n(done), Fmt.n(left));
        summary.setText(line);
        summary.announceForAccessibility(line);
    }

    /** Writes one name into the channels, and marks the row done. */
    private void apply(int row, String name) {
        NameField f = field();
        String n = name == null ? "" : name.trim();
        if (n.length() == 0 || !f.fits(n)) {
            String said = overLine(n);
            summary.setText(said);
            summary.announceForAccessibility(said);
            return;
        }
        int index = which.get(row);
        Arabize.Proposal old = ArabizeSession.proposals.get(index);
        Arabize.Proposal fresh = Arabize.withName(old, n, f);
        ArabizeSession.proposals.set(index, fresh);
        Arabize.apply(Collections.singletonList(fresh), f);
        text.set(row, n);
        saved.set(row, Boolean.TRUE);
        skipped.set(row, Boolean.FALSE);
        adapter.notifyDataSetChanged();
        updateSummary();
    }

    /** One press: the first form offered for every row that is still waiting. */
    private void saveFirstForAll() {
        for (int row = 0; row < which.size(); row++) {
            if (saved.get(row) || skipped.get(row)) continue;
            Arabize.Proposal p = ArabizeSession.proposals.get(which.get(row));
            if (p.candidates.isEmpty()) continue;
            apply(row, p.candidates.get(0));
        }
        adapter.notifyDataSetChanged();
    }

    private final BaseAdapter adapter = new BaseAdapter() {
        public int getCount() { return which.size(); }
        public Object getItem(int i) { return which.get(i); }
        public long getItemId(int i) { return which.get(i); }

        public View getView(final int row, View reuse, ViewGroup parent) {
            // A fresh row every time: a recycled box would keep the previous row's
            // text watcher and write his typing into the wrong channel.
            View view = getLayoutInflater().inflate(R.layout.row_long_name, parent, false);
            final Arabize.Proposal p = ArabizeSession.proposals.get(which.get(row));
            final NameField f = field();

            TextView channel = (TextView) view.findViewById(R.id.rowChannel);
            channel.setText(p.original);
            channel.setContentDescription(p.original);

            final TextView over = (TextView) view.findViewById(R.id.rowOver);
            final EditText box = (EditText) view.findViewById(R.id.rowField);
            final Button save = (Button) view.findViewById(R.id.rowSave);
            final Button skip = (Button) view.findViewById(R.id.rowSkip);
            LinearLayout cands = (LinearLayout) view.findViewById(R.id.rowCandidates);

            cands.removeAllViews();
            for (final String candidate : p.candidates) {
                Button pick = new Button(LongNamesActivity.this);
                pick.setBackgroundResource(R.drawable.bg_button);
                pick.setText(candidate + " — " + Fmt.n(f.bytes(candidate)));
                pick.setTextSize(16);
                pick.setMinHeight(dp(48));
                pick.setAllCaps(false);
                pick.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        // A form fills the box; it does not save anything by itself.
                        box.setText(candidate);
                        box.setSelection(box.getText().length());
                        box.requestFocus();
                    }
                });
                cands.addView(pick);
            }
            if (p.candidates.isEmpty()) {
                TextView none = new TextView(LongNamesActivity.this);
                none.setText(R.string.long_none);
                none.setTextSize(15);
                cands.addView(none);
            }

            box.setText(text.get(row));
            box.setEnabled(!saved.get(row));
            over.setText(saved.get(row) ? "" : overLine(text.get(row)));

            box.addTextChangedListener(new TextWatcher() {
                public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
                public void onTextChanged(CharSequence s, int a, int b, int c) { }
                public void afterTextChanged(Editable s) {
                    String now = s == null ? "" : s.toString();
                    text.set(row, now);
                    over.setText(overLine(now));
                    save.setEnabled(f.fits(now.trim()));
                }
            });
            save.setEnabled(!saved.get(row) && f.fits(text.get(row).trim()));
            save.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    apply(row, box.getText().toString());
                }
            });
            skip.setEnabled(!saved.get(row));
            skip.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    skipped.set(row, Boolean.TRUE);
                    text.set(row, p.arabic);
                    adapter.notifyDataSetChanged();
                    updateSummary();
                }
            });
            return view;
        }
    };

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density);
    }
}
