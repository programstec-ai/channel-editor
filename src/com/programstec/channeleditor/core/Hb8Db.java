package com.programstec.channeleditor.core;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The channel list of a Hello Box 8 preset file, edited in memory and written
 * back into the same record layout.
 */
public class Hb8Db implements ChannelDb {

    /** One satellite block: its record, its transponder records and its channel records. */
    private static final class Block {
        int id;
        String name;
        Hb8.Rec satRec;
        final List<Hb8.Rec> tps = new ArrayList<Hb8.Rec>();
        final List<Hb8.Rec> chs = new ArrayList<Hb8.Rec>();
    }

    private final Hb8.Doc doc;
    private final List<Block> blocks = new ArrayList<Block>();
    private final Map<Long, Hb8.Rec> recById = new LinkedHashMap<Long, Hb8.Rec>();
    private final Map<Long, Integer> satOf = new HashMap<Long, Integer>();
    private final Map<Long, Integer> typeOf = new HashMap<Long, Integer>();
    private final Map<Hb8.Rec, Integer> blockOfRec = new java.util.IdentityHashMap<Hb8.Rec, Integer>();

    public Hb8Db(Hb8.Doc doc) {
        this.doc = doc;
        parse();
    }

    private void parse() {
        blocks.clear();
        recById.clear();
        satOf.clear();
        typeOf.clear();
        if (doc.recs.size() < 2) return;
        Block cur = null;
        for (int i = 2; i < doc.recs.size(); i++) {
            Hb8.Rec r = doc.recs.get(i);
            if (r.isSatellite()) {
                cur = new Block();
                cur.id = blocks.size() + 1;
                cur.satRec = r;
                String n = r.first();
                cur.name = n.startsWith("*") ? n.substring(1) : n;
                blocks.add(cur);
            } else if (cur == null) {
                continue;
            } else if (r.isTransponder()) {
                cur.tps.add(r);
            } else {
                cur.chs.add(r);
                blockOfRec.put(r, blocks.size() - 1);
            }
        }
    }

    private static int num(String s) {
        try {
            return Integer.parseInt(s.trim());
        } catch (Exception e) {
            return 0;
        }
    }

    public static boolean isRadio(int sType) {
        return sType == 2 || sType == 10;
    }

    public static boolean isHd(int sType) {
        return sType == 17 || sType == 25 || sType == 27 || sType == 31;
    }

    public List<Satellite> loadSatellites() {
        List<Satellite> out = new ArrayList<Satellite>();
        for (Block b : blocks) out.add(new Satellite(b.id, b.name, b.id));
        return out;
    }

    public List<Transponder> loadTransponders() {
        List<Transponder> out = new ArrayList<Transponder>();
        int id = 1;
        for (Block b : blocks) {
            Map<String, Integer> seen = new LinkedHashMap<String, Integer>();
            for (Hb8.Rec r : b.chs) {
                String key = r.get(Hb8.CH_FREQ) + "/" + r.get(Hb8.CH_SYM) + "/" + r.get(Hb8.CH_POL);
                if (seen.containsKey(key)) continue;
                seen.put(key, id);
                out.add(new Transponder(id, b.id, num(r.get(Hb8.CH_FREQ)), num(r.get(Hb8.CH_SYM)),
                        polarOf(r.get(Hb8.CH_POL))));
                id++;
            }
        }
        return out;
    }

    private static int polarOf(String s) {
        String p = s == null ? "" : s.trim().toUpperCase();
        if (p.startsWith("V")) return 1;
        if (p.startsWith("R")) return 3;
        return 0;
    }

    public List<String> loadFavoriteNames() {
        List<String> out = new ArrayList<String>();
        for (int i = 0; i < 8; i++) out.add("");
        return out;
    }

    public List<Channel> loadChannels() {
        List<Channel> out = new ArrayList<Channel>();
        int[] next = new int[2];
        long id = 1;
        for (Block b : blocks) {
            Map<String, Integer> tpIds = new HashMap<String, Integer>();
            int tpId = 1;
            for (Block other : blocks) {
                if (other == b) break;
                java.util.Set<String> s = new java.util.HashSet<String>();
                for (Hb8.Rec r : other.chs) {
                    s.add(r.get(Hb8.CH_FREQ) + "/" + r.get(Hb8.CH_SYM) + "/" + r.get(Hb8.CH_POL));
                }
                tpId += s.size();
            }
            for (Hb8.Rec r : b.chs) {
                String key = r.get(Hb8.CH_FREQ) + "/" + r.get(Hb8.CH_SYM) + "/" + r.get(Hb8.CH_POL);
                Integer known = tpIds.get(key);
                if (known == null) {
                    tpIds.put(key, tpId);
                    known = tpId;
                    tpId++;
                }
                Channel c = new Channel();
                c.id = id;
                c.type = isRadio(num(r.get(Hb8.CH_S_TYPE))) ? ChannelStore.RADIO : ChannelStore.TV;
                c.tpId = known;
                c.satId = b.id;
                c.name = r.get(Hb8.CH_NAME);
                c.rawName = null;
                c.cas = "1".equals(r.get(Hb8.CH_SCRAMBLED).trim()) ? 1 : 0;
                c.hd = isHd(num(r.get(Hb8.CH_S_TYPE))) ? 1 : 0;
                c.fav = num(r.get(Hb8.CH_FAV));
                c.renamed = 0;
                c.idx = next[c.type]++;
                out.add(c);
                recById.put(c.id, r);
                satOf.put(c.id, b.id);
                typeOf.put(c.id, c.type);
                id++;
            }
        }
        return out;
    }

    /** Writes the edited list back into the record layout. */
    public void save(List<Channel> channels, List<Long> deletedIds) {
        Map<Long, Channel> byId = new HashMap<Long, Channel>();
        for (Channel c : channels) byId.put(c.id, c);
        java.util.Set<Long> gone = new java.util.HashSet<Long>(deletedIds);

        for (Block b : blocks) {
            List<Hb8.Rec> kept = new ArrayList<Hb8.Rec>();
            for (Hb8.Rec r : b.chs) {
                Long id = idOf(r);
                if (id != null && gone.contains(id)) continue;
                kept.add(r);
            }
            // keep each satellite's own block, but follow the order the list now has
            int n = kept.size();
            Hb8.Rec[] result = new Hb8.Rec[n];
            List<Integer> tvSlots = new ArrayList<Integer>();
            List<Integer> radioSlots = new ArrayList<Integer>();
            List<Channel> tv = new ArrayList<Channel>();
            List<Channel> radio = new ArrayList<Channel>();
            for (int i = 0; i < n; i++) {
                Hb8.Rec r = kept.get(i);
                Long id = idOf(r);
                Channel c = id == null ? null : byId.get(id);
                if (c == null) {
                    result[i] = r;
                } else if (c.type == ChannelStore.RADIO) {
                    radioSlots.add(i);
                    radio.add(c);
                } else {
                    tvSlots.add(i);
                    tv.add(c);
                }
            }
            sortByIndex(tv);
            sortByIndex(radio);
            for (int i = 0; i < tvSlots.size() && i < tv.size(); i++) {
                result[tvSlots.get(i)] = recById.get(tv.get(i).id);
            }
            for (int i = 0; i < radioSlots.size() && i < radio.size(); i++) {
                result[radioSlots.get(i)] = recById.get(radio.get(i).id);
            }
            List<Hb8.Rec> ordered = new ArrayList<Hb8.Rec>();
            for (Hb8.Rec r : result) if (r != null) ordered.add(r);
            b.chs.clear();
            b.chs.addAll(ordered);
        }

        for (Channel c : channels) {
            Hb8.Rec r = recById.get(c.id);
            if (r == null) continue;
            r.set(Hb8.CH_NAME, c.name == null ? "" : c.name);
            if (r.fields.size() > Hb8.CH_FAV) r.set(Hb8.CH_FAV, String.valueOf(c.fav));
        }

        boolean moved = false;
        for (Channel c : channels) if (c.dirtyIdx) moved = true;
        rebuild();
        if (moved) renumberLogic();
    }

    /**
     * The box numbers channels per type in record order (logic_num), so a moved
     * channel takes its new number and the ones it passed shift by one.
     */
    private void renumberLogic() {
        int[] pos = new int[2];
        for (Hb8.Rec r : doc.recs) {
            if (r.isSatellite() || r.isTransponder()) continue;
            int t = isRadio(num(r.get(Hb8.CH_S_TYPE))) ? 1 : 0;
            pos[t]++;
            String want = String.valueOf(pos[t]);
            if (!want.equals(r.get(Hb8.CH_LOGIC).trim())) r.set(Hb8.CH_LOGIC, want);
        }
    }

    private static void sortByIndex(List<Channel> list) {
        java.util.Collections.sort(list, new java.util.Comparator<Channel>() {
            public int compare(Channel a, Channel b) {
                if (a.idx != b.idx) return a.idx < b.idx ? -1 : 1;
                return a.id < b.id ? -1 : (a.id == b.id ? 0 : 1);
            }
        });
    }

    private Long idOf(Hb8.Rec r) {
        for (Map.Entry<Long, Hb8.Rec> e : recById.entrySet()) {
            if (e.getValue() == r) return e.getKey();
        }
        return null;
    }

    /** Puts the reordered channel records back where their block had them. */
    private void rebuild() {
        Map<Integer, java.util.ArrayDeque<Hb8.Rec>> queues = new HashMap<Integer, java.util.ArrayDeque<Hb8.Rec>>();
        for (int i = 0; i < blocks.size(); i++) {
            queues.put(i, new java.util.ArrayDeque<Hb8.Rec>(blocks.get(i).chs));
        }
        List<Hb8.Rec> out = new ArrayList<Hb8.Rec>(doc.recs.size());
        for (Hb8.Rec r : doc.recs) {
            Integer b = blockOfRec.get(r);
            if (b == null) {
                out.add(r);
                continue;
            }
            java.util.ArrayDeque<Hb8.Rec> q = queues.get(b);
            if (q != null && !q.isEmpty()) out.add(q.poll());
        }
        doc.recs.clear();
        doc.recs.addAll(out);
    }

    /** The bytes that go into the file, before compression. */
    public byte[] toRaw() {
        return doc.serialize();
    }

    public List<Long> loadFavouriteOrder(int group) {
        return new ArrayList<Long>();
    }

    public void setFavouriteOrder(int group, List<Long> ids) {
    }

    /** The file keeps a favourite bit per group but no group names and no group order. */
    public boolean canEditFavouriteGroups() {
        return false;
    }

    public void setFavouriteGroups(int[] newOrder, List<String> names) {
    }

    public void close() {
    }
}
