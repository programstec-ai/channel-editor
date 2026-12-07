package com.programstec.channeleditor;

import android.app.Activity;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.ListView;
import android.widget.TextView;

import com.programstec.channeleditor.core.Channel;
import com.programstec.channeleditor.core.ChannelStore;
import com.programstec.channeleditor.core.Fmt;
import com.programstec.channeleditor.core.Satellite;

import java.util.ArrayList;
import java.util.List;

/** The names that repeat in the file, with the real number of every copy, and the replace of two of them. */
public class DuplicatesActivity extends Activity {

    private static final class Row {
        final boolean header;
        final String text;
        final Channel channel;

        Row(boolean header, String text, Channel channel) {
            this.header = header;
            this.text = text;
            this.channel = channel;
        }
    }

    private final List<Row> rows = new ArrayList<Row>();
    private final List<Channel> picked = new ArrayList<Channel>();
    private ChannelStore store;
    private Adapter adapter;
    private CheckBox chkDelete;
    private TextView review;
    private TextView hint;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Fmt.setArabicDigits(Prefs.arabicDigits(this));
        setContentView(R.layout.activity_duplicates);
        Titles.set(this, R.string.dup_title);
        store = DuplicatesSession.store;
        if (store == null) { finish(); return; }
        hint = (TextView) findViewById(R.id.hint);
        review = (TextView) findViewById(R.id.review);
        chkDelete = (CheckBox) findViewById(R.id.chkDelete);
        ListView list = (ListView) findViewById(R.id.list);
        adapter = new Adapter();
        list.setAdapter(adapter);
        chkDelete.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(android.widget.CompoundButton v, boolean on) {
                update();
                announce(review.getText().toString());
            }
        });
        ((Button) findViewById(R.id.btnRun)).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { run(); }
        });
        ((Button) findViewById(R.id.btnBack)).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { finish(); }
        });
        fill();
    }

    /** Builds the list again from the file: every repeated name, then its copies. */
    private void fill() {
        rows.clear();
        picked.clear();
        int groups = 0;
        for (int type = ChannelStore.TV; type <= ChannelStore.RADIO; type++) {
            for (List<Channel> g : store.duplicateGroups(type)) {
                groups++;
                rows.add(new Row(true, getString(R.string.dup_group, g.get(0).name, Fmt.n(g.size())), null));
                for (Channel c : g) rows.add(new Row(false, rowText(c), c));
            }
        }
        hint.setText(groups == 0 ? getString(R.string.dup_none_file) : getString(R.string.dup_hint));
        adapter.notifyDataSetChanged();
        update();
    }

    /** Says one sentence about what just happened, once the screen has settled. */
    private void announce(final String text) {
        if (text == null || text.length() == 0) return;
        hint.postDelayed(new Runnable() {
            public void run() { hint.announceForAccessibility(text); }
        }, 250);
    }

    private String rowText(Channel c) {
        Satellite s = store.satellite(c.satId);
        String where = s == null || s.name == null ? "" : s.name;
        return getString(R.string.dup_row, c.name, c.positionLabel(), where);
    }

    /** Marks or unmarks one copy; two at most, the first one is the one that will be deleted. */
    private void toggle(Channel c) {
        if (picked.contains(c)) {
            picked.remove(c);
        } else {
            if (picked.size() >= 2) { announce(getString(R.string.dup_two_only)); return; }
            picked.add(c);
        }
        adapter.notifyDataSetChanged();
        update();
    }

    private void update() {
        boolean two = picked.size() == 2;
        review.setText(two ? Replace.review(this, store, picked.get(0), picked.get(1), chkDelete.isChecked()) : "");
    }

    private void run() {
        if (picked.size() != 2) { announce(getString(R.string.dup_two_only)); return; }
        Channel a = picked.get(0);
        Channel b = picked.get(1);
        store.beginUndo();
        if (chkDelete.isChecked()) {
            int changed = store.replaceWith(a, b);
            if (changed < 0) { announce(getString(R.string.replace_no_channel)); return; }
            announce(getString(R.string.replace_deleted, Fmt.n(changed)));
        } else {
            if (!store.swapPositions(a, b)) { announce(getString(R.string.replace_no_channel)); return; }
            announce(getString(R.string.replace_swapped));
        }
        fill();
    }

    private final class Adapter extends BaseAdapter {
        public int getCount() { return rows.size(); }
        public Object getItem(int i) { return rows.get(i); }
        public long getItemId(int i) { return i; }
        public int getViewTypeCount() { return 2; }
        public int getItemViewType(int i) { return rows.get(i).header ? 0 : 1; }
        public boolean areAllItemsEnabled() { return false; }
        public boolean isEnabled(int i) { return !rows.get(i).header; }

        public View getView(int i, View v, ViewGroup parent) {
            Row r = rows.get(i);
            if (r.header) {
                TextView t = (TextView) v;
                if (t == null) t = (TextView) getLayoutInflater().inflate(R.layout.row_dup_header, parent, false);
                t.setText(r.text);
                return t;
            }
            View row = v;
            if (row == null) row = getLayoutInflater().inflate(R.layout.row_dup, parent, false);
            TextView t = (TextView) row.findViewById(R.id.rowText);
            final CheckBox box = (CheckBox) row.findViewById(R.id.rowCheck);
            t.setText(r.text);
            box.setChecked(picked.contains(r.channel));
            View.OnClickListener click = new View.OnClickListener() {
                public void onClick(View x) { toggle((Channel) x.getTag()); }
            };
            row.setTag(r.channel);
            row.setOnClickListener(click);
            box.setTag(r.channel);
            box.setOnClickListener(click);
            return row;
        }
    }
}
