package com.programstec.channeleditor.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The channel list of an Enigma2 lamedb. The box's own order comes from its
 * bouquets; without them the file order is the order this editor keeps.
 */
public class EnigmaDb implements ChannelDb {

    private final Enigma.Doc doc;
    private final Map<Integer, Integer> satOfNs = new LinkedHashMap<Integer, Integer>();
    private final List<Satellite> satellites = new ArrayList<Satellite>();
    private final Map<String, Integer> tpIdOfKey = new HashMap<String, Integer>();
    private final List<Transponder> transponders = new ArrayList<Transponder>();
    private final Map<Long, Enigma.Svc> svcOf = new HashMap<Long, Enigma.Svc>();

    public EnigmaDb(Enigma.Doc doc) {
        this.doc = doc;
        build();
    }

    private void build() {
        for (Enigma.Tp tp : doc.tps) {
            Integer sat = satOfNs.get(tp.ns);
            if (sat == null) {
                sat = satellites.size();
                satOfNs.put(tp.ns, sat);
                satellites.add(new Satellite(sat, Enigma.positionLabel(tp.ns), sat, Enigma.position(tp.ns)));
            }
            int id = transponders.size();
            tpIdOfKey.put(key(tp.ns, tp.tsid, tp.onid), id);
            transponders.add(new Transponder(id, sat, tp.freq, tp.symbolRate, tp.polar));
        }
        for (Enigma.Svc s : doc.services) {
            if (satOfNs.containsKey(s.ns)) continue;
            int sat = satellites.size();
            satOfNs.put(s.ns, sat);
            satellites.add(new Satellite(sat, Enigma.positionLabel(s.ns), sat, Enigma.position(s.ns)));
        }
    }

    private static String key(int ns, int tsid, int onid) {
        return ns + ":" + tsid + ":" + onid;
    }

    public List<Satellite> loadSatellites() {
        return new ArrayList<Satellite>(satellites);
    }

    public List<Transponder> loadTransponders() {
        return new ArrayList<Transponder>(transponders);
    }

    public List<String> loadFavoriteNames() {
        return new ArrayList<String>();
    }

    public List<Channel> loadChannels() {
        List<Channel> out = new ArrayList<Channel>();
        svcOf.clear();
        int[] next = new int[2];
        for (int i = 0; i < doc.services.size(); i++) {
            Enigma.Svc s = doc.services.get(i);
            Channel c = new Channel();
            c.id = i + 1;
            c.type = s.stype == 2 ? ChannelStore.RADIO : ChannelStore.TV;
            Integer tp = tpIdOfKey.get(key(s.ns, s.tsid, s.onid));
            c.tpId = tp == null ? -1 : tp;
            Integer sat = satOfNs.get(Integer.valueOf(s.ns));
            c.satId = sat == null ? -1 : sat.intValue();
            c.idx = next[c.type]++;
            c.name = s.name;
            c.rawName = null;
            c.cas = s.scrambled ? 1 : 0;
            c.hd = 0;
            c.fav = 0;
            c.renamed = 0;
            svcOf.put(c.id, s);
            out.add(c);
        }
        return out;
    }

    public void save(List<Channel> channels, List<Long> deletedIds) {
        if (svcOf.isEmpty()) loadChannels();
        Set<Long> gone = new HashSet<Long>(deletedIds);
        List<Enigma.Svc> kept = new ArrayList<Enigma.Svc>();
        for (Channel c : channels) {
            if (gone.contains(c.id)) continue;
            Enigma.Svc s = svcOf.get(c.id);
            if (s == null) continue;
            if (c.dirtyName && s.nameAt >= 0) {
                String name = c.name == null ? "" : c.name.trim();
                s.lines.set(s.nameAt, name);
                s.name = name;
            }
            kept.add(s);
        }
        // The file interleaves TV and radio services; the app keeps two lists. When neither
        // list's order was touched, the file's own sequence stays exactly as it was written,
        // and only removed services drop out.
        List<Enigma.Svc> keptTv = new ArrayList<Enigma.Svc>();
        List<Enigma.Svc> keptRadio = new ArrayList<Enigma.Svc>();
        for (Enigma.Svc s : kept) {
            if (s.stype == 2) keptRadio.add(s);
            else keptTv.add(s);
        }
        List<Enigma.Svc> fileTv = new ArrayList<Enigma.Svc>();
        List<Enigma.Svc> fileRadio = new ArrayList<Enigma.Svc>();
        for (Enigma.Svc s : doc.services) {
            if (kept.contains(s)) {
                if (s.stype == 2) fileRadio.add(s);
                else fileTv.add(s);
            }
        }
        boolean orderKept = keptTv.equals(fileTv) && keptRadio.equals(fileRadio);
        if (orderKept) {
            List<Enigma.Svc> inFileOrder = new ArrayList<Enigma.Svc>(doc.services.size());
            for (Enigma.Svc s : doc.services) if (kept.contains(s)) inFileOrder.add(s);
            doc.services.clear();
            doc.services.addAll(inFileOrder);
        } else {
            doc.services.clear();
            doc.services.addAll(kept);
        }
        for (Channel c : channels) { c.dirtyIdx = false; c.dirtyName = false; c.dirtyFav = false; }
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
