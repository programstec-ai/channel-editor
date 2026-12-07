package com.programstec.channeleditor.core;

import com.programstec.channeleditor.core.tp.MergePlan;
import com.programstec.channeleditor.core.tp.TpEntry;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The channel list of a Sunplus DK "db15" database. The order the box shows is
 * the record order inside the TV block and inside the radio block.
 */
public class Db15Db implements ChannelDb {

    private final Db15.Doc doc;
    private final Map<Long, byte[]> recOf = new HashMap<Long, byte[]>();
    private final Map<Long, Integer> typeOf = new HashMap<Long, Integer>();
    /** Transponder index to the satellite it belongs to, so each channel knows its satellite. */
    private final Map<Integer, Integer> satOfTp = new HashMap<Integer, Integer>();

    public Db15Db(Db15.Doc doc) {
        this.doc = doc;
    }

    public List<Satellite> loadSatellites() {
        List<Satellite> out = new ArrayList<Satellite>();
        for (int i = 0; i < doc.sats.size(); i++) {
            byte[] rec = doc.sats.get(i);
            // The country/language layout starts its record array with country entries that are
            // not satellites; the satellite index a transponder stores still counts them.
            if (Db15.satPlaceholder(rec, doc)) continue;
            int pos = Db15.satPosition(rec);
            out.add(new Satellite(i, Pad.strip(Db15.satLabel(rec, doc, doc.charset)), i, Db15.satWest(rec, doc) ? -pos : pos));
        }
        return out;
    }

    public List<Transponder> loadTransponders() {
        List<Transponder> out = new ArrayList<Transponder>();
        for (int i = 0; i < doc.tps.size(); i++) {
            byte[] t = doc.tps.get(i);
            out.add(new Transponder(i, Db15.tpSatIndex(t), Db15.tpFreq(t), Db15.tpSymbolRate(t), Db15.tpPolar(t)));
        }
        return out;
    }

    public List<String> loadFavoriteNames() {
        return new ArrayList<String>();
    }

    public List<Channel> loadChannels() {
        List<Channel> out = new ArrayList<Channel>();
        recOf.clear();
        typeOf.clear();
        satOfTp.clear();
        for (int i = 0; i < doc.tps.size(); i++) {
            satOfTp.put(Integer.valueOf(i), Integer.valueOf(Db15.tpSatIndex(doc.tps.get(i))));
        }
        addAll(out, doc.tv, ChannelStore.TV, 1);
        addAll(out, doc.radio, ChannelStore.RADIO, doc.tv.size() + 1);
        return out;
    }

    private void addAll(List<Channel> out, List<byte[]> recs, int type, int idBase) {
        int idx = 0;
        for (int i = 0; i < recs.size(); i++) {
            byte[] rec = recs.get(i);
            Channel c = new Channel();
            c.id = idBase + i;
            c.type = type;
            c.tpId = Db15.tpIndex(rec);
            Integer sat = satOfTp.get(Integer.valueOf(c.tpId));
            c.satId = sat == null ? -1 : sat.intValue();
            c.idx = idx++;
            c.name = Pad.strip(Db15.name(rec, doc.charset));
            c.rawName = Db15.encode(c.name, Db15.nameSize(rec));
            c.cas = Db15.scrambled(rec) ? 1 : 0;
            c.hd = Db15.definition(rec) & 1;
            c.fav = Db15.favourite(rec);
            c.sid = Db15.serviceId(rec);
            c.videoPid = Db15.videoPid(rec);
            c.audioPid = Db15.audioPid(rec);
            c.pmtPid = Db15.pmtPid(rec);
            c.renamed = 0;
            recOf.put(c.id, rec);
            typeOf.put(c.id, type);
            out.add(c);
        }
    }

    public void save(List<Channel> channels, List<Long> deletedIds) {
        if (recOf.isEmpty()) loadChannels();
        Set<Long> gone = new HashSet<Long>(deletedIds);
        List<byte[]> tv = new ArrayList<byte[]>();
        List<byte[]> radio = new ArrayList<byte[]>();
        for (Channel c : channels) {
            if (gone.contains(c.id)) continue;
            byte[] rec = recOf.get(c.id);
            if (rec == null) continue;
            if (c.dirtyName) {
                String name = c.name == null ? "" : c.name;
                if (!Db15.setName(rec, name, doc.charset)) {
                    throw new RuntimeException("name too long for this file");
                }
            }
            if (c.dirtyFav) Db15.setFavourite(rec, c.fav);
            if (typeOf.get(c.id) == ChannelStore.RADIO) radio.add(rec); else tv.add(rec);
        }
        doc.tv.clear();
        doc.tv.addAll(tv);
        doc.radio.clear();
        doc.radio.addAll(radio);
        for (Channel c : channels) { c.dirtyIdx = false; c.dirtyName = false; c.dirtyFav = false; }
    }

    public boolean canAddTransponders() { return true; }

    public int addTransponders(List<Satellite> newSatellites, List<TpEntry> newEntries,
                               List<MergePlan.Change> changes) {
        int added = 0;
        int nextTpId = 0;
        for (byte[] rec : doc.tps) {
            int id = Db15.tpId(rec);
            if (id >= nextTpId) nextTpId = id + 1;
        }
        for (TpEntry e : newEntries) {
            int satIndex = -1;
            for (Satellite s : loadSatellites()) {
                if (s.posTenths == e.posTenths) { satIndex = s.id; break; }
            }
            if (satIndex < 0) continue;
            doc.tps.add(Db15.newTp(satIndex, e.freqMHz, e.srKsym, e.polar, nextTpId, doc.tpSize));
            nextTpId++;
            added++;
        }
        for (MergePlan.Change ch : changes) {
            if (ch.tp.id < 0 || ch.tp.id >= doc.tps.size()) continue;
            byte[] rec = doc.tps.get(ch.tp.id);
            Db15.setTpFreq(rec, ch.newFreq);
            Db15.setTpSymbolRate(rec, ch.newSr);
            Db15.setTpPolar(rec, ch.newPolar);
        }
        return added;
    }

    public List<Long> loadFavouriteOrder(int group) {
        return new ArrayList<Long>();
    }

    public void setFavouriteOrder(int group, List<Long> ids) {
    }

    public boolean canEditFavouriteGroups() {
        return false;
    }

    public void setFavouriteGroups(int[] newOrder, List<String> names) {
    }

    public void close() {
    }
}
