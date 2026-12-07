package com.programstec.channeleditor.core;

import com.programstec.channeleditor.core.tp.MergePlan;
import com.programstec.channeleditor.core.tp.TpList;
import com.programstec.channeleditor.core.tp.TpMerge;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The channel list of one file, held in memory and written back through ChannelDb.
 * Positions (svc_idx) are 0-based inside each type; the app shows them 1-based.
 */
public class ChannelStore {
    public static final int TV = 0;
    public static final int RADIO = 1;
    public static final int MAX_NAME_BYTES = DvbText.MAX_NAME_BYTES;

    /** How much room the open file gives a name; the screen sets it from the file kind. */
    public NameField nameField = NameField.icon();

    private final List<Channel> tv = new ArrayList<Channel>();
    private final List<Channel> radio = new ArrayList<Channel>();
    private final Map<Long, Channel> byId = new LinkedHashMap<Long, Channel>();
    private final List<Satellite> satellites = new ArrayList<Satellite>();
    private final List<Transponder> transponders = new ArrayList<Transponder>();
    private final Map<Integer, Transponder> tpById = new HashMap<Integer, Transponder>();
    private final List<String> favoriteNames = new ArrayList<String>();
    private final Set<Long> deleted = new LinkedHashSet<Long>();
    private final Set<Integer> satRenamed = new LinkedHashSet<Integer>();
    private final Set<Integer> satDeleted = new LinkedHashSet<Integer>();
    private final Map<Integer, int[]> tpEdits = new LinkedHashMap<Integer, int[]>();
    private final Set<Integer> tpDeleted = new LinkedHashSet<Integer>();
    private boolean satOrderDirty;
    private boolean dirty;

    /**
     * The rows the screen shows, and the number each one carries. The number follows the filter:
     * a filtered view counts its own rows from one, and restarts at every satellite in it. With no
     * filter the view is the whole list, so the numbers are the file's own. Nothing here is
     * written to the file.
     */
    private List<Channel> numberingView;
    private final Map<Long, Integer> rowNumber = new HashMap<Long, Integer>();

    public void load(ChannelDb db) {
        satellites.clear();
        satellites.addAll(db.loadSatellites());
        transponders.clear();
        transponders.addAll(db.loadTransponders());
        tpById.clear();
        for (Transponder t : transponders) tpById.put(t.id, t);
        favoriteNames.clear();
        favoriteNames.addAll(db.loadFavoriteNames());

        List<Channel> all = db.loadChannels();
        tv.clear();
        radio.clear();
        byId.clear();
        for (Channel c : all) {
            Transponder t = tpById.get(c.tpId);
            c.satId = (t == null) ? -1 : t.satId;
            byId.put(c.id, c);
            if (c.type == RADIO) radio.add(c); else tv.add(c);
        }
        sortByIdx(tv);
        sortByIdx(radio);
        deleted.clear();
        dirty = false;
    }

    private static void sortByIdx(List<Channel> list) {
        Collections.sort(list, new java.util.Comparator<Channel>() {
            public int compare(Channel a, Channel b) {
                if (a.idx != b.idx) return a.idx < b.idx ? -1 : 1;
                return a.id < b.id ? -1 : (a.id == b.id ? 0 : 1);
            }
        });
    }

    public List<Channel> all(int type) { return type == RADIO ? radio : tv; }

    /**
     * Numbers the rows the screen shows. restartPerSatellite is set while a filter is on, so every
     * satellite in the view counts from one; with no filter the whole list counts as one run, which
     * is the file's own numbering. Called on every view change; the file is never touched.
     *
     * A view holding several satellites restarts at each one, so it needs no separate rule for that
     * case. The app shows one satellite or every one today, and every one is only reached without a
     * filter, so the restarting multi-satellite view is not reachable yet: a missing filter, not a
     * fault here.
     */
    public void setRowNumbers(List<Channel> view, boolean restartPerSatellite) {
        rowNumber.clear();
        numberingView = view;
        if (view == null) return;
        int n = 0;
        int lastSat = Integer.MIN_VALUE;
        for (Channel c : view) {
            if (restartPerSatellite && c.satId != lastSat) { n = 0; lastSat = c.satId; }
            n++;
            rowNumber.put(Long.valueOf(c.id), Integer.valueOf(n));
        }
    }

    /**
     * The number printed against a channel: its row in the view he is looking at, or, for a
     * channel the view does not hold, its place in the file.
     */
    public int displayNumber(Channel c) {
        Integer n = rowNumber.get(Long.valueOf(c.id));
        return n == null ? c.idx + 1 : n.intValue();
    }

    /** The number the row at that place in one type's list carries; for the move messages. */
    public int displayNumberAt(int type, int place) {
        List<Channel> list = all(type);
        if (place < 1 || place > list.size()) return place;
        return displayNumber(list.get(place - 1));
    }
    public List<Satellite> satellites() { return satellites; }
    public List<Transponder> transponders() { return transponders; }
    public List<String> favoriteNames() { return favoriteNames; }
    public int size() { return tv.size() + radio.size(); }
    public boolean isDirty() { return dirty; }
    public int count(int type) { return all(type).size(); }

    public Satellite satellite(int id) {
        for (Satellite s : satellites) if (s.id == id) return s;
        return null;
    }

    // ------------------------------------------------------------- satellites

    /** True when this file can write a satellite order and a satellite name back. */
    public boolean canEditSatellites(ChannelDb db) { return db != null && db.canEditSatellites(); }

    /** True when this file can drop a satellite with its transponders and channels. */
    public boolean canDeleteSatellites(ChannelDb db) { return db != null && db.canDeleteSatellites(); }

    /** The satellites in the order the file keeps them. */
    public List<Satellite> satellitesInOrder() {
        List<Satellite> out = new ArrayList<Satellite>(satellites);
        Collections.sort(out, new java.util.Comparator<Satellite>() {
            public int compare(Satellite a, Satellite b) {
                if (a.sortNum != b.sortNum) return a.sortNum < b.sortNum ? -1 : 1;
                return a.id < b.id ? -1 : (a.id == b.id ? 0 : 1);
            }
        });
        return out;
    }

    /** The place a satellite holds now, counting from 1. */
    public int satellitePlace(int satId) {
        List<Satellite> ordered = satellitesInOrder();
        for (int i = 0; i < ordered.size(); i++) if (ordered.get(i).id == satId) return i + 1;
        return -1;
    }

    /** Moves one satellite to a place, counting from 1, and renumbers the order. */
    public MoveResult moveSatellite(Satellite s, int place) {
        List<Satellite> ordered = satellitesInOrder();
        int from = -1;
        for (int i = 0; i < ordered.size(); i++) if (ordered.get(i).id == s.id) { from = i; break; }
        if (from < 0) return new MoveResult(MoveResult.NO_SELECTION);
        int to = place - 1;
        if (to < 0) to = 0;
        if (to > ordered.size() - 1) to = ordered.size() - 1;
        if (to == from) return new MoveResult(MoveResult.NO_CHANGE);
        ordered.remove(from);
        ordered.add(to, s);
        boolean changed = false;
        for (int i = 0; i < ordered.size(); i++) {
            Satellite x = ordered.get(i);
            if (x.sortNum != i) { x.sortNum = i; changed = true; }
        }
        if (!changed) return new MoveResult(MoveResult.NO_CHANGE);
        satOrderDirty = true;
        dirty = true;
        MoveResult r = new MoveResult(MoveResult.OK);
        r.count = 1;
        r.position = to + 1;
        return r;
    }

    /**
     * Moves several satellites at once so that the first of them lands at a place, counting
     * from 1, with the rest following it in the order they hold now. Every satellite is
     * renumbered afterwards, the same as a single move.
     */
    public MoveResult moveSatellites(List<Satellite> group, int place) {
        if (group == null || group.isEmpty()) return new MoveResult(MoveResult.NO_SELECTION);
        List<Satellite> ordered = satellitesInOrder();
        List<Satellite> picked = new ArrayList<Satellite>();
        for (Satellite s : ordered) {
            for (Satellite g : group) {
                if (g != null && g.id == s.id) { picked.add(s); break; }
            }
        }
        if (picked.isEmpty()) return new MoveResult(MoveResult.NO_SELECTION);
        int to = place - 1;
        ordered.removeAll(picked);
        if (to < 0) to = 0;
        if (to > ordered.size()) to = ordered.size();
        ordered.addAll(to, picked);
        boolean changed = false;
        for (int i = 0; i < ordered.size(); i++) {
            Satellite x = ordered.get(i);
            if (x.sortNum != i) { x.sortNum = i; changed = true; }
        }
        if (!changed) return new MoveResult(MoveResult.NO_CHANGE);
        satOrderDirty = true;
        dirty = true;
        MoveResult r = new MoveResult(MoveResult.OK);
        r.count = picked.size();
        r.position = to + 1;
        return r;
    }

    /** Renames one satellite; an empty name is refused. */
    public boolean renameSatellite(Satellite s, String name) {
        String n = name == null ? "" : name.trim();
        if (n.isEmpty()) return false;
        if (n.equals(s.name)) return false;
        s.name = n;
        satRenamed.add(Integer.valueOf(s.id));
        dirty = true;
        return true;
    }

    /** Drops a satellite with its transponders and its channels; returns how many channels went. */
    public int deleteSatellite(Satellite s) {
        List<Channel> tvGone = new ArrayList<Channel>();
        List<Channel> radioGone = new ArrayList<Channel>();
        for (Channel c : tv) if (c.satId == s.id) tvGone.add(c);
        for (Channel c : radio) if (c.satId == s.id) radioGone.add(c);
        int removed = 0;
        if (!tvGone.isEmpty()) removed += delete(tvGone);
        if (!radioGone.isEmpty()) removed += delete(radioGone);
        for (int i = transponders.size() - 1; i >= 0; i--) {
            Transponder t = transponders.get(i);
            if (t.satId == s.id) {
                tpById.remove(Integer.valueOf(t.id));
                transponders.remove(i);
            }
        }
        satellites.remove(s);
        satDeleted.add(Integer.valueOf(s.id));
        satOrderDirty = true;
        dirty = true;
        return removed;
    }

    /** True when this file can write a transponder's frequency and symbol rate back. */
    public boolean canEditTransponders(ChannelDb db) { return db != null && db.canEditTransponders(); }

    /** True when this file can drop a transponder with its channels. */
    public boolean canDeleteTransponders(ChannelDb db) {
        return db != null && db.canDeleteTransponders();
    }

    /** How many channels sit on one transponder. */
    public int channelsOfTp(int tpId) {
        int n = 0;
        for (Channel c : tv) if (c.tpId == tpId) n++;
        for (Channel c : radio) if (c.tpId == tpId) n++;
        return n;
    }

    /** The transponders of one satellite in the order the file keeps them. */
    public List<Transponder> transpondersOfSatellite(int satId) {
        List<Transponder> out = new ArrayList<Transponder>();
        for (Transponder t : transponders) if (t.satId == satId) out.add(t);
        return out;
    }

    /** Changes a transponder's frequency, symbol rate and polarity; its channels stay where they are. */
    public boolean editTransponder(Transponder t, int freq, int sr, int polar) {
        if (freq <= 0 || sr <= 0) return false;
        if (t.freq == freq && t.symbolRate == sr && t.polar == polar) return false;
        t.freq = freq;
        t.symbolRate = sr;
        t.polar = polar;
        tpEdits.put(Integer.valueOf(t.id), new int[]{freq, sr, polar});
        dirty = true;
        return true;
    }

    /** True when this satellite already holds a transponder on that frequency and polarity. */
    public boolean hasTransponder(int satId, int freq, int polar) {
        for (Transponder t : transponders) {
            if (t.satId == satId && t.freq == freq && t.polar == polar) return true;
        }
        return false;
    }

    /**
     * Adds one transponder to a satellite and returns it, or null when this file cannot hold one.
     * The row goes into the working copy of the file; nothing reaches his file until he saves.
     */
    public Transponder addTransponder(ChannelDb db, int satId, int freq, int sr, int polar) {
        if (db == null || !db.canAddTransponders()) return null;
        if (freq <= 0 || sr <= 0) return null;
        int id = db.addTransponder(satId, freq, sr, polar);
        if (id < 0) return null;
        Transponder t = new Transponder(id, satId, freq, sr, polar);
        transponders.add(t);
        tpById.put(Integer.valueOf(id), t);
        dirty = true;
        return t;
    }

    /** Drops a transponder with its channels; returns how many channels went. */
    public int deleteTransponder(Transponder t) {
        List<Channel> tvGone = new ArrayList<Channel>();
        List<Channel> radioGone = new ArrayList<Channel>();
        for (Channel c : tv) if (c.tpId == t.id) tvGone.add(c);
        for (Channel c : radio) if (c.tpId == t.id) radioGone.add(c);
        int removed = 0;
        if (!tvGone.isEmpty()) removed += delete(tvGone);
        if (!radioGone.isEmpty()) removed += delete(radioGone);
        transponders.remove(t);
        tpById.remove(Integer.valueOf(t.id));
        tpDeleted.add(Integer.valueOf(t.id));
        dirty = true;
        return removed;
    }

    public List<Transponder> transpondersOf(int satId) {
        List<Transponder> out = new ArrayList<Transponder>();
        for (Transponder t : transponders) if (t.satId == satId) out.add(t);
        return out;
    }

    public List<Channel> view(ViewMode m) {
        List<Channel> src = all(m.type());
        List<Channel> out = new ArrayList<Channel>();
        Broken broken = m.onlyBroken ? new Broken(this) : null;
        for (Channel c : src) {
            switch (m.mode) {
                case ViewMode.TV_FREE:
                case ViewMode.RADIO_FREE:
                    if (c.cas != 0) continue;
                    break;
                case ViewMode.TV_ENC:
                case ViewMode.RADIO_ENC:
                    if (c.cas != 1) continue;
                    break;
                case ViewMode.SAT_TV:
                case ViewMode.SAT_RADIO:
                    if (c.satId != m.satId) continue;
                    break;
                case ViewMode.TP_TV:
                case ViewMode.TP_RADIO:
                    if (c.tpId != m.tpId) continue;
                    break;
                default:
                    break;
            }
            if (m.satScope >= 0 && m.mode != ViewMode.TP_TV && m.mode != ViewMode.TP_RADIO
                    && c.satId != m.satScope) continue;
            if (m.onlyTest && !TestNames.isTest(c.name)) continue;
            if (broken != null && !broken.isBroken(c)) continue;
            out.add(c);
        }
        return out;
    }

    public List<Channel> selected(List<Channel> view) {
        List<Channel> out = new ArrayList<Channel>();
        for (Channel c : view) if (c.selected) out.add(c);
        return out;
    }

    public void clearSelection() {
        for (Channel c : tv) c.selected = false;
        for (Channel c : radio) c.selected = false;
    }

    /** Moves the selected channels to a typed position number or in front of a channel named in the input. */
    public MoveResult moveTo(List<Channel> selected, String input) {
        if (selected.isEmpty()) return new MoveResult(MoveResult.NO_SELECTION);
        int type = selected.get(0).type;
        List<Channel> list = all(type);
        int pos = Fmt.parse(input);
        if (pos >= 0) return moveToPosition(list, selected, placeForDisplayNumber(list, selected, pos));
        String needle = input == null ? "" : input.trim().toLowerCase();
        if (needle.isEmpty()) return new MoveResult(MoveResult.BAD_INPUT);
        Channel found = null;
        for (Channel c : list) {
            if (c.name != null && c.name.toLowerCase().contains(needle)) { found = c; break; }
        }
        if (found == null) return new MoveResult(MoveResult.NAME_NOT_FOUND);
        return moveBefore(list, selected, found);
    }

    /** Puts the group so that its first channel ends up at position pos (1-based). */
    public MoveResult moveToPosition(List<Channel> list, List<Channel> selected, int pos) {
        return doMove(list, selected, pos, null);
    }

    /** Puts the group directly in front of the given channel. */
    public MoveResult moveBefore(List<Channel> list, List<Channel> selected, Channel before) {
        return doMove(list, selected, -1, before);
    }

    private MoveResult doMove(List<Channel> list, List<Channel> selected, int pos, Channel before) {
        if (selected.isEmpty()) return new MoveResult(MoveResult.NO_SELECTION);
        Set<Long> selIds = new HashSet<Long>();
        for (Channel c : selected) selIds.add(c.id);

        List<Channel> reduced = new ArrayList<Channel>(list.size());
        for (Channel c : list) if (!selIds.contains(c.id)) reduced.add(c);

        int at;
        if (before != null) {
            if (selIds.contains(before.id)) return new MoveResult(MoveResult.NO_CHANGE);
            at = reduced.indexOf(before);
            if (at < 0) at = reduced.size();
        } else {
            at = pos - 1;
            if (at < 0) at = 0;
            if (at > reduced.size()) at = reduced.size();
        }

        List<Channel> result = new ArrayList<Channel>(list.size());
        result.addAll(reduced.subList(0, at));
        result.addAll(selected);
        result.addAll(reduced.subList(at, reduced.size()));

        boolean changed = false;
        for (int i = 0; i < result.size(); i++) {
            Channel c = result.get(i);
            if (c.idx != i) { c.idx = i; c.dirtyIdx = true; changed = true; }
        }
        if (changed) {
            list.clear();
            list.addAll(result);
            dirty = true;
        }
        MoveResult r = new MoveResult(changed ? MoveResult.OK : MoveResult.NO_CHANGE);
        r.count = selected.size();
        r.position = at + 1;
        return r;
    }

    /**
     * Commits the staged group: each channel goes back into its own type's list at
     * position pos (1-based), keeping the order he staged them in.
     */
    public MoveResult commitStaged(List<Channel> staged, int pos) {
        if (staged == null || staged.isEmpty()) return new MoveResult(MoveResult.NO_SELECTION);
        List<Channel> tvSel = new ArrayList<Channel>();
        List<Channel> radioSel = new ArrayList<Channel>();
        for (Channel c : staged) {
            if (c.type == RADIO) radioSel.add(c); else tvSel.add(c);
        }
        boolean any = false;
        int place = 0;
        if (!tvSel.isEmpty()) {
            MoveResult r = moveToPosition(tv, tvSel, placeForDisplayNumber(tv, tvSel, pos));
            any = any || r.status == MoveResult.OK;
            place = r.position;
        }
        if (!radioSel.isEmpty()) {
            MoveResult r = moveToPosition(radio, radioSel, placeForDisplayNumber(radio, radioSel, pos));
            any = any || r.status == MoveResult.OK;
            if (place == 0) place = r.position;
        }
        MoveResult out = new MoveResult(any ? MoveResult.OK : MoveResult.NO_CHANGE);
        out.count = staged.size();
        out.position = place;
        return out;
    }

    /**
     * The number printed on a row is the number the screen shows for it, so it keeps gaps
     * while channels are staged. A typed number therefore means the row he is reading: the
     * group goes in front of that row. With nothing staged this is the same number it always was.
     */
    public int placeForDisplayNumber(List<Channel> list, List<Channel> moving, int wanted) {
        Set<Long> movingIds = new HashSet<Long>();
        for (Channel c : moving) movingIds.add(c.id);
        // The row he read that number on: when a number is printed on more than one row, the
        // row he means is the one nearest the channel he is moving, never the first one carrying it.
        Channel target = null;
        if (numberingView != null) {
            int from = 0;
            for (int i = 0; i < numberingView.size(); i++) {
                if (movingIds.contains(numberingView.get(i).id)) { from = i; break; }
            }
            target = rowCarrying(numberingView, movingIds, wanted, from);
        }
        if (target != null) return nonMovingBefore(list, movingIds, target) + 1;
        // No row carries that number: the group goes in front of the first row of the view
        // above it, counted on the numbers the view itself prints.
        if (numberingView != null) {
            Channel above = null;
            for (Channel c : numberingView) {
                if (movingIds.contains(c.id)) continue;
                Integer n = rowNumber.get(Long.valueOf(c.id));
                if (n != null && n.intValue() > wanted) { above = c; break; }
            }
            return nonMovingBefore(list, movingIds, above) + 1;
        }
        int before = 0;
        for (Channel c : list) {
            if (movingIds.contains(c.id)) continue;
            if (displayNumber(c) < wanted) before++;
        }
        return before + 1;
    }

    /** The row of the view carrying that number nearest to from: forward first, then backward. */
    private Channel rowCarrying(List<Channel> view, Set<Long> skip, int wanted, int from) {
        for (int i = Math.max(from, 0); i < view.size(); i++) {
            Channel c = view.get(i);
            if (skip.contains(c.id)) continue;
            Integer n = rowNumber.get(Long.valueOf(c.id));
            if (n != null && n.intValue() == wanted) return c;
        }
        for (int i = Math.min(from, view.size()) - 1; i >= 0; i--) {
            Channel c = view.get(i);
            if (skip.contains(c.id)) continue;
            Integer n = rowNumber.get(Long.valueOf(c.id));
            if (n != null && n.intValue() == wanted) return c;
        }
        return null;
    }

    /** How many channels of the list sit before that row; the moving ones are left out. */
    private int nonMovingBefore(List<Channel> list, Set<Long> movingIds, Channel row) {
        int n = 0;
        for (Channel c : list) {
            if (row != null && c == row) break;
            if (!movingIds.contains(c.id)) n++;
        }
        return n;
    }

    /**
     * Commits the staged group directly in front of the first channel whose name
     * contains the typed text, which is what the move box has always promised.
     */
    public MoveResult commitStagedBefore(List<Channel> staged, String input) {
        if (staged == null || staged.isEmpty()) return new MoveResult(MoveResult.NO_SELECTION);
        String needle = input == null ? "" : input.trim().toLowerCase();
        if (needle.length() == 0) return new MoveResult(MoveResult.BAD_INPUT);
        List<Channel> tvSel = new ArrayList<Channel>();
        List<Channel> radioSel = new ArrayList<Channel>();
        for (Channel c : staged) {
            if (c.type == RADIO) radioSel.add(c); else tvSel.add(c);
        }
        if (!tvSel.isEmpty() && findByName(tv, needle, tvSel) == null) return new MoveResult(MoveResult.NAME_NOT_FOUND);
        if (!radioSel.isEmpty() && findByName(radio, needle, radioSel) == null) return new MoveResult(MoveResult.NAME_NOT_FOUND);
        boolean any = false;
        int position = 0;
        if (!tvSel.isEmpty()) {
            MoveResult r = moveBefore(tv, tvSel, findByName(tv, needle, tvSel));
            any = any || r.status == MoveResult.OK;
            position = r.position;
        }
        if (!radioSel.isEmpty()) {
            MoveResult r = moveBefore(radio, radioSel, findByName(radio, needle, radioSel));
            any = any || r.status == MoveResult.OK;
            if (position == 0) position = r.position;
        }
        MoveResult out = new MoveResult(any ? MoveResult.OK : MoveResult.NO_CHANGE);
        out.count = staged.size();
        out.position = position;
        return out;
    }

    /** The first channel in the list whose name holds the text, never one of the moving ones. */
    private Channel findByName(List<Channel> list, String needle, List<Channel> skip) {
        for (Channel c : list) {
            if (skip.contains(c)) continue;
            if (c.name != null && c.name.toLowerCase().contains(needle)) return c;
        }
        return null;
    }

    public int delete(List<Channel> selected) {
        if (selected.isEmpty()) return 0;
        int type = selected.get(0).type;
        List<Channel> list = all(type);
        Set<Long> ids = new HashSet<Long>();
        for (Channel c : selected) ids.add(c.id);
        int removed = 0;
        for (int i = list.size() - 1; i >= 0; i--) {
            Channel c = list.get(i);
            if (ids.contains(c.id)) {
                list.remove(i);
                byId.remove(c.id);
                deleted.add(c.id);
                removed++;
            }
        }
        for (int i = 0; i < list.size(); i++) {
            Channel c = list.get(i);
            if (c.idx != i) { c.idx = i; c.dirtyIdx = true; }
        }
        if (removed > 0) dirty = true;
        return removed;
    }

    /** The channel whose number on the screen is this one, or null. */
    public Channel atPosition(int type, int number) {
        if (number < 1) return null;
        if (numberingView != null) {
            for (Channel c : numberingView) {
                if (c.type != type) continue;
                Integer n = rowNumber.get(Long.valueOf(c.id));
                if (n != null && n.intValue() == number) return c;
            }
            return null;
        }
        for (Channel c : all(type)) if (c.idx + 1 == number) return c;
        return null;
    }

    /** Swaps the places of two channels. Nothing else about them changes. */
    public boolean swapPositions(Channel a, Channel b) {
        if (a == null || b == null || a == b || a.type != b.type) return false;
        List<Channel> list = all(a.type);
        int ia = list.indexOf(a), ib = list.indexOf(b);
        if (ia < 0 || ib < 0) return false;
        list.set(ia, b);
        list.set(ib, a);
        b.idx = ia;
        a.idx = ib;
        a.dirtyIdx = true;
        b.dirtyIdx = true;
        dirty = true;
        return true;
    }

    /** The list as it would be with a deleted and b in its place, or null when that cannot be done. */
    private List<Channel> replaced(Channel a, Channel b) {
        if (a == null || b == null || a == b || a.type != b.type) return null;
        List<Channel> list = all(a.type);
        int at = list.indexOf(a);
        if (at < 0 || list.indexOf(b) < 0) return null;
        List<Channel> result = new ArrayList<Channel>(list.size());
        for (Channel c : list) if (c != a && c != b) result.add(c);
        result.add(Math.min(at, result.size()), b);
        return result;
    }

    /** How many channels change number when a is deleted and b takes its place. */
    public int replaceImpact(Channel a, Channel b) {
        List<Channel> result = replaced(a, b);
        if (result == null) return 0;
        int n = 0;
        for (int i = 0; i < result.size(); i++) if (result.get(i).idx != i) n++;
        return n;
    }

    /**
     * Deletes a and puts b in its place, then numbers the list again.
     * Returns how many channels changed number, or -1 when nothing was done.
     */
    public int replaceWith(Channel a, Channel b) {
        List<Channel> result = replaced(a, b);
        if (result == null) return -1;
        int changed = 0;
        for (int i = 0; i < result.size(); i++) {
            Channel c = result.get(i);
            if (c.idx != i) { c.idx = i; c.dirtyIdx = true; changed++; }
        }
        List<Channel> list = all(a.type);
        byId.remove(a.id);
        deleted.add(a.id);
        list.clear();
        list.addAll(result);
        dirty = true;
        return changed;
    }

    // ------------------------------------------------------------------ undo

    /** A copy of the channels as they were before the last action, so it can be taken back. */
    private List<Channel> undoChannels;
    private Set<Long> undoDeleted;
    private boolean undoDirty;

    /** Remembers the state before an action. One step only: the next action replaces it. */
    public void beginUndo() {
        undoChannels = new ArrayList<Channel>();
        for (Channel c : tv) undoChannels.add(copyOf(c));
        for (Channel c : radio) undoChannels.add(copyOf(c));
        undoDeleted = new LinkedHashSet<Long>(deleted);
        undoDirty = dirty;
    }

    public boolean canUndo() { return undoChannels != null; }

    /** Puts the channels back as they were before the last action. */
    public boolean undo() {
        if (undoChannels == null) return false;
        tv.clear();
        radio.clear();
        byId.clear();
        for (Channel c : undoChannels) {
            if (c.type == RADIO) radio.add(c); else tv.add(c);
            byId.put(c.id, c);
        }
        deleted.clear();
        deleted.addAll(undoDeleted);
        dirty = undoDirty;
        undoChannels = null;
        undoDeleted = null;
        return true;
    }

    /** Forgets the remembered state, after a save or when the file changes under it. */
    public void forgetUndo() {
        undoChannels = null;
        undoDeleted = null;
    }

    private static Channel copyOf(Channel c) {
        Channel d = new Channel();
        d.id = c.id;
        d.type = c.type;
        d.tpId = c.tpId;
        d.satId = c.satId;
        d.idx = c.idx;
        d.rawName = c.rawName;
        d.name = c.name;
        d.cas = c.cas;
        d.hd = c.hd;
        d.fav = c.fav;
        d.renamed = c.renamed;
        d.skip = c.skip;
        d.lock = c.lock;
        d.sid = c.sid;
        d.videoPid = c.videoPid;
        d.audioPid = c.audioPid;
        d.pmtPid = c.pmtPid;
        d.dirtyIdx = c.dirtyIdx;
        d.dirtyName = c.dirtyName;
        d.dirtyFav = c.dirtyFav;
        d.dirtySkip = c.dirtySkip;
        d.dirtyLock = c.dirtyLock;
        return d;
    }

    // ------------------------------------------------------------- duplicates

    /** The names that appear more than once in one type, each group in list order. */
    public List<List<Channel>> duplicateGroups(int type) {
        Map<String, List<Channel>> by = new LinkedHashMap<String, List<Channel>>();
        for (Channel c : all(type)) {
            String key = c.name == null ? "" : c.name.trim().toLowerCase(java.util.Locale.ROOT);
            if (key.length() == 0) continue;
            List<Channel> g = by.get(key);
            if (g == null) {
                g = new ArrayList<Channel>();
                by.put(key, g);
            }
            g.add(c);
        }
        List<List<Channel>> out = new ArrayList<List<Channel>>();
        for (List<Channel> g : by.values()) if (g.size() > 1) out.add(g);
        return out;
    }

    public int deleteEncrypted(List<Channel> view) {
        List<Channel> enc = new ArrayList<Channel>();
        for (Channel c : view) if (c.cas == 1) enc.add(c);
        return delete(enc);
    }

    /**
     * Renames one channel. A name that does not fit the receiver's field is refused
     * rather than cut, so what he types is what the box will show.
     */
    public boolean rename(Channel c, String newName) {
        String n = newName == null ? "" : newName.trim();
        if (n.isEmpty()) return false;
        if (!nameField.fits(n)) return false;
        c.rawName = nameField.raw(n);
        c.name = n;
        c.renamed = 1;
        c.dirtyName = true;
        dirty = true;
        return true;
    }

    /** True when the last rename was refused only because the name was too long. */
    public boolean lastRenameTooLong;

    public boolean renameOrExplain(Channel c, String newName) {
        String n = newName == null ? "" : newName.trim();
        lastRenameTooLong = !n.isEmpty() && !nameField.fits(n);
        return rename(c, n);
    }

    public boolean addFavorite(Channel c, int groupIndex) {
        if (groupIndex < 0 || groupIndex > 30) return false;
        int bit = 1 << groupIndex;
        if ((c.fav & bit) != 0) return false;
        c.fav |= bit;
        c.dirtyFav = true;
        dirty = true;
        return true;
    }

    /** Turns the lock on, or off, for these channels. Returns true when they are now locked. */
    public boolean toggleLock(List<Channel> channels) {
        if (channels == null || channels.isEmpty()) return false;
        boolean on = true;
        for (Channel c : channels) if (c.lock == 1) { on = false; break; }
        for (Channel c : channels) {
            c.lock = on ? 1 : 0;
            c.dirtyLock = true;
        }
        dirty = true;
        return on;
    }

    /** Sets the lock flag on or off for these channels, whatever they held before. */
    public int setLock(List<Channel> channels, boolean on) {
        if (channels == null || channels.isEmpty()) return 0;
        for (Channel c : channels) {
            c.lock = on ? 1 : 0;
            c.dirtyLock = true;
        }
        dirty = true;
        return channels.size();
    }

    /** Sets the skip flag on or off for these channels, whatever they held before. */
    public int setSkip(List<Channel> channels, boolean on) {
        if (channels == null || channels.isEmpty()) return 0;
        for (Channel c : channels) {
            c.skip = on ? 1 : 0;
            c.dirtySkip = true;
        }
        dirty = true;
        return channels.size();
    }

    /** Turns the skip flag on, or off, for these channels. Returns true when they are now skipped. */
    public boolean toggleSkip(List<Channel> channels) {
        if (channels == null || channels.isEmpty()) return false;
        boolean on = true;
        for (Channel c : channels) if (c.skip == 1) { on = false; break; }
        for (Channel c : channels) {
            c.skip = on ? 1 : 0;
            c.dirtySkip = true;
        }
        dirty = true;
        return on;
    }

    /** How many of these channels are locked, or skipped. */
    public int countLocked(List<Channel> channels) {
        int n = 0;
        for (Channel c : channels) if (c.lock == 1) n++;
        return n;
    }

    public int countSkipped(List<Channel> channels) {
        int n = 0;
        for (Channel c : channels) if (c.skip == 1) n++;
        return n;
    }

    /** The channels of one type that are in the given favourite group, in list order. */
    public List<Channel> favouriteChannels(int group, int type) {
        int bit = 1 << group;
        List<Channel> out = new ArrayList<Channel>();
        for (Channel c : all(type)) if ((c.fav & bit) != 0) out.add(c);
        return out;
    }

    /** Puts the given channels into the slots their group already holds, in this order. */
    public void applyFavouriteOrder(List<Channel> ordered, int type) {
        List<Channel> list = all(type);
        Set<Long> ids = new HashSet<Long>();
        for (Channel c : ordered) ids.add(c.id);
        List<Integer> slots = new ArrayList<Integer>();
        for (int i = 0; i < list.size(); i++) if (ids.contains(list.get(i).id)) slots.add(i);
        if (slots.size() != ordered.size()) return;
        for (int i = 0; i < slots.size(); i++) list.set(slots.get(i), ordered.get(i));
        for (int i = 0; i < list.size(); i++) {
            Channel c = list.get(i);
            if (c.idx != i) { c.idx = i; c.dirtyIdx = true; }
        }
        dirty = true;
    }

    public void setFavoriteNames(List<String> names) {
        favoriteNames.clear();
        favoriteNames.addAll(names);
    }

    /** What merging this list into the open file would change; nothing is written. */
    public MergePlan planMerge(TpList list, ChannelDb db) {
        MergePlan plan = TpMerge.plan(this, list, db != null && db.canAddSatellites());
        if (db == null || !db.canAddTransponders()) plan.status = MergePlan.CANNOT_ADD;
        return plan;
    }

    /**
     * Writes a merge plan through the file, then reads the file back so the screen
     * shows what the file now holds. Returns the number of transponders the file
     * really took, or -1 when this file type cannot store a new transponder.
     */
    public int applyMerge(ChannelDb db, MergePlan plan) {
        if (db == null || plan == null) return -1;
        if (!db.canAddTransponders()) return -1;
        int added = db.addTransponders(plan.newSatellites, plan.newEntries, plan.changes);
        reloadTopology(db);
        return added;
    }

    /**
     * Re-reads the satellites and transponders only, so the channels already on the
     * screen keep their identity and their unsaved changes. A merge never touches a
     * channel, so nothing about them has to be read again.
     */
    private void reloadTopology(ChannelDb db) {
        satellites.clear();
        satellites.addAll(db.loadSatellites());
        transponders.clear();
        transponders.addAll(db.loadTransponders());
        tpById.clear();
        for (Transponder t : transponders) tpById.put(t.id, t);
        for (Channel c : tv) {
            Transponder t = tpById.get(c.tpId);
            c.satId = (t == null) ? -1 : t.satId;
        }
        for (Channel c : radio) {
            Transponder t = tpById.get(c.tpId);
            c.satId = (t == null) ? -1 : t.satId;
        }
    }

    /**
     * The file numbers its transponders from zero with no gap, so removing one moves the rest
     * down and every channel follows its transponder. The same move is made here, in the same
     * order, so what the app holds after a save matches what was written to his file.
     */
    private void renumberAfterDelete() {
        List<Integer> ids = new ArrayList<Integer>();
        for (Transponder t : transponders) ids.add(Integer.valueOf(t.id));
        Collections.sort(ids);
        Map<Integer, Integer> moved = new HashMap<Integer, Integer>();
        for (int i = 0; i < ids.size(); i++) {
            if (ids.get(i).intValue() != i) moved.put(ids.get(i), Integer.valueOf(i));
        }
        if (moved.isEmpty()) return;
        for (Transponder t : transponders) {
            Integer now = moved.get(Integer.valueOf(t.id));
            if (now != null) t.id = now.intValue();
        }
        tpById.clear();
        for (Transponder t : transponders) tpById.put(Integer.valueOf(t.id), t);
        for (Channel c : byId.values()) {
            Integer now = moved.get(Integer.valueOf(c.tpId));
            if (now != null) c.tpId = now.intValue();
        }
    }

    public void flush(ChannelDb db) {
        List<Channel> all = new ArrayList<Channel>(byId.size());
        all.addAll(tv);
        all.addAll(radio);
        db.save(all, new ArrayList<Long>(deleted));
        if (db.canEditSatellites()) {
            if (satOrderDirty) {
                List<Satellite> ordered = satellitesInOrder();
                for (int i = 0; i < ordered.size(); i++) ordered.get(i).sortNum = i;
                db.saveSatelliteOrder(ordered);
            }
            for (Integer id : satRenamed) {
                Satellite s = satellite(id.intValue());
                if (s != null) db.saveSatelliteName(id.intValue(), s.name);
            }
        }
        if (db.canDeleteSatellites()) {
            for (Integer id : satDeleted) db.deleteSatellite(id.intValue());
        }
        if (db.canEditTransponders()) {
            for (Map.Entry<Integer, int[]> e : tpEdits.entrySet()) {
                db.saveTransponder(e.getKey().intValue(), e.getValue()[0], e.getValue()[1], e.getValue()[2]);
            }
        }
        if (db.canDeleteTransponders()) {
            for (Integer id : tpDeleted) db.deleteTransponder(id.intValue());
            if (!tpDeleted.isEmpty()) renumberAfterDelete();
        }
        for (Channel c : all) {
            c.dirtyIdx = false; c.dirtyName = false; c.dirtyFav = false;
            c.dirtySkip = false; c.dirtyLock = false;
        }
        deleted.clear();
        satRenamed.clear();
        satDeleted.clear();
        tpEdits.clear();
        tpDeleted.clear();
        satOrderDirty = false;
        dirty = false;
    }
}
