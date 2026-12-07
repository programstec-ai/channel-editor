package com.programstec.channeleditor.core;

import com.programstec.channeleditor.core.tp.MergePlan;
import com.programstec.channeleditor.core.tp.TpEntry;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The editor's view of a Bego .chl file: the satellites, transponders, channels and
 * favourite groups it holds, and the write side that puts the changes back.
 *
 * A record that is not touched is never rewritten: the writer copies its bytes
 * straight from the opened file, so a save with no edits returns the file unchanged.
 */
public final class ChlDb implements ChannelDb {
    /** True once this session adds or removes a record: only then do the numbers get rewritten. */
    private boolean structureChanged;


    /** A PID field that holds 8191 carries no stream. */
    private static final int NONE = 8191;

    private final ChlDoc doc;
    private final List<Satellite> sats = new ArrayList<Satellite>();
    private final List<Transponder> tps = new ArrayList<Transponder>();
    private final List<Channel> chans = new ArrayList<Channel>();
    private final List<String> favNames = new ArrayList<String>();
    /** Transponder id by the record's own TP Index. */
    private final Map<Integer, Integer> tpByIndex = new HashMap<Integer, Integer>();
    /** Satellite id by the record's own TP Index. */
    private final Map<Integer, Integer> satByTpIndex = new HashMap<Integer, Integer>();
    /** Channel ids by "TPIndex-SID", which is how the favourite lists name a channel. */
    private final Map<String, Long> chanByTpSid = new HashMap<String, Long>();
    /** Channel ids by the record's own Index, the fallback when a favourite names one that way. */
    private final Map<Integer, List<Long>> chanByIndex = new HashMap<Integer, List<Long>>();
    private final List<List<Long>> favOrder = new ArrayList<List<Long>>();

    /** The record behind each id, so a change can be written back to the record it came from. */
    private final Map<Long, ChlDoc.Obj> chObj = new HashMap<Long, ChlDoc.Obj>();
    private final Map<Integer, ChlDoc.Obj> tpObj = new HashMap<Integer, ChlDoc.Obj>();
    private final Map<Integer, ChlDoc.Obj> satObj = new HashMap<Integer, ChlDoc.Obj>();
    /** The favourite entries of each group as the file holds them, TV apart from radio. */
    private final List<List<String>> favTv = new ArrayList<List<String>>();
    private final List<List<String>> favRadio = new ArrayList<List<String>>();
    /** A wanted order inside one group, waiting for the next save. */
    private final Map<Integer, List<Long>> groupWanted = new LinkedHashMap<Integer, List<Long>>();

    public ChlDb(ChlDoc doc) {
        this.doc = doc;
        prepare();
    }

    private void prepare() {
        for (ChlDoc.Obj o : doc.sats) {
            int idx = o.num("Index");
            int pos = position(o.num("Angle"));
            sats.add(new Satellite(idx + 1, Pad.strip(o.str("Name")), idx, pos));
            satObj.put(Integer.valueOf(idx + 1), o);
        }
        for (ChlDoc.Obj o : doc.tps) {
            int idx = o.num("Index");
            int id = idx + 1;
            tpByIndex.put(idx, id);
            satByTpIndex.put(idx, o.num("SatIndex") + 1);
            tps.add(new Transponder(id, o.num("SatIndex") + 1, o.num("Freq"), o.num("SR"), polar(o.str("Pol"))));
            tpObj.put(Integer.valueOf(id), o);
        }
        int[] next = new int[2];
        long id = 0;
        for (ChlDoc.Obj o : doc.chans) {
            Channel c = new Channel();
            c.id = ++id;
            c.name = Pad.strip(o.str("Name"));
            c.rawName = null;
            c.type = "TV".equals(o.str("TVType")) ? ChannelStore.TV : ChannelStore.RADIO;
            Integer tp = tpByIndex.get(o.num("TPIndex"));
            c.tpId = tp == null ? 0 : tp;
            Integer sat = satByTpIndex.get(o.num("TPIndex"));
            c.satId = sat == null ? 0 : sat;
            c.sid = pid(o.num("SID"));
            c.videoPid = pid(o.num("VideoPID"));
            c.pmtPid = pid(o.num("PmtPID"));
            c.audioPid = firstAudioPid(o);
            c.cas = o.num("CA") != 0 ? 1 : 0;
            c.lock = o.num("Lock") != 0 ? 1 : 0;
            c.skip = o.num("Skip") != 0 ? 1 : 0;
            c.renamed = 0;
            c.idx = next[c.type]++;
            chans.add(c);
            chObj.put(Long.valueOf(c.id), o);
            chanByTpSid.put(o.num("TPIndex") + "-" + o.num("SID"), c.id);
            List<Long> same = chanByIndex.get(o.num("Index"));
            if (same == null) {
                same = new ArrayList<Long>();
                chanByIndex.put(o.num("Index"), same);
            }
            same.add(c.id);
        }
        // Favourites: the lists name each channel as "TPIndex-SID".
        for (ChlDoc.Obj o : doc.favs) {
            favNames.add(Pad.strip(o.str("Name")));
            favTv.add(new ArrayList<String>(o.list("TVChs")));
            favRadio.add(new ArrayList<String>(o.list("RadioChs")));
            List<Long> ids = new ArrayList<Long>();
            addFavourites(ids, o.list("TVChs"));
            addFavourites(ids, o.list("RadioChs"));
            favOrder.add(ids);
        }
        // The bit for a group is the group's own Index.
        for (int g = 0; g < favOrder.size(); g++) {
            int bit = 1 << g;
            for (Long cid : favOrder.get(g)) {
                for (Channel c : chans) {
                    if (c.id == cid) {
                        c.fav |= bit;
                        break;
                    }
                }
            }
        }
    }

    private void addFavourites(List<Long> ids, List<String> entries) {
        for (String e : entries) {
            Long cid = chanByTpSid.get(e.trim());
            if (cid != null) {
                if (!ids.contains(cid)) ids.add(cid);
                continue;
            }
            // Some files may name the channel by its own Index instead.
            try {
                List<Long> byIdx = chanByIndex.get(Integer.parseInt(e.trim()));
                if (byIdx != null) for (Long c : byIdx) if (!ids.contains(c)) ids.add(c);
            } catch (Exception ignored) {
                // not a favourite entry this reader knows
            }
        }
    }

    /** The first audio track's PID, or NO_ID when the channel carries none. */
    private static int firstAudioPid(ChlDoc.Obj o) {
        List<ChlDoc.Obj> tracks = o.objects("Audio");
        if (tracks.isEmpty()) return Channel.NO_ID;
        return pid(tracks.get(0).num("PID"));
    }

    private static int pid(int v) {
        return v == NONE || v == 0 ? Channel.NO_ID : v;
    }

    /** Angle is tenths of a degree east positive, wrapped past 1800: 3530 is 7.0W. */
    static int position(int angle) {
        if (angle == 0) return 0;
        return angle > 1800 ? angle - 3600 : angle;
    }

    /** The angle these files store for a position, wrapped back the way they write it. */
    static int angle(int posTenths) {
        return posTenths < 0 ? posTenths + 3600 : posTenths;
    }

    private static int polar(String s) {
        String p = s == null ? "" : s.trim().toUpperCase();
        if (p.startsWith("V")) return 1;
        if (p.startsWith("R")) return 3;
        return 0;
    }

    private static String polarText(int polar) {
        return polar == 1 ? "V" : polar == 3 ? "R" : "H";
    }

    public List<Satellite> loadSatellites() {
        return new ArrayList<Satellite>(sats);
    }

    public List<Transponder> loadTransponders() {
        return new ArrayList<Transponder>(tps);
    }

    public List<Channel> loadChannels() {
        return new ArrayList<Channel>(chans);
    }

    public List<String> loadFavoriteNames() {
        return new ArrayList<String>(favNames);
    }

    public List<Long> loadFavouriteOrder(int group) {
        int i = group - 1;
        if (i < 0 || i >= favOrder.size()) return new ArrayList<Long>();
        return new ArrayList<Long>(favOrder.get(i));
    }

    // --- writing -----------------------------------------------------------

    /** This file keeps a lock flag and a skip flag for every channel. */
    @Override
    public boolean canEditLockSkip() {
        return true;
    }

    @Override
    public boolean canAddTransponders() {
        return true;
    }

    @Override
    public boolean canAddSatellites() {
        return true;
    }

    @Override
    public boolean canEditSatellites() {
        return true;
    }

    @Override
    public boolean canDeleteSatellites() {
        return true;
    }

    @Override
    public boolean canEditTransponders() {
        return true;
    }

    @Override
    public boolean canDeleteTransponders() {
        return true;
    }

    /** Writes every channel whose dirty flags are set and removes the deleted ids. */
    public void save(List<Channel> channels, List<Long> deletedIds) {
        Set<Long> gone = new HashSet<Long>(deletedIds);
        // A deleted channel takes its record and its favourite entries with it.
        for (Long id : gone) {
            ChlDoc.Obj o = chObj.remove(id);
            if (o == null) continue;
            doc.chans.remove(o);
            structureChanged = true;
            dropEntry(entryOf(o));
        }
        List<Channel> tv = new ArrayList<Channel>();
        List<Channel> radio = new ArrayList<Channel>();
        for (Channel c : channels) {
            if (gone.contains(Long.valueOf(c.id))) continue;
            if (c.type == ChannelStore.TV) tv.add(c);
            else radio.add(c);
        }
        order(ChannelStore.TV, tv);
        order(ChannelStore.RADIO, radio);
        for (Channel c : channels) {
            if (gone.contains(Long.valueOf(c.id))) continue;
            ChlDoc.Obj o = chObj.get(Long.valueOf(c.id));
            if (o == null) continue;
            String name = Pad.strip(c.name);
            if (!name.equals(Pad.strip(o.str("Name")))) o.set("Name", name);
            flag(o, "Skip", c.skip != 0);
            flag(o, "Lock", c.lock != 0);
            ChlDoc.Obj t = tpObj.get(Integer.valueOf(c.tpId));
            if (t != null && t.num("Index") != o.num("TPIndex")) o.set("TPIndex", Integer.valueOf(t.num("Index")));
            if (c.dirtyFav) memberships(o, c.fav);
        }
        applyGroupWanted();
        writeFavourites();
        sortChannels(tv, radio);
        if (structureChanged) normalize();
    }

    private static String entryOf(ChlDoc.Obj ch) {
        return ch.num("TPIndex") + "-" + ch.num("SID");
    }

    private static void flag(ChlDoc.Obj o, String key, boolean on) {
        int want = on ? 1 : 0;
        if (o.num(key) != want) o.set(key, Integer.valueOf(want));
    }

    /** Gives each channel of one type its place in the list, keeping the numbers the file already uses. */
    private void order(int type, List<Channel> list) {
        List<Integer> values = new ArrayList<Integer>();
        for (ChlDoc.Obj o : doc.chans) {
            boolean isTv = "TV".equals(o.str("TVType"));
            if ((type == ChannelStore.TV) == isTv) values.add(Integer.valueOf(o.num("Index")));
        }
        Collections.sort(values);
        if (values.size() != list.size()) return;
        for (int i = 0; i < list.size(); i++) {
            ChlDoc.Obj o = chObj.get(Long.valueOf(list.get(i).id));
            if (o == null) continue;
            int want = values.get(i).intValue();
            if (o.num("Index") != want) o.set("Index", Integer.valueOf(want));
            list.get(i).idx = i;
        }
    }

    /**
     * Puts each kind of channel back in its own numbering. TV and radio have separate
     * numbers, so they are sorted inside their own block and the blocks keep the order
     * the file itself writes them in; a plain sort by Index would shuffle the two kinds
     * together and rewrite a file that nobody edited.
     */
    /**
     * Applies the order the screen shows to the file's own records without disturbing how
     * the file interleaves them. TV and radio each have their own numbering, so each kind is
     * re-ordered inside the slots it already occupies: a file nobody reordered keeps its
     * exact record order, and a reordered kind moves only its own records.
     */
    private void sortChannels(List<Channel> tv, List<Channel> radio) {
        List<ChlDoc.Obj> wantTv = objects(tv);
        List<ChlDoc.Obj> wantRadio = objects(radio);
        List<ChlDoc.Obj> nowTv = new ArrayList<ChlDoc.Obj>();
        List<ChlDoc.Obj> nowRadio = new ArrayList<ChlDoc.Obj>();
        for (ChlDoc.Obj o : doc.chans) {
            if ("TV".equals(o.str("TVType"))) nowTv.add(o);
            else nowRadio.add(o);
        }
        boolean tvSame = sameOrder(nowTv, wantTv);
        boolean radioSame = sameOrder(nowRadio, wantRadio);
        if (tvSame && radioSame) return;
        List<ChlDoc.Obj> out = new ArrayList<ChlDoc.Obj>(doc.chans.size());
        int it = 0, ir = 0;
        for (ChlDoc.Obj o : doc.chans) {
            if ("TV".equals(o.str("TVType"))) {
                if (tvSame || it >= wantTv.size()) out.add(o);
                else out.add(wantTv.get(it++));
            } else {
                if (radioSame || ir >= wantRadio.size()) out.add(o);
                else out.add(wantRadio.get(ir++));
            }
        }
        doc.chans.clear();
        doc.chans.addAll(out);
    }

    private List<ChlDoc.Obj> objects(List<Channel> list) {
        List<ChlDoc.Obj> out = new ArrayList<ChlDoc.Obj>(list.size());
        for (Channel c : list) {
            ChlDoc.Obj o = chObj.get(Long.valueOf(c.id));
            if (o != null) out.add(o);
        }
        return out;
    }

    private static boolean sameOrder(List<ChlDoc.Obj> a, List<ChlDoc.Obj> b) {
        if (a.size() != b.size()) return false;
        for (int i = 0; i < a.size(); i++) if (a.get(i) != b.get(i)) return false;
        return true;
    }

    /** Takes one channel's favourite bit mask and makes the group lists say the same. */
    private void memberships(ChlDoc.Obj ch, int fav) {
        String entry = entryOf(ch);
        boolean isTv = "TV".equals(ch.str("TVType"));
        for (int g = 0; g < doc.favs.size(); g++) {
            List<String> arr = isTv ? favTv.get(g) : favRadio.get(g);
            boolean want = (fav & (1 << g)) != 0;
            boolean has = arr.contains(entry);
            if (want && !has) arr.add(entry);
            else if (!want && has) arr.remove(entry);
        }
    }

    private void dropEntry(String entry) {
        for (int g = 0; g < favTv.size(); g++) {
            favTv.get(g).remove(entry);
            favRadio.get(g).remove(entry);
        }
    }

    private void applyGroupWanted() {
        for (Map.Entry<Integer, List<Long>> e : groupWanted.entrySet()) {
            int g = e.getKey().intValue();
            if (g < 0 || g >= favTv.size()) continue;
            List<String> wanted = new ArrayList<String>();
            for (Long id : e.getValue()) {
                ChlDoc.Obj o = chObj.get(id);
                if (o == null) continue;
                String entry = entryOf(o);
                if (!wanted.contains(entry)) wanted.add(entry);
            }
            for (List<String> arr : new List[]{favTv.get(g), favRadio.get(g)}) {
                List<String> rest = new ArrayList<String>(arr);
                rest.removeAll(wanted);
                List<String> out = new ArrayList<String>(wanted);
                out.addAll(rest);
                arr.clear();
                arr.addAll(out);
            }
        }
        groupWanted.clear();
    }

    private void writeFavourites() {
        for (int g = 0; g < doc.favs.size(); g++) {
            ChlDoc.Obj f = doc.favs.get(g);
            List<String> tv = favTv.get(g);
            List<String> radio = favRadio.get(g);
            if (!tv.equals(f.list("TVChs"))) f.set("TVChs", new ArrayList<Object>(tv));
            if (!radio.equals(f.list("RadioChs"))) f.set("RadioChs", new ArrayList<Object>(radio));
        }
    }

    public void setFavouriteOrder(int group, List<Long> ids) {
        int g = group - 1;
        if (g < 0 || g >= doc.favs.size()) return;
        groupWanted.put(Integer.valueOf(g), new ArrayList<Long>(ids));
    }

    public boolean canEditFavouriteGroups() {
        return true;
    }

    public void setFavouriteGroups(int[] newOrder, List<String> names) {
        List<ChlDoc.Obj> favs = new ArrayList<ChlDoc.Obj>(doc.favs);
        List<List<String>> tv = new ArrayList<List<String>>(favTv);
        List<List<String>> radio = new ArrayList<List<String>>(favRadio);
        List<String> oldNames = new ArrayList<String>(favNames);
        List<ChlDoc.Obj> outFavs = new ArrayList<ChlDoc.Obj>();
        List<List<String>> outTv = new ArrayList<List<String>>();
        List<List<String>> outRadio = new ArrayList<List<String>>();
        List<String> outNames = new ArrayList<String>();
        for (int i = 0; i < newOrder.length; i++) {
            int old = newOrder[i];
            if (old < 0 || old >= favs.size()) continue;
            ChlDoc.Obj f = favs.get(old);
            if (f.num("Index") != i) f.set("Index", Integer.valueOf(i));
            String want = i < names.size() ? Pad.strip(names.get(i)) : oldNames.get(old);
            if (!want.equals(Pad.strip(f.str("Name")))) f.set("Name", want);
            outFavs.add(f);
            outTv.add(tv.get(old));
            outRadio.add(radio.get(old));
            outNames.add(want);
        }
        doc.favs.clear();
        doc.favs.addAll(outFavs);
        favTv.clear();
        favTv.addAll(outTv);
        favRadio.clear();
        favRadio.addAll(outRadio);
        favNames.clear();
        favNames.addAll(outNames);
        favOrder.clear();
        for (int g = 0; g < outFavs.size(); g++) {
            List<Long> ids = new ArrayList<Long>();
            addFavourites(ids, outFavs.get(g).list("TVChs"));
            addFavourites(ids, outFavs.get(g).list("RadioChs"));
            favOrder.add(ids);
        }
    }

    /** Writes the satellite order; ordered.get(i) becomes place i. */
    public void saveSatelliteOrder(List<Satellite> ordered) {
        List<Integer> values = new ArrayList<Integer>();
        for (ChlDoc.Obj o : doc.sats) values.add(Integer.valueOf(o.num("Index")));
        Collections.sort(values);
        if (values.size() != ordered.size()) return;
        Map<Integer, Integer> moved = new HashMap<Integer, Integer>();
        for (int i = 0; i < ordered.size(); i++) {
            ChlDoc.Obj o = satObj.get(Integer.valueOf(ordered.get(i).id));
            if (o == null) continue;
            int want = values.get(i).intValue();
            int old = o.num("Index");
            if (old != want) {
                moved.put(Integer.valueOf(old), Integer.valueOf(want));
                o.set("Index", Integer.valueOf(want));
            }
            ordered.get(i).sortNum = i;
        }
        if (moved.isEmpty()) return;
        // A transponder names its satellite by the satellite's own Index.
        for (ChlDoc.Obj t : doc.tps) {
            Integer now = moved.get(Integer.valueOf(t.num("SatIndex")));
            if (now != null) t.set("SatIndex", now);
        }
        Collections.sort(doc.sats, new Comparator<ChlDoc.Obj>() {
            public int compare(ChlDoc.Obj a, ChlDoc.Obj b) {
                int x = a.num("Index");
                int y = b.num("Index");
                return x < y ? -1 : x > y ? 1 : 0;
            }
        });
        rebuildSatelliteIds();
    }

    private void rebuildSatelliteIds() {
        Map<Integer, ChlDoc.Obj> byId = new HashMap<Integer, ChlDoc.Obj>();
        Map<Integer, Integer> idOfIndex = new HashMap<Integer, Integer>();
        for (ChlDoc.Obj o : doc.sats) {
            int id = o.num("Index") + 1;
            byId.put(Integer.valueOf(id), o);
            idOfIndex.put(Integer.valueOf(o.num("Index")), Integer.valueOf(id));
        }
        satObj.clear();
        satObj.putAll(byId);
        satByTpIndex.clear();
        for (ChlDoc.Obj t : doc.tps) satByTpIndex.put(Integer.valueOf(t.num("Index")),
                idOfIndex.get(Integer.valueOf(t.num("SatIndex"))));
    }

    /** Writes one satellite's new name. */
    public void saveSatelliteName(int satId, String name) {
        ChlDoc.Obj o = satObj.get(Integer.valueOf(satId));
        if (o == null) return;
        String want = Pad.strip(name);
        if (!want.equals(Pad.strip(o.str("Name")))) o.set("Name", want);
    }

    /** Removes a satellite with its transponders and its channels. */
    public void deleteSatellite(int satId) {
        ChlDoc.Obj s = satObj.get(Integer.valueOf(satId));
        if (s == null) return;
        int satIndex = s.num("Index");
        for (ChlDoc.Obj t : new ArrayList<ChlDoc.Obj>(doc.tps)) {
            if (t.num("SatIndex") == satIndex) removeTransponder(t);
        }
        doc.sats.remove(s);
        structureChanged = true;
        satObj.remove(Integer.valueOf(satId));
        if (structureChanged) normalize();
    }

    /** Writes a transponder's new frequency, symbol rate and polarity. */
    public void saveTransponder(int tpId, int freqMHz, int srKsym, int polar) {
        ChlDoc.Obj o = tpObj.get(Integer.valueOf(tpId));
        if (o == null) return;
        if (o.num("Freq") != freqMHz) o.set("Freq", Integer.valueOf(freqMHz));
        if (o.num("SR") != srKsym) o.set("SR", Integer.valueOf(srKsym));
        String want = polarText(polar);
        if (!want.equals(o.str("Pol"))) o.set("Pol", want);
    }

    /** Adds one transponder to a satellite and returns its new id, or -1 when the file cannot. */
    public int addTransponder(int satId, int freqMHz, int srKsym, int polar) {
        ChlDoc.Obj sat = satObj.get(Integer.valueOf(satId));
        if (sat == null) return -1;
        int index = nextTpIndex();
        ChlDoc.Obj template = templateTp(sat.num("Index"));
        Map<String, Object> fields = template == null
                ? new LinkedHashMap<String, Object>() : new LinkedHashMap<String, Object>(template.fields);
        fields.put("Index", Integer.valueOf(index));
        fields.put("SatIndex", Integer.valueOf(sat.num("Index")));
        fields.put("Freq", Integer.valueOf(freqMHz));
        fields.put("SR", Integer.valueOf(srKsym));
        fields.put("Pol", polarText(polar));
        ChlDoc.Obj o = ChlDoc.newRecord("tp", fields);
        doc.tps.add(o);
        structureChanged = true;
        int id = index + 1;
        tpObj.put(Integer.valueOf(id), o);
        tpByIndex.put(Integer.valueOf(index), Integer.valueOf(id));
        satByTpIndex.put(Integer.valueOf(index), Integer.valueOf(satId));
        tps.add(new Transponder(id, satId, freqMHz, srKsym, polar));
        normalize();
        return id;
    }

    /** The highest transponder Index in the file plus one. */
    private int nextTpIndex() {
        int max = -1;
        for (ChlDoc.Obj t : doc.tps) if (t.num("Index") > max) max = t.num("Index");
        return max + 1;
    }

    /** A transponder of that satellite to copy the file's own conventions from. */
    private ChlDoc.Obj templateTp(int satIndex) {
        for (ChlDoc.Obj t : doc.tps) if (t.num("SatIndex") == satIndex) return t;
        return doc.tps.isEmpty() ? null : doc.tps.get(0);
    }

    /** Removes a transponder with its channels. */
    public void deleteTransponder(int tpId) {
        ChlDoc.Obj o = tpObj.get(Integer.valueOf(tpId));
        if (o != null) {
            removeTransponder(o);
            normalize();
        }
    }

    private void removeTransponder(ChlDoc.Obj tp) {
        int tpIndex = tp.num("Index");
        for (ChlDoc.Obj c : new ArrayList<ChlDoc.Obj>(doc.chans)) {
            if (c.num("TPIndex") != tpIndex) continue;
            doc.chans.remove(c);
            structureChanged = true;
            dropEntry(entryOf(c));
            Long id = null;
            for (Map.Entry<Long, ChlDoc.Obj> e : chObj.entrySet()) {
                if (e.getValue() == c) { id = e.getKey(); break; }
            }
            if (id != null) chObj.remove(id);
        }
        doc.tps.remove(tp);
        structureChanged = true;
        Integer id = Integer.valueOf(tpIndex + 1);
        tpObj.remove(id);
        tpByIndex.remove(Integer.valueOf(tpIndex));
        satByTpIndex.remove(Integer.valueOf(tpIndex));
    }

    /**
     * Adds the satellites and transponders of a merge and writes the changed
     * parameters, in one write. Returns how many transponders the file took.
     */
    public int addTransponders(List<Satellite> newSatellites, List<TpEntry> newEntries,
                               List<MergePlan.Change> changes) {
        Map<Integer, Integer> satIdOfPos = new HashMap<Integer, Integer>();
        for (Satellite s : sats) {
            if (s.hasPosition() && !satIdOfPos.containsKey(Integer.valueOf(s.posTenths))) {
                satIdOfPos.put(Integer.valueOf(s.posTenths), Integer.valueOf(s.id));
            }
        }
        for (Satellite s : newSatellites) {
            if (!s.hasPosition()) continue;
            Integer have = satIdOfPos.get(Integer.valueOf(s.posTenths));
            if (have != null) continue;
            int id = addSatellite(s);
            if (id > 0) satIdOfPos.put(Integer.valueOf(s.posTenths), Integer.valueOf(id));
        }
        int added = 0;
        for (TpEntry e : newEntries) {
            Integer sat = satIdOfPos.get(Integer.valueOf(e.posTenths));
            if (sat == null) continue;
            if (addTransponder(sat.intValue(), e.freqMHz, e.srKsym, e.polar) > 0) added++;
        }
        for (MergePlan.Change ch : changes) {
            saveTransponder(ch.tp.id, ch.newFreq, ch.newSr, ch.newPolar);
        }
        return added;
    }

    /** Adds one satellite and returns its id, or -1 when it cannot be added. */
    private int addSatellite(Satellite s) {
        int max = -1;
        for (ChlDoc.Obj o : doc.sats) if (o.num("Index") > max) max = o.num("Index");
        int index = max + 1;
        ChlDoc.Obj template = doc.sats.isEmpty() ? null : doc.sats.get(0);
        Map<String, Object> fields = template == null
                ? new LinkedHashMap<String, Object>() : new LinkedHashMap<String, Object>(template.fields);
        fields.put("Index", Integer.valueOf(index));
        fields.put("Angle", Integer.valueOf(angle(s.posTenths)));
        fields.put("Name", Pad.strip(s.name));
        if (!fields.containsKey("Band")) fields.put("Band", "KU");
        ChlDoc.Obj o = ChlDoc.newRecord("sat", fields);
        doc.sats.add(o);
        structureChanged = true;
        int id = index + 1;
        satObj.put(Integer.valueOf(id), o);
        sats.add(new Satellite(id, Pad.strip(s.name), index, s.posTenths));
        return id;
    }

    /**
     * After a record comes or goes, the numbers of its kind are put back in one run
     * from zero, the way the receiver writes them itself, and everything that names a
     * record by that number is moved with it.
     */
    private void normalize() {
        Map<Integer, Integer> chMoved = new HashMap<Integer, Integer>();
        for (int i = 0; i < doc.chans.size(); i++) {
            ChlDoc.Obj o = doc.chans.get(i);
            int old = o.num("Index");
            if (old != i) {
                chMoved.put(Integer.valueOf(old), Integer.valueOf(i));
                o.set("Index", Integer.valueOf(i));
            }
        }
        if (!chMoved.isEmpty()) remapFavouriteIndexes(chMoved);
        Map<Integer, Integer> tpMoved = new HashMap<Integer, Integer>();
        for (int i = 0; i < doc.tps.size(); i++) {
            ChlDoc.Obj o = doc.tps.get(i);
            int old = o.num("Index");
            if (old != i) {
                tpMoved.put(Integer.valueOf(old), Integer.valueOf(i));
                o.set("Index", Integer.valueOf(i));
            }
        }
        if (!tpMoved.isEmpty()) {
            for (ChlDoc.Obj c : doc.chans) {
                Integer now = tpMoved.get(Integer.valueOf(c.num("TPIndex")));
                if (now != null) c.set("TPIndex", now);
            }
            remapFavouriteTransponders(tpMoved);
            rebuildTransponderMaps();
        }
        Map<Integer, Integer> satMoved = new HashMap<Integer, Integer>();
        for (int i = 0; i < doc.sats.size(); i++) {
            ChlDoc.Obj o = doc.sats.get(i);
            int old = o.num("Index");
            if (old != i) {
                satMoved.put(Integer.valueOf(old), Integer.valueOf(i));
                o.set("Index", Integer.valueOf(i));
            }
        }
        if (!satMoved.isEmpty()) {
            for (ChlDoc.Obj t : doc.tps) {
                Integer now = satMoved.get(Integer.valueOf(t.num("SatIndex")));
                if (now != null) t.set("SatIndex", now);
            }
            rebuildSatelliteIds();
        }
    }

    /** A favourite entry that names a channel by its own number follows the channel. */
    private void remapFavouriteIndexes(Map<Integer, Integer> moved) {
        for (int g = 0; g < favTv.size(); g++) {
            remapList(favTv.get(g), moved, null);
            remapList(favRadio.get(g), moved, null);
        }
        writeFavourites();
    }

    /** A favourite entry names its transponder, so it moves when the transponders are renumbered. */
    private void remapFavouriteTransponders(Map<Integer, Integer> moved) {
        for (int g = 0; g < favTv.size(); g++) {
            remapList(favTv.get(g), null, moved);
            remapList(favRadio.get(g), null, moved);
        }
        writeFavourites();
    }

    private static void remapList(List<String> entries, Map<Integer, Integer> byIndex, Map<Integer, Integer> byTp) {
        for (int i = 0; i < entries.size(); i++) {
            String e = entries.get(i);
            int dash = e.indexOf('-');
            if (byTp != null) {
                if (dash <= 0) continue;
                try {
                    Integer now = byTp.get(Integer.valueOf(Integer.parseInt(e.substring(0, dash))));
                    if (now != null) entries.set(i, now + e.substring(dash));
                } catch (Exception ignored) {
                    // not a transponder entry
                }
                continue;
            }
            if (byIndex != null && dash < 0) {
                try {
                    Integer now = byIndex.get(Integer.valueOf(Integer.parseInt(e.trim())));
                    if (now != null) entries.set(i, String.valueOf(now));
                } catch (Exception ignored) {
                    // not a channel number
                }
            }
        }
    }

    private void rebuildTransponderMaps() {
        tpByIndex.clear();
        satByTpIndex.clear();
        tpObj.clear();
        for (int i = 0; i < doc.tps.size(); i++) {
            ChlDoc.Obj t = doc.tps.get(i);
            int index = t.num("Index");
            int id = index + 1;
            tpByIndex.put(Integer.valueOf(index), Integer.valueOf(id));
            satByTpIndex.put(Integer.valueOf(index), Integer.valueOf(t.num("SatIndex") + 1));
            tpObj.put(Integer.valueOf(id), t);
        }
    }

    public void close() {
    }

    public int channelCount() {
        return chans.size();
    }
}
