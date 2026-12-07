package com.programstec.channeleditor;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;

import com.programstec.channeleditor.core.ChannelDb;
import com.programstec.channeleditor.core.ChannelStore;
import com.programstec.channeleditor.core.Fmt;
import com.programstec.channeleditor.core.Satellite;
import com.programstec.channeleditor.core.Transponder;

import java.util.List;

/** Editing, deleting and adding a transponder, on the satellite the channels screen is in. */
public class TpManageActivity extends Activity {

    public static final String EXTRA_SAT = "sat";

    private static final int ACT_EDIT = 0;
    private static final int ACT_DELETE = 1;
    private static final int ACT_ADD = 2;
    private static final long ANNOUNCE_MS = 250;

    private ChannelStore store;
    private ChannelDb db;
    private int satId = -1;
    private int action = ACT_EDIT;
    private Transponder picked;
    private Button btnTpPick, btnTpAction;
    private TextView status, satLine;
    private String shownLang;

    @Override
    protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(LocaleHelper.wrap(base));
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Fmt.setArabicDigits(Prefs.arabicDigits(this));
        setContentView(R.layout.activity_tp_manage);
        Titles.set(this, R.string.tp_manage_title);
        store = SatSession.store;
        db = SatSession.db;
        if (store == null || db == null) { finish(); return; }
        satId = getIntent() == null ? -1 : getIntent().getIntExtra(EXTRA_SAT, -1);
        if (satId < 0 && !store.satellites().isEmpty()) satId = store.satellites().get(0).id;

        satLine = (TextView) findViewById(R.id.satLine);
        status = (TextView) findViewById(R.id.status);
        btnTpPick = (Button) findViewById(R.id.btnTpPick);
        btnTpAction = (Button) findViewById(R.id.btnTpAction);
        btnTpPick.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { pickTransponder(); }
        });
        btnTpAction.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { chooseAction(); }
        });
        findViewById(R.id.btnTpRun).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { runAction(); }
        });
        Sections.wireBack(this);
        Sections.wire(this, Sections.SEC_FILE);
        shownLang = LocaleHelper.getLang(this);
        refresh();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (Sections.staleLanguage(this, shownLang)) recreate();
    }

    /** The row for one transponder: its frequency, its rate, and how many channels sit on it. */
    private String label(Transponder t) {
        int n = store.channelsOfTp(t.id);
        return Fmt.n(t.freq) + " / " + Fmt.n(t.symbolRate) + " · "
                + (n > 0 ? getString(R.string.tp_channel_count, Fmt.n(n)) : getString(R.string.tp_no_channels));
    }

    private boolean canEditTp() { return db != null && db.canEditTransponders(); }
    private boolean canDeleteTp() { return store != null && store.canDeleteTransponders(db); }
    private boolean canAddTp() { return db != null && db.canAddTransponders(); }
    private boolean canAnyTp() { return canEditTp() || canDeleteTp() || canAddTp(); }

    /** An action the file cannot do is never left standing as the chosen one. */
    private void fitAction() {
        if (action == ACT_ADD && !canAddTp()) action = canEditTp() ? ACT_EDIT : ACT_DELETE;
        else if (action == ACT_DELETE && !canDeleteTp()) action = canEditTp() ? ACT_EDIT : ACT_ADD;
        else if (action == ACT_EDIT && !canEditTp()) action = canAddTp() ? ACT_ADD : ACT_DELETE;
    }

    private void refresh() {
        Satellite s = store.satellite(satId);
        satLine.setText(s == null ? "" : s.name);
        fitAction();
        boolean any = canAnyTp();
        int vis = any ? View.VISIBLE : View.GONE;
        btnTpPick.setVisibility(vis);
        btnTpAction.setVisibility(vis);
        findViewById(R.id.btnTpRun).setVisibility(vis);
        btnTpPick.setText(picked == null ? getString(R.string.tp_pick) : label(picked));
        btnTpAction.setText(action == ACT_EDIT ? R.string.tp_action_edit
                : action == ACT_DELETE ? R.string.tp_action_delete : R.string.tp_action_add);
        if (!any) { status.setText(R.string.sat_nothing_here); return; }
        status.setText(picked == null ? getString(R.string.tp_pick) : label(picked));
    }

    private void announce(String text) {
        if (status == null) return;
        status.setText(text);
        final String said = text;
        status.postDelayed(new Runnable() {
            public void run() { status.announceForAccessibility(said); }
        }, ANNOUNCE_MS);
    }

    private void pickTransponder() {
        final List<Transponder> list = store.transpondersOf(satId);
        if (list.isEmpty()) { announce(getString(R.string.tp_none)); return; }
        String[] names = new String[list.size()];
        int checked = -1;
        for (int i = 0; i < list.size(); i++) {
            names[i] = label(list.get(i));
            if (picked != null && list.get(i).id == picked.id) checked = i;
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.tp_pick)
                .setSingleChoiceItems(names, checked, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        picked = list.get(which);
                        d.dismiss();
                        refresh();
                        announce(label(picked));
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void chooseAction() {
        // Only what the open file can actually do: adding is dropped for a file that keeps no new ones.
        java.util.List<Integer> keep = new java.util.ArrayList<Integer>();
        keep.add(Integer.valueOf(ACT_EDIT));
        keep.add(Integer.valueOf(ACT_DELETE));
        if (db != null && db.canAddTransponders()) keep.add(Integer.valueOf(ACT_ADD));
        final int[] ids = new int[keep.size()];
        String[] names = new String[ids.length];
        int checked = 0;
        for (int i = 0; i < ids.length; i++) {
            ids[i] = keep.get(i).intValue();
            names[i] = ids[i] == ACT_EDIT ? getString(R.string.tp_action_edit)
                    : ids[i] == ACT_DELETE ? getString(R.string.tp_action_delete)
                    : getString(R.string.tp_action_add);
            if (ids[i] == action) checked = i;
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.tp_action)
                .setSingleChoiceItems(names, checked, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        action = ids[which];
                        d.dismiss();
                        refresh();
                        // تعديل and إضافة open their box at once; حذف still asks first.
                        if (action == ACT_ADD) { showAddDialog(); return; }
                        if (action == ACT_EDIT) {
                            pickFirstIfNone();
                            if (picked != null) showEditDialog();
                        }
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    /** تعديل needs one transponder: with none chosen, the first of this satellite is taken. */
    private void pickFirstIfNone() {
        if (picked != null) return;
        List<Transponder> list = store.transpondersOf(satId);
        if (list.isEmpty()) { announce(getString(R.string.tp_none)); return; }
        picked = list.get(0);
        refresh();
        announce(label(picked));
    }

    private void runAction() {
        if (!canAnyTp()) { announce(getString(R.string.act_unavailable)); return; }
        if (action == ACT_ADD && !canAddTp()) { announce(getString(R.string.act_unavailable)); return; }
        if (action == ACT_EDIT && !canEditTp()) { announce(getString(R.string.act_unavailable)); return; }
        if (action == ACT_DELETE && !canDeleteTp()) { announce(getString(R.string.act_unavailable)); return; }
        if (action == ACT_ADD) { showAddDialog(); return; }
        if (picked == null) { announce(getString(R.string.tp_none)); return; }
        if (action == ACT_DELETE) { confirmDelete(); return; }
        showEditDialog();
    }

    private EditText numberBox(String hint, int value) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setSingleLine(true);
        e.setInputType(InputType.TYPE_CLASS_NUMBER);
        if (value > 0) e.setText(String.valueOf(value));
        return e;
    }

    private LinearLayout box(EditText first, EditText second) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        box.setPadding(pad, pad, pad, pad);
        box.addView(first);
        box.addView(second);
        return box;
    }

    /** Horizontal or vertical, with the numbers the file keeps: 0 is horizontal, 1 is vertical. */
    private RadioGroup polarityGroup(int checked, int[] verticalId) {
        RadioGroup group = new RadioGroup(this);
        RadioButton horizontal = new RadioButton(this);
        horizontal.setId(View.generateViewId());
        horizontal.setText(R.string.tp_pol_h);
        RadioButton vertical = new RadioButton(this);
        vertical.setId(View.generateViewId());
        vertical.setText(R.string.tp_pol_v);
        group.addView(horizontal);
        group.addView(vertical);
        group.check(checked == 1 ? vertical.getId() : horizontal.getId());
        verticalId[0] = vertical.getId();
        return group;
    }

    private void showEditDialog() {
        final Transponder t = picked;
        final EditText freq = numberBox(getString(R.string.tp_freq_hint), t.freq);
        final EditText sr = numberBox(getString(R.string.tp_sr_hint), t.symbolRate);
        final int[] verticalId = new int[1];
        final RadioGroup pol = polarityGroup(t.polar, verticalId);
        LinearLayout box = box(freq, sr);
        box.addView(pol);
        AlertDialog editDlg = AskInput.show(new AlertDialog.Builder(this)
                .setTitle(R.string.tp_edit_title)
                .setView(box)
                .setPositiveButton(R.string.ok, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        int f = Fmt.parse(freq.getText().toString());
                        int s = Fmt.parse(sr.getText().toString());
                        int polar = pol.getCheckedRadioButtonId() == verticalId[0] ? 1 : 0;
                        if (f <= 0 || s <= 0) { announce(getString(R.string.tp_bad)); return; }
                        if (!store.editTransponder(t, f, s, polar)) {
                            announce(getString(R.string.tp_edit_same));
                            return;
                        }
                        SatSession.changed = true;
                        refresh();
                        announce(getString(R.string.tp_edit_done, Fmt.n(f), Fmt.n(s)));
                    }
                })
                .setNegativeButton(R.string.cancel, null), freq);
    }

    private void confirmDelete() {
        final Transponder t = picked;
        int n = store.channelsOfTp(t.id);
        String message = n > 0
                ? getString(R.string.tp_delete_message, Fmt.n(t.freq), Fmt.n(n))
                : getString(R.string.tp_delete_message_empty, Fmt.n(t.freq));
        new AlertDialog.Builder(this)
                .setTitle(R.string.tp_delete_title)
                .setMessage(message)
                .setPositiveButton(R.string.yes, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) { doDelete(t); }
                })
                .setNegativeButton(R.string.no, null)
                .show();
    }

    private void doDelete(Transponder t) {
        int removed = store.deleteTransponder(t);
        picked = null;
        SatSession.changed = true;
        refresh();
        announce(removed > 0
                ? getString(R.string.tp_delete_done_count, Fmt.n(removed))
                : getString(R.string.tp_delete_done));
    }

    private void showAddDialog() {
        final EditText freq = numberBox(getString(R.string.tp_freq_hint), 0);
        final EditText sr = numberBox(getString(R.string.tp_sr_hint), 0);
        LinearLayout box = box(freq, sr);
        final RadioGroup group = new RadioGroup(this);
        RadioButton horizontal = new RadioButton(this);
        horizontal.setId(View.generateViewId());
        horizontal.setText(R.string.tp_pol_h);
        final RadioButton vertical = new RadioButton(this);
        vertical.setId(View.generateViewId());
        vertical.setText(R.string.tp_pol_v);
        group.addView(horizontal);
        group.addView(vertical);
        group.check(horizontal.getId());
        box.addView(group);
        AlertDialog addDlg = AskInput.show(new AlertDialog.Builder(this)
                .setTitle(R.string.tp_add_title)
                .setView(box)
                .setPositiveButton(R.string.ok, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        int f = Fmt.parse(freq.getText().toString());
                        int s = Fmt.parse(sr.getText().toString());
                        int polar = group.getCheckedRadioButtonId() == vertical.getId() ? 1 : 0;
                        if (f <= 0 || s <= 0) { announce(getString(R.string.tp_bad)); return; }
                        if (store.hasTransponder(satId, f, polar)) {
                            announce(getString(R.string.tp_add_dup));
                            return;
                        }
                        Transponder t = store.addTransponder(db, satId, f, s, polar);
                        if (t == null) { announce(getString(R.string.tp_bad)); return; }
                        picked = t;
                        SatSession.changed = true;
                        refresh();
                        announce(getString(R.string.tp_add_done, Fmt.n(f), Fmt.n(s)));
                    }
                })
                .setNegativeButton(R.string.cancel, null), freq);
    }
}
