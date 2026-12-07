package com.programstec.channeleditor;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.Spinner;
import android.widget.TextView;

import com.programstec.channeleditor.core.Arabize;
import com.programstec.channeleditor.core.Fmt;
import com.programstec.channeleditor.core.Lang;

import java.util.ArrayList;
import java.util.List;

/**
 * Reviews the Arabized names one by one before anything is written. Every name is
 * his to keep or drop: each row carries its own box, and the box at the top turns
 * the whole set on or off.
 */
public class ArabizeActivity extends Activity {

    private final List<Arabize.Proposal> props = new ArrayList<Arabize.Proposal>();
    private final List<String> shown = new ArrayList<String>();
    private boolean[] chosen = new boolean[0];
    private boolean[] hand = new boolean[0];
    private ListView list;
    private CheckBox chkAll;
    private Spinner methodBox;

    /** Without this the screen ran in the phone's language, not the one chosen in the app. */
    @Override
    protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(LocaleHelper.wrap(base));
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Fmt.setArabicDigits(Prefs.arabicDigits(this));
        setContentView(R.layout.activity_arabize);
        Titles.set(this, R.string.arabize_review);
        if (ArabizeSession.proposals == null) { finish(); return; }
        list = (ListView) findViewById(R.id.list);
        chkAll = (CheckBox) findViewById(R.id.chkAll);
        chkAll.setChecked(true);
        chkAll.setOnCheckedChangeListener(allListener);
        list.setAdapter(adapter);
        methodBox = (Spinner) findViewById(R.id.methodBox);
        ArrayAdapter<String> methods = new ArrayAdapter<String>(this,
                android.R.layout.simple_spinner_item, new String[]{
                getString(R.string.arabize_method_words),
                getString(R.string.arabize_method_dict),
                getString(R.string.arabize_method_rules)});
        methods.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        methodBox.setAdapter(methods);
        methodBox.setSelection(Prefs.arabizeMethod(this), false);
        ((Button) findViewById(R.id.btnMethodRun)).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { rebuild(); }
        });
        ((Button) findViewById(R.id.btnAccept)).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { acceptAll(); }
        });
        ((Button) findViewById(R.id.btnCancel)).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { finish(); }
        });
        load(ArabizeSession.proposals);
    }

    /** A fresh set of proposals: every name chosen again, nothing typed by hand. */
    private void load(List<Arabize.Proposal> fresh) {
        props.clear();
        props.addAll(fresh);
        chosen = new boolean[props.size()];
        hand = new boolean[props.size()];
        for (int i = 0; i < props.size(); i++) {
            Arabize.Proposal p = props.get(i);
            chosen[i] = p.changesName() && p.arabic.length() > 0 && !p.tooLong;
        }
        if (chkAll != null) {
            chkAll.setOnCheckedChangeListener(null);
            chkAll.setChecked(true);
            chkAll.setOnCheckedChangeListener(allListener);
        }
        refresh();
    }

    /** Works the names out again with the method he picked, and says which one ran. */
    private void rebuild() {
        if (ArabizeSession.channels == null) return;
        final int at = methodBox == null ? 0 : methodBox.getSelectedItemPosition();
        Prefs.setArabizeMethod(this, at);
        // A big file takes a moment to work through; it runs off the main thread so the
        // screen keeps answering, and he hears that it started.
        say(getString(R.string.arabize_working));
        new Thread(new Runnable() {
            public void run() {
                Arabize.Method method = at == 1 ? Arabize.Method.DICT
                        : at == 2 ? Arabize.Method.RULES : Arabize.Method.WORDS;
                final List<Arabize.Proposal> fresh = Arabize.run(ArabizeSession.channels,
                        ArabizeSession.dict, ArabizeSession.words, method, ArabizeSession.field);
                runOnUiThread(new Runnable() {
                    public void run() {
                        if (isFinishing() || isDestroyed()) return;
                        load(fresh);
                        String name = at == 1 ? getString(R.string.arabize_method_dict)
                                : at == 2 ? getString(R.string.arabize_method_rules)
                                : getString(R.string.arabize_method_words);
                        say(getString(R.string.arabize_method_done, name));
                    }
                });
            }
        }).start();
    }

    /** Says one line on the summary row, so the reader hears it wherever the focus is. */
    private void say(String text) {
        TextView s = (TextView) findViewById(R.id.summary);
        if (s != null) s.announceForAccessibility(text);
    }

    private final CompoundButton.OnCheckedChangeListener allListener =
            new CompoundButton.OnCheckedChangeListener() {
        public void onCheckedChanged(CompoundButton v, boolean on) {
            for (int i = 0; i < chosen.length; i++) {
                Arabize.Proposal p = props.get(i);
                chosen[i] = on && p.changesName() && p.arabic.length() > 0 && !p.tooLong;
            }
            adapter.notifyDataSetChanged();
            refreshCount();
        }
    };

    private String sourceLabel(Arabize.Proposal p) {
        switch (p.source) {
            case DICTIONARY: return getString(R.string.arabize_src_dict);
            case WORDS: return getString(R.string.arabize_src_words);
            case RULES: return getString(R.string.arabize_src_rules);
            case ALREADY_ARABIC: return getString(R.string.arabize_src_dict);
            default: return getString(R.string.arabize_untranslated);
        }
    }

    private String rowText(Arabize.Proposal p) {
        if (p.source == Arabize.Source.UNTRANSLATED || p.arabic.length() == 0) {
            return p.original + " — " + getString(R.string.arabize_untranslated);
        }
        String line = p.original + " ← " + p.arabic + " — " + sourceLabel(p);
        if (p.tooLong) line += " — " + overLine(p.arabic);
        return line;
    }

    /** How far over the file's limit a name is, in the file's own bytes. */
    private String overLine(String name) {
        com.programstec.channeleditor.core.NameField f = ArabizeSession.field == null
                ? com.programstec.channeleditor.core.NameField.icon() : ArabizeSession.field;
        int bytes = f.bytes(name);
        return getString(R.string.long_over, Fmt.n(bytes), Fmt.n(f.maxBytes),
                Fmt.n(bytes - f.maxBytes));
    }

    /** How many names are waiting on the suggestion screen. */
    private int tooLongCount() {
        int n = 0;
        for (Arabize.Proposal p : props) if (p.tooLong) n++;
        return n;
    }

    /** Opens the screen that offers shorter forms for the names that did not fit. */
    private void openLongNames() {
        startActivity(new android.content.Intent(this, LongNamesActivity.class));
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (list != null && ArabizeSession.proposals != null) {
            props.clear();
            props.addAll(ArabizeSession.proposals);
            if (chosen.length != props.size()) {
                boolean[] c = new boolean[props.size()];
                boolean[] h = new boolean[props.size()];
                for (int i = 0; i < Math.min(chosen.length, c.length); i++) {
                    c[i] = chosen[i];
                    h[i] = hand[i];
                }
                chosen = c;
                hand = h;
            }
            refresh();
        }
    }

    private void refresh() {
        shown.clear();
        int ready = 0, none = 0, shortCount = 0, handCount = 0, picked = 0;
        for (int i = 0; i < props.size(); i++) {
            Arabize.Proposal p = props.get(i);
            shown.add(rowText(p));
            if (p.source == Arabize.Source.UNTRANSLATED || p.arabic.length() == 0) none++;
            else ready++;
            if (p.tooLong) shortCount++;
            if (hand[i]) handCount++;
            if (chosen[i]) picked++;
        }
        adapter.notifyDataSetChanged();
        TextView s = (TextView) findViewById(R.id.summary);
        s.setText(getString(R.string.arabize_summary, Fmt.n(ready), Fmt.n(none),
                Fmt.n(shortCount), Fmt.n(handCount), Fmt.n(picked)));
        s.announceForAccessibility(s.getText());
        Button longBtn = (Button) findViewById(R.id.btnLong);
        if (longBtn != null) {
            if (tooLongCount() > 0) {
                longBtn.setVisibility(View.VISIBLE);
                longBtn.setText(getString(R.string.long_entry, Fmt.n(tooLongCount())));
                longBtn.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) { openLongNames(); }
                });
            } else {
                longBtn.setVisibility(View.GONE);
            }
        }
    }

    private void edit(final int index) {
        final Arabize.Proposal p = props.get(index);
        final EditText input = new EditText(this);
        input.setText(p.arabic);
        input.setHint(R.string.arabize_edit_hint);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setSingleLine(true);
        AskInput.show(new AlertDialog.Builder(this)
                .setTitle(R.string.arabize_edit_title)
                .setView(input)
                .setPositiveButton(R.string.ok, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        Arabize.Proposal q = Arabize.withName(p, input.getText().toString(),
                                ArabizeSession.field);
                        props.set(index, q);
                        if (q.changesName() && q.arabic.length() > 0) {
                            chosen[index] = true;
                            hand[index] = true;
                        }
                        refresh();
                    }
                })
                .setNegativeButton(R.string.cancel, null), input);
    }

    private void acceptAll() {
        final List<Arabize.Proposal> picked = new ArrayList<Arabize.Proposal>();
        for (int i = 0; i < props.size(); i++) if (chosen[i]) picked.add(props.get(i));
        if (picked.isEmpty()) {
            String msg = getString(R.string.arabize_none_chosen);
            android.widget.Toast.makeText(this, msg, android.widget.Toast.LENGTH_LONG).show();
            ((TextView) findViewById(R.id.summary)).announceForAccessibility(msg);
            return;
        }
        final int[] renamed = new int[1];
        new BulkProgress(this).start(getString(R.string.arabize_review), picked.size(),
                new BulkProgress.Step() {
                    public int run(int from, int to) {
                        renamed[0] += Arabize.apply(picked.subList(from, to), ArabizeSession.field);
                        return to - from;
                    }
                },
                new Runnable() {
                    public void run() {
                        int n = renamed[0];
                        ArabizeSession.accepted = n > 0;
                        if (n > 0) setResult(RESULT_OK); else setResult(RESULT_CANCELED);
                        finish();
                    }
                });
    }

    private final BaseAdapter adapter = new BaseAdapter() {
        public int getCount() { return shown.size(); }
        public Object getItem(int i) { return shown.get(i); }
        public long getItemId(int i) { return i; }

        public View getView(final int i, View reuse, ViewGroup parent) {
            View row = reuse != null ? reuse
                    : getLayoutInflater().inflate(R.layout.row_arabize, parent, false);
            final CheckBox box = (CheckBox) row.findViewById(R.id.rowCheck);
            TextView text = (TextView) row.findViewById(R.id.rowText);
            Arabize.Proposal p = props.get(i);
            boolean selectable = p.changesName() && p.arabic.length() > 0;
            box.setOnCheckedChangeListener(null);
            box.setEnabled(selectable);
            box.setChecked(selectable && chosen[i]);
            box.setContentDescription(shown.get(i));
            box.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
                public void onCheckedChanged(CompoundButton v, boolean on) {
                    chosen[i] = on;
                    refreshCount();
                }
            });
            text.setText(shown.get(i));
            text.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { edit(i); }
            });
            return row;
        }
    };

    /** Only the counter moves when a single row is ticked. */
    private void refreshCount() {
        int picked = 0, handCount = 0, selectable = 0;
        for (int i = 0; i < chosen.length; i++) {
            if (chosen[i]) picked++;
            if (hand[i]) handCount++;
            Arabize.Proposal p = props.get(i);
            if (p.changesName() && p.arabic.length() > 0) selectable++;
        }
        TextView s = (TextView) findViewById(R.id.summary);
        int ready = 0, none = 0, shortCount = 0;
        for (Arabize.Proposal p : props) {
            if (p.source == Arabize.Source.UNTRANSLATED || p.arabic.length() == 0) none++;
            else ready++;
            if (p.tooLong) shortCount++;
        }
        s.setText(getString(R.string.arabize_summary, Fmt.n(ready), Fmt.n(none),
                Fmt.n(shortCount), Fmt.n(handCount), Fmt.n(picked)));
        if (chkAll != null) {
            chkAll.setOnCheckedChangeListener(null);
            chkAll.setChecked(selectable > 0 && picked == selectable);
            chkAll.setOnCheckedChangeListener(allListener);
        }
    }
}
