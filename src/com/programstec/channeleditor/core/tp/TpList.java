package com.programstec.channeleditor.core.tp;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** A transponder list as one source delivered it, with the version and date it carries. */
public class TpList {
    public String sourceId = "";
    public String sourceName = "";
    public int version;
    public String date = "";
    public int satellitesVersion;
    public int transpondersVersion;
    public final List<TpEntry> entries = new ArrayList<TpEntry>();

    public List<Integer> positions() {
        List<Integer> out = new ArrayList<Integer>();
        for (TpEntry e : entries) {
            if (!out.contains(Integer.valueOf(e.posTenths))) out.add(Integer.valueOf(e.posTenths));
        }
        return out;
    }

    public List<TpEntry> entriesOf(int posTenths) {
        List<TpEntry> out = new ArrayList<TpEntry>();
        for (TpEntry e : entries) if (e.posTenths == posTenths) out.add(e);
        return out;
    }

    /**
     * The same list cut down to the satellite positions he chose on the picker page,
     * with its source, version and date kept. Everything that plans a merge works on
     * this, so a list that speaks about every satellite writes only the chosen ones.
     */
    public TpList filter(List<Integer> positions) {
        TpList out = new TpList();
        out.sourceId = sourceId;
        out.sourceName = sourceName;
        out.version = version;
        out.date = date;
        out.satellitesVersion = satellitesVersion;
        out.transpondersVersion = transpondersVersion;
        for (TpEntry e : entries) {
            if (positions.contains(Integer.valueOf(e.posTenths))) out.entries.add(e);
        }
        return out;
    }

    /** The name the list gives each satellite position, in the order it first appears. */
    public Map<Integer, String> satelliteNames() {
        Map<Integer, String> out = new LinkedHashMap<Integer, String>();
        for (TpEntry e : entries) {
            if (!out.containsKey(Integer.valueOf(e.posTenths))) out.put(Integer.valueOf(e.posTenths), e.satName);
        }
        return out;
    }

    public String label() {
        return sourceName.length() == 0 ? sourceId : sourceName;
    }
}
