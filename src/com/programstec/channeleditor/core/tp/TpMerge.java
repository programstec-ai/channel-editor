package com.programstec.channeleditor.core.tp;

import com.programstec.channeleditor.core.ChannelStore;
import com.programstec.channeleditor.core.Satellite;
import com.programstec.channeleditor.core.Transponder;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Works out what merging one list into the open file would change. A satellite is
 * matched by its orbital position only. A transponder is matched by its satellite,
 * its frequency and its polarity, so a symbol rate that moved shows up as a change
 * on the transponder the file already has rather than as a second one.
 */
public final class TpMerge {
    private TpMerge() {}

    public static MergePlan plan(ChannelStore store, TpList list, boolean canAddSatellites) {
        MergePlan p = new MergePlan();
        if (store == null || list == null) return p;

        Map<Integer, Satellite> byPos = new HashMap<Integer, Satellite>();
        int unknownPositions = 0;
        for (Satellite s : store.satellites()) {
            if (s.hasPosition()) {
                if (!byPos.containsKey(Integer.valueOf(s.posTenths))) byPos.put(Integer.valueOf(s.posTenths), s);
            } else {
                unknownPositions++;
            }
        }

        Set<String> addedKeys = new HashSet<String>();
        Set<Integer> changedTpIds = new HashSet<Integer>();
        for (TpEntry e : list.entries) {
            Integer pos = Integer.valueOf(e.posTenths);
            Satellite sat = byPos.get(pos);
            if (sat == null) {
                if (unknownPositions > 0) {
                    addOnce(p.blockedPositions, e.posTenths);
                    continue;
                }
                if (!canAddSatellites) {
                    addOnce(p.unsupportedPositions, e.posTenths);
                    continue;
                }
                Satellite fresh = new Satellite(-1, e.satName, 0, e.posTenths);
                byPos.put(pos, fresh);
                p.newSatellites.add(fresh);
                String key = e.key();
                if (addedKeys.add(key)) p.newEntries.add(e);
                continue;
            }
            Transponder existing = find(store.transponders(), sat.id, e.freqMHz, e.polar);
            if (existing == null) {
                String key = e.key();
                if (addedKeys.add(key)) p.newEntries.add(e);
            } else if (existing.symbolRate != e.srKsym
                    && changedTpIds.add(Integer.valueOf(existing.id))) {
                p.changes.add(new MergePlan.Change(existing, e.freqMHz, e.srKsym, e.polar, sat.name));
            }
        }

        // What the file has and the list does not is only meaningful for the
        // satellites the list speaks about; the rest of the file is not compared.
        Set<Integer> covered = new HashSet<Integer>(list.positions());
        for (Transponder t : store.transponders()) {
            Satellite sat = store.satellite(t.satId);
            if (sat == null || !sat.hasPosition()) continue;
            if (!covered.contains(Integer.valueOf(sat.posTenths))) continue;
            if (!hasEntry(list, sat.posTenths, t.freq, t.polar)) p.extras.add(t);
        }
        return p;
    }

    private static boolean hasEntry(TpList list, int posTenths, int freq, int polar) {
        for (TpEntry e : list.entries) {
            if (e.posTenths == posTenths && e.freqMHz == freq && e.polar == polar) return true;
        }
        return false;
    }

    private static Transponder find(List<Transponder> all, int satId, int freq, int polar) {
        for (Transponder t : all) {
            if (t.satId == satId && t.freq == freq && t.polar == polar) return t;
        }
        return null;
    }

    private static void addOnce(List<Integer> list, int value) {
        Integer v = Integer.valueOf(value);
        if (!list.contains(v)) list.add(v);
    }
}
