package com.programstec.channeleditor;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;

import com.programstec.channeleditor.core.ChannelStore;
import com.programstec.channeleditor.core.Fmt;
import com.programstec.channeleditor.core.MoveResult;
import com.programstec.channeleditor.core.SatPos;
import com.programstec.channeleditor.core.Satellite;
import com.programstec.channeleditor.core.Transponder;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Everything the file keeps above the channels: its satellites and their transponders.
 * One element dropdown, one list, one action dropdown and one button, so every action
 * for the picked element sits in a single place. Nothing is written here; the changes
 * wait for the save on the file.
 *
 * On the satellite list a tap ticks a satellite and a second tap unticks it, so several
 * can be ticked at once, and a long press opens the number box for that one satellite.
 */
public class SatManageActivity extends Activity {

    private static final int ELEM_SAT = 0;
    private static final int ELEM_TP = 1;

    private static final int SAT_MOVE = 4;
    private static final int SAT_UP = 0;
    private static final int SAT_DOWN = 1;
    private static final int SAT_RENAME = 2;
    private static final int SAT_DELETE = 3;

    private static final int TP_EDIT = 0;
    private static final int TP_DELETE = 1;

    private final List<Satellite> sats = new ArrayList<Satellite>();
    private final List<Transponder> tps = new ArrayList<Transponder>();
    /** The satellites he has ticked, in the order the list keeps them. */
    private final Set<Integer> selSats = new LinkedHashSet<Integer>();
    private ChannelStore store;
    private ListView list;
    private Button btnElement;
    private Button btnAction;
    private TextView status;
    private int element = ELEM_SAT;
    private int satAction = SAT_UP;
    private int tpAction = TP_EDIT;
    /** The satellite he touched last, which is the one تسمية and حذف act on. */
    private int lastTouched = -1;
    private String shownLang;
    private int selectedTp = -1;

    @Override
    protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(LocaleHelper.wrap(base));
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (Sections.staleLanguage(this, shownLang)) recreate();
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Fmt.setArabicDigits(Prefs.arabicDigits(this));
        setContentView(R.layout.activity_sat_manage);
        Titles.set(this, R.string.sat_manage);
        store = SatSession.store;
        if (store == null) { finish(); return; }
        Sections.wireBack(this);
        Sections.wire(this, Sections.SEC_SAT);
        shownLang = LocaleHelper.getLang(this);
        // Start on an element the file can actually change.
        if (!canSat() && canTp()) element = ELEM_TP;

        list = (ListView) findViewById(R.id.list);
        btnElement = (Button) findViewById(R.id.btnElement);
        btnAction = (Button) findViewById(R.id.btnAction);
        status = (TextView) findViewById(R.id.status);

        btnElement.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { chooseElement(); }
        });
        btnAction.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { chooseAction(); }
        });
        findViewById(R.id.btnRun).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { run(); }
        });
        findViewById(R.id.btnGroupMove).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { askGroupNumber(); }
        });
        list.setAdapter(adapter);
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            public void onItemClick(AdapterView<?> p, View v, int i, long id) {
                if (element == ELEM_SAT) {
                    if (i < 0 || i >= sats.size()) return;
                    Satellite s = sats.get(i);
                    lastTouched = s.id;
                    if (selSats.remove(Integer.valueOf(s.id))) {
                        announce(getString(R.string.sat_sel_off, s.name) + ". " + countLine());
                    } else {
                        selSats.add(Integer.valueOf(s.id));
                        announce(rowText(i) + ". " + countLine());
                    }
                } else {
                    if (i < 0 || i >= tps.size()) return;
                    selectedTp = tps.get(i).id;
                    announce(rowText(i));
                }
                adapter.notifyDataSetChanged();
            }
        });
        // A long press is the quick way to move one satellite: the number box opens at once.
        list.setOnItemLongClickListener(new AdapterView.OnItemLongClickListener() {
            public boolean onItemLongClick(AdapterView<?> p, View v, int i, long id) {
                if (element != ELEM_SAT) return false;
                if (!store.canEditSatellites(SatSession.db)) return false;
                if (i < 0 || i >= sats.size()) return true;
                Satellite s = sats.get(i);
                lastTouched = s.id;
                askNumber(s);
                return true;
            }
        });
        updateButtons();
        reload();
        adapter.notifyDataSetChanged();
    }

    // ---------------------------------------------------------------- element

    private void chooseElement() {
        final int[] ids = new int[]{ELEM_SAT, ELEM_TP};
        String[] all = {getString(R.string.sat_element_sat), getString(R.string.sat_element_tp)};
        int n = 0;
        for (int id : ids) if (hasAnyAction(id)) n++;
        if (n < 2) return;   // one element only: nothing to choose between
        String[] names = new String[n];
        int at = 0;
        for (int i = 0; i < ids.length; i++) if (hasAnyAction(ids[i])) names[at++] = all[i];
        int checked = 0;
        for (int i = 0; i < names.length; i++) if (names[i].equals(elementName())) checked = i;
        new AlertDialog.Builder(this)
                .setTitle(R.string.sat_element)
                .setSingleChoiceItems(names, checked, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        int chosen = -1;
                        int at2 = 0;
                        for (int i = 0; i < ids.length; i++) {
                            if (!hasAnyAction(ids[i])) continue;
                            if (at2 == which) { chosen = ids[i]; break; }
                            at2++;
                        }
                        if (chosen < 0) { d.dismiss(); return; }
                        element = chosen;
                        d.dismiss();
                        reload();
                        updateButtons();
                        announce(elementName());
                        list.requestFocus();
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    /** True when the open file can change anything of this element. */
    private boolean hasAnyAction(int elem) {
        return elem == ELEM_SAT ? (canSat() || canSatDelete()) : (canTpEdit() || canTpDelete());
    }

    private boolean canSat() { return store != null && store.canEditSatellites(SatSession.db); }
    private boolean canSatDelete() { return store != null && store.canDeleteSatellites(SatSession.db); }
    private boolean canTp() { return canTpEdit() || canTpDelete(); }
    private boolean canTpEdit() { return store != null && store.canEditTransponders(SatSession.db); }
    private boolean canTpDelete() { return store != null && store.canDeleteTransponders(SatSession.db); }

    private String elementName() {
        return element == ELEM_TP ? getString(R.string.sat_element_tp)
                : getString(R.string.sat_element_sat);
    }

    private void updateButtons() {
        boolean any = hasAnyAction(element);
        int vis = any ? View.VISIBLE : View.GONE;
        btnElement.setVisibility(hasAnyAction(ELEM_SAT) && hasAnyAction(ELEM_TP) ? View.VISIBLE : View.GONE);
        btnElement.setText(getString(R.string.sat_element_now, elementName()));
        btnAction.setText(getString(R.string.chan_action_now, actionName()));
        btnAction.setVisibility(vis);
        findViewById(R.id.btnRun).setVisibility(vis);
        btnAction.setEnabled(true);
        findViewById(R.id.btnRun).setEnabled(true);
        // The group move belongs to the satellite list only, and only when the file keeps order.
        findViewById(R.id.btnGroupMove).setVisibility(canSat() && element == ELEM_SAT ? View.VISIBLE : View.GONE);
        // With nothing to do here, the line telling him which button to press goes too.
        findViewById(R.id.hint).setVisibility(
                hasAnyAction(ELEM_SAT) || hasAnyAction(ELEM_TP) ? View.VISIBLE : View.GONE);
        boolean anyHere = hasAnyAction(ELEM_SAT) || hasAnyAction(ELEM_TP);
        // The list box only sits there when there is something to do with it.
        findViewById(R.id.list).setVisibility(anyHere ? View.VISIBLE : View.GONE);
        if (!anyHere) {
            // A file that keeps satellites or transponders but cannot change them says which.
            if (!store.satellites().isEmpty()) status.setText(R.string.sat_no_order);
            else if (!store.transponders().isEmpty()) status.setText(R.string.sat_tp_no_edit);
            else status.setText(R.string.sat_nothing_here);
        } else if (!any) {
            status.setText(element == ELEM_SAT ? R.string.sat_no_order : R.string.sat_tp_no_edit);
        }
    }

    // ----------------------------------------------------------------- action

    private String actionName() {
        if (element == ELEM_TP) {
            return tpAction == TP_DELETE ? getString(R.string.sat_tp_act_delete)
                    : getString(R.string.sat_tp_act_edit);
        }
        switch (satAction) {
            case SAT_MOVE: return getString(R.string.sat_act_move);
            case SAT_DOWN: return getString(R.string.sat_act_down);
            case SAT_RENAME: return getString(R.string.sat_act_rename);
            case SAT_DELETE: return getString(R.string.sat_act_delete);
            default: return getString(R.string.sat_act_up);
        }
    }

    private void chooseAction() {
        final int[] ids;
        String[] names;
        int checked = 0;
        if (element == ELEM_TP) {
            java.util.List<Integer> keep = new java.util.ArrayList<Integer>();
            if (canTpEdit()) keep.add(Integer.valueOf(TP_EDIT));
            if (canTpDelete()) keep.add(Integer.valueOf(TP_DELETE));
            ids = new int[keep.size()];
            for (int i = 0; i < ids.length; i++) ids[i] = keep.get(i).intValue();
            names = new String[ids.length];
            for (int i = 0; i < ids.length; i++) {
                names[i] = ids[i] == TP_DELETE ? getString(R.string.sat_tp_act_delete)
                        : getString(R.string.sat_tp_act_edit);
            }
            checked = 0;
            for (int i = 0; i < ids.length; i++) if (ids[i] == tpAction) checked = i;
        } else {
            java.util.List<Integer> keep = new java.util.ArrayList<Integer>();
            if (canSat()) {
                keep.add(Integer.valueOf(SAT_MOVE));
                keep.add(Integer.valueOf(SAT_UP));
                keep.add(Integer.valueOf(SAT_DOWN));
                keep.add(Integer.valueOf(SAT_RENAME));
            }
            if (canSatDelete()) keep.add(Integer.valueOf(SAT_DELETE));
            ids = new int[keep.size()];
            for (int i = 0; i < ids.length; i++) ids[i] = keep.get(i).intValue();
            names = new String[ids.length];
            for (int i = 0; i < ids.length; i++) {
                names[i] = satActionName(ids[i]);
                if (ids[i] == satAction) checked = i;
            }
        }
        final int[] finalIds = ids;
        final boolean tp = element == ELEM_TP;
        new AlertDialog.Builder(this)
                .setTitle(R.string.sat_action)
                .setSingleChoiceItems(names, checked, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        if (tp) tpAction = finalIds[which]; else satAction = finalIds[which];
                        d.dismiss();
                        updateButtons();
                        announce(actionName());
                        // تعديل opens its box at once; حذف still asks first.
                        if (tp && tpAction == TP_EDIT) openTpEditNow();
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private String satActionName(int id) {
        switch (id) {
            case SAT_MOVE: return getString(R.string.sat_act_move);
            case SAT_DOWN: return getString(R.string.sat_act_down);
            case SAT_RENAME: return getString(R.string.sat_act_rename);
            case SAT_DELETE: return getString(R.string.sat_act_delete);
            default: return getString(R.string.sat_act_up);
        }
    }

    // ------------------------------------------------------------------- data

    private void reload() {
        sats.clear();
        sats.addAll(store.satellitesInOrder());
        tps.clear();
        if (element == ELEM_TP) tps.addAll(store.transponders());
        if (element == ELEM_SAT) {
            Set<Integer> alive = new LinkedHashSet<Integer>();
            for (Satellite s : sats) {
                if (selSats.contains(Integer.valueOf(s.id))) alive.add(Integer.valueOf(s.id));
            }
            selSats.clear();
            selSats.addAll(alive);
            if (satelliteById(lastTouched) == null) lastTouched = -1;
        } else {
            if (selectedTp < 0 && !tps.isEmpty()) selectedTp = tps.get(0).id;
        }
        adapter.notifyDataSetChanged();
    }

    private Satellite satelliteById(int id) {
        for (Satellite s : sats) if (s.id == id) return s;
        return null;
    }

    /** The ticked satellites, in the order the list keeps them. */
    private List<Satellite> selectedSatellites() {
        List<Satellite> out = new ArrayList<Satellite>();
        for (Satellite s : sats) {
            if (selSats.contains(Integer.valueOf(s.id))) out.add(s);
        }
        return out;
    }

    /** One satellite for تسمية and حذف: the one he touched last, or the only ticked one. */
    private Satellite singleTarget() {
        Satellite s = satelliteById(lastTouched);
        if (s == null && selSats.size() == 1) {
            s = satelliteById(selSats.iterator().next().intValue());
        }
        if (s == null) { say(R.string.sat_pick_first); return null; }
        return s;
    }

    private Transponder selectedTransponder() {
        for (Transponder t : tps) if (t.id == selectedTp) return t;
        return null;
    }

    private String countLine() {
        return getString(R.string.sat_sel_count, Fmt.n(selSats.size()));
    }

    private void run() {
        if (!hasAnyAction(element)) { say(R.string.act_unavailable); return; }
        if (element == ELEM_TP) {
            Transponder t = selectedTransponder();
            if (t == null) { say(R.string.sat_pick_tp_first); return; }
            if (tpAction == TP_DELETE) askDeleteTp(t); else askEditTp(t);
            return;
        }
        switch (satAction) {
            case SAT_MOVE: {
                Satellite s = singleTarget();
                if (s != null) askNumber(s);
                break;
            }
            case SAT_UP: moveGroup(-1); break;
            case SAT_DOWN: moveGroup(1); break;
            case SAT_RENAME: {
                Satellite s = singleTarget();
                if (s != null) askName(s);
                break;
            }
            default: {
                Satellite s = singleTarget();
                if (s != null) askDelete(s);
                break;
            }
        }
    }

    // -------------------------------------------------------------- satellites

    /** One place up or down for every ticked satellite, the group keeping its order. */
    private void moveGroup(int step) {
        List<Satellite> group = selectedSatellites();
        if (group.isEmpty()) { say(R.string.sat_pick_first); return; }
        int first = store.satellitePlace(group.get(0).id);
        int last = store.satellitePlace(group.get(group.size() - 1).id);
        if (first < 1 || last < 1) { say(R.string.sat_pick_first); return; }
        if (step < 0 && first <= 1) {
            announce(getString(R.string.sat_top, group.get(0).name));
            return;
        }
        if (step > 0 && last >= sats.size()) {
            announce(getString(R.string.sat_bottom, group.get(0).name));
            return;
        }
        MoveResult r = store.moveSatellites(group, first + step);
        if (r.status == MoveResult.OK) {
            SatSession.changed = true;
            reload();
            adapter.notifyDataSetChanged();
            announce(movedLine(group.size(), r.position));
        } else if (r.status == MoveResult.NO_CHANGE) {
            announce(getString(R.string.sat_same));
        } else {
            say(R.string.sat_pick_first);
        }
    }

    /** The number box for one satellite, opened by a long press on it. */
    private void askNumber(final Satellite s) {
        final EditText input = new EditText(this);
        input.setHint(R.string.sat_num_hint);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setSingleLine(true);
        AskInput.show(new AlertDialog.Builder(this)
                .setTitle(R.string.sat_num_title)
                .setMessage(getString(R.string.sat_num_ask, Fmt.n(sats.size())))
                .setView(input)
                .setPositiveButton(R.string.ok, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        int place = Fmt.parse(input.getText().toString());
                        if (place < 1 || place > sats.size()) {
                            announce(getString(R.string.sat_num_bad, Fmt.n(sats.size())));
                            return;
                        }
                        MoveResult r = store.moveSatellite(s, place);
                        if (r.status == MoveResult.OK) {
                            SatSession.changed = true;
                            reload();
                            adapter.notifyDataSetChanged();
                            announce(getString(R.string.sat_one_moved, Fmt.n(place)));
                        } else {
                            announce(getString(R.string.sat_same));
                        }
                    }
                })
                .setNegativeButton(R.string.cancel, null), input);
    }

    /** The number box for the ticked satellites: the first of them lands at the typed place. */
    private void askGroupNumber() {
        final List<Satellite> group = selectedSatellites();
        if (group.isEmpty()) { say(R.string.sat_pick_first); return; }
        final EditText input = new EditText(this);
        input.setHint(R.string.sat_num_hint);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setSingleLine(true);
        AskInput.show(new AlertDialog.Builder(this)
                .setTitle(R.string.sat_group_move)
                .setMessage(getString(R.string.sat_group_ask, Fmt.n(group.size())))
                .setView(input)
                .setPositiveButton(R.string.ok, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        int place = Fmt.parse(input.getText().toString());
                        if (place < 1 || place > sats.size()) {
                            announce(getString(R.string.sat_num_bad, Fmt.n(sats.size())));
                            return;
                        }
                        MoveResult r = store.moveSatellites(group, place);
                        if (r.status == MoveResult.OK) {
                            SatSession.changed = true;
                            reload();
                            adapter.notifyDataSetChanged();
                            announce(getString(R.string.sat_group_moved, Fmt.n(r.position)));
                        } else {
                            announce(getString(R.string.sat_same));
                        }
                    }
                })
                .setNegativeButton(R.string.cancel, null), input);
    }

    private String movedLine(int count, int place) {
        if (count == 1) return getString(R.string.sat_one_moved, Fmt.n(place));
        return getString(R.string.sat_group_moved, Fmt.n(place));
    }

    private void askName(final Satellite s) {
        final EditText input = new EditText(this);
        input.setText(s.name);
        input.setHint(R.string.sat_rename_hint);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setSingleLine(true);
        AskInput.show(new AlertDialog.Builder(this)
                .setTitle(R.string.sat_rename_title)
                .setView(input)
                .setPositiveButton(R.string.ok, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        String name = input.getText().toString().trim();
                        if (name.isEmpty()) { announce(getString(R.string.rename_empty)); return; }
                        if (!store.renameSatellite(s, name)) {
                            announce(getString(R.string.sat_same));
                            return;
                        }
                        SatSession.changed = true;
                        reload();
                        lastTouched = s.id;
                        adapter.notifyDataSetChanged();
                        announce(getString(R.string.sat_rename_done, name));
                    }
                })
                .setNegativeButton(R.string.cancel, null), input);
    }

    private void askDelete(final Satellite s) {
        new AlertDialog.Builder(this)
                .setTitle(R.string.sat_del_title)
                .setMessage(getString(R.string.sat_del_ask, s.name))
                .setPositiveButton(R.string.btn_delete, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        store.deleteSatellite(s);
                        SatSession.changed = true;
                        selSats.remove(Integer.valueOf(s.id));
                        lastTouched = -1;
                        selectedTp = -1;
                        reload();
                        adapter.notifyDataSetChanged();
                        announce(getString(R.string.sat_del_done, s.name));
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    // ------------------------------------------------------------ transponders

    private void askEditTp(final Transponder t) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        box.setPadding(pad, pad / 2, pad, pad / 2);
        final EditText freq = new EditText(this);
        freq.setHint(R.string.sat_tp_freq_hint);
        freq.setInputType(InputType.TYPE_CLASS_NUMBER);
        freq.setSingleLine(true);
        freq.setText(String.valueOf(t.freq));
        final EditText sr = new EditText(this);
        sr.setHint(R.string.sat_tp_sr_hint);
        sr.setInputType(InputType.TYPE_CLASS_NUMBER);
        sr.setSingleLine(true);
        sr.setText(String.valueOf(t.symbolRate));
        final int[] verticalId = new int[1];
        final RadioGroup pol = polarityGroup(t.polar, verticalId);
        box.addView(freq);
        box.addView(sr);
        box.addView(pol);
        AskInput.show(new AlertDialog.Builder(this)
                .setTitle(R.string.sat_tp_edit_title)
                .setMessage(R.string.sat_tp_edit_ask)
                .setView(box)
                .setPositiveButton(R.string.ok, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        int f = Fmt.parse(freq.getText().toString());
                        int s = Fmt.parse(sr.getText().toString());
                        int polar = pol.getCheckedRadioButtonId() == verticalId[0] ? 1 : 0;
                        if (f <= 0 || s <= 0) { announce(getString(R.string.sat_tp_bad)); return; }
                        if (!store.editTransponder(t, f, s, polar)) {
                            announce(getString(R.string.sat_same));
                            return;
                        }
                        SatSession.changed = true;
                        reload();
                        selectedTp = t.id;
                        adapter.notifyDataSetChanged();
                        announce(getString(R.string.sat_tp_edit_done, t.label()));
                    }
                })
                .setNegativeButton(R.string.cancel, null), freq, sr);
    }

    /** تعديل opens its box at once: the transponder he touched, or the first one when none. */
    private void openTpEditNow() {
        Transponder t = selectedTransponder();
        if (t == null && !tps.isEmpty()) {
            selectedTp = tps.get(0).id;
            t = tps.get(0);
        }
        if (t == null) { say(R.string.sat_pick_tp_first); return; }
        askEditTp(t);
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

    private void askDeleteTp(final Transponder t) {
        new AlertDialog.Builder(this)
                .setTitle(R.string.sat_tp_del_title)
                .setMessage(getString(R.string.sat_tp_del_ask, t.label()))
                .setPositiveButton(R.string.btn_delete, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        store.deleteTransponder(t);
                        SatSession.changed = true;
                        selectedTp = -1;
                        reload();
                        adapter.notifyDataSetChanged();
                        announce(getString(R.string.sat_tp_del_done, t.label()));
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    // ------------------------------------------------------------------- rows

    private void say(int res) {
        announce(getString(res));
    }

    /** The message goes to the status line and to the screen reader in one voice. */
    private void announce(final String text) {
        if (text == null || text.length() == 0) return;
        status.setText(text);
        status.postDelayed(new Runnable() {
            public void run() { status.announceForAccessibility(text); }
        }, 250);
    }

    private String satRow(int index, Satellite s) {
        String pos = s.hasPosition() ? SatPos.arabic(s.posTenths) : "";
        if (pos.length() == 0) {
            return getString(R.string.sat_row_plain, s.name, Fmt.n(index + 1));
        }
        return getString(R.string.sat_row_pos, s.name, pos, Fmt.n(index + 1));
    }

    private String tpRow(Transponder t) {
        Satellite s = store.satellite(t.satId);
        String name = s == null ? "" : s.name;
        return name + "، " + Fmt.n(t.freq) + " / " + Fmt.n(t.symbolRate);
    }

    private String rowText(int index) {
        if (element == ELEM_TP) return tpRow(tps.get(index));
        return satRow(index, sats.get(index));
    }

    private final BaseAdapter adapter = new BaseAdapter() {
        public int getCount() { return element == ELEM_TP ? tps.size() : sats.size(); }

        public Object getItem(int i) {
            return element == ELEM_TP ? tps.get(i) : sats.get(i);
        }

        public long getItemId(int i) {
            return element == ELEM_TP ? tps.get(i).id : sats.get(i).id;
        }

        public View getView(int i, View reuse, ViewGroup parent) {
            TextView row = (TextView) (reuse != null ? reuse
                    : getLayoutInflater().inflate(R.layout.row_sat, parent, false));
            boolean sel = element == ELEM_TP
                    ? tps.get(i).id == selectedTp
                    : selSats.contains(Integer.valueOf(sats.get(i).id));
            row.setText(rowText(i));
            row.setSelected(sel);
            row.setBackgroundColor(sel ? 0xFF2C3B4E : 0x00000000);
            return row;
        }
    };
}
