package com.programstec.channeleditor.core;

import com.programstec.channeleditor.core.tp.MergePlan;
import com.programstec.channeleditor.core.tp.TpEntry;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The channel list of the "Twin DB" SQLite files: srv_table holds the services,
 * ts_table the transponders, sat_para_table the satellites and grp_table the
 * favourite group names. chan_num and chan_order carry the order the box shows.
 */
public class TwinDb implements ChannelDb {

    private final Sql db;
    private final Map<Long, Integer> numOf = new HashMap<Long, Integer>();
    private final Map<Integer, Integer> satOfTp = new HashMap<Integer, Integer>();
    private boolean hasGroups;
    /** Set when a save removes a service, so the numbering is rebuilt only then. */
    private boolean structureChanged;

    public TwinDb(Sql db) {
        this.db = db;
    }

    /** True when the bytes hold the tables this database writes. */
    public static boolean looksLike(byte[] data) {
        return contains(data, "srv_table") && contains(data, "ts_table") && contains(data, "sat_para_table");
    }

    private static boolean contains(byte[] data, String needle) {
        if (data == null) return false;
        byte[] n = needle.getBytes(java.nio.charset.Charset.forName("US-ASCII"));
        outer:
        for (int i = 0; i + n.length <= data.length; i++) {
            for (int j = 0; j < n.length; j++) if (data[i + j] != n[j]) continue outer;
            return true;
        }
        return false;
    }

    private static int num(String s) {
        if (s == null) return 0;
        try {
            return (int) Double.parseDouble(s.trim());
        } catch (Exception e) {
            try {
                return Integer.parseInt(s.trim());
            } catch (Exception e2) {
                return 0;
            }
        }
    }

    /** True when the table really holds the column, so a file without it still opens. */
    boolean hasColumn(String table, String column) {
        try {
            for (String[] r : db.query("pragma table_info(" + table + ")")) {
                if (r.length > 1 && r[1] != null && r[1].equalsIgnoreCase(column)) return true;
            }
        } catch (IOException ignored) {
        }
        return false;
    }

    public List<Satellite> loadSatellites() {
        List<Satellite> out = new ArrayList<Satellite>();
        try {
            int i = 0;
            for (String[] r : db.query("select db_id, sat_name from sat_para_table order by db_id")) {
                out.add(new Satellite(num(r[0]), r[1] == null ? "" : r[1], i++));
            }
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
        return out;
    }

    public List<Transponder> loadTransponders() {
        List<Transponder> out = new ArrayList<Transponder>();
        satOfTp.clear();
        try {
            for (String[] r : db.query("select db_id, db_sat_para_id, freq, symb, polar"
                    + " from ts_table order by db_id")) {
                int id = num(r[0]);
                int sat = num(r[1]);
                satOfTp.put(id, sat);
                out.add(new Transponder(id, sat, num(r[2]) / 1000, num(r[3]) / 1000, num(r[4])));
            }
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
        return out;
    }

    public List<String> loadFavoriteNames() {
        List<String> out = new ArrayList<String>();
        try {
            for (String[] r : db.query("select name from grp_table order by db_id")) {
                out.add(r[0] == null ? "" : r[0]);
            }
            hasGroups = !out.isEmpty();
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
        return out;
    }

    public List<Channel> loadChannels() {
        List<Channel> out = new ArrayList<Channel>();
        numOf.clear();
        Map<Long, Integer> favBits = new HashMap<Long, Integer>();
        try {
            try {
                for (String[] r : db.query("select db_srv_id, db_grp_id from grp_map_table")) {
                    long srv = num(r[0]);
                    int group = num(r[1]);
                    if (group < 1) continue;
                    Integer bits = favBits.get(srv);
                    favBits.put(srv, (bits == null ? 0 : bits) | (1 << (group - 1)));
                }
            } catch (IOException ignored) {
            }
            int[] next = new int[2];
            boolean hasCa = hasColumn("srv_table", "ca_systems");
            boolean hasHd = hasColumn("srv_table", "hd");
            boolean hasSid = hasColumn("srv_table", "service_id");
            boolean hasVid = hasColumn("srv_table", "vid_pid");
            boolean hasPmt = hasColumn("srv_table", "pmt_pid");
            for (String[] r : db.query("select db_id, name, service_type, chan_num, db_ts_id,"
                    + " scrambled_flag," + (hasCa ? " ca_systems" : " ''") + ", vid_fmt," + (hasHd ? " hd" : " 0") + ", favor"
                    + (hasSid ? ", service_id" : ", -1") + (hasVid ? ", vid_pid" : ", -1")
                    + (hasPmt ? ", pmt_pid" : ", -1")
                    + " from srv_table order by chan_num, db_id")) {
                Channel c = new Channel();
                c.id = num(r[0]);
                c.name = r[1] == null ? "" : r[1];
                c.rawName = null;
                c.type = num(r[2]) == 2 ? ChannelStore.RADIO : ChannelStore.TV;
                numOf.put(c.id, num(r[3]));
                c.tpId = num(r[4]);
                Integer sat = satOfTp.get(c.tpId);
                c.satId = sat == null ? -1 : sat;
                int scrambled = num(r[5]);
                boolean ca = r[6] != null && r[6].trim().length() > 0;
                c.cas = scrambled != 0 || ca ? 1 : 0;
                int fmt = num(r[7]);
                c.hd = num(r[8]) != 0 || fmt == 27 || fmt == 36 ? 1 : 0;
                Integer bits = favBits.get(c.id);
                c.fav = bits == null ? num(r[9]) : bits;
                c.renamed = 0;
                c.sid = hasSid && r[10] != null ? num(r[10]) : Channel.NO_ID;
                c.videoPid = hasVid && r[11] != null ? num(r[11]) : Channel.NO_ID;
                c.pmtPid = hasPmt && r[12] != null ? num(r[12]) : Channel.NO_ID;
                c.idx = next[c.type]++;
                out.add(c);
            }
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
        return out;
    }

    public void save(List<Channel> channels, List<Long> deletedIds) {
        try {
            Set<Long> gone = new HashSet<Long>(deletedIds);
            if (!deletedIds.isEmpty()) structureChanged = true;
            for (Long id : deletedIds) {
                String[] arg = {String.valueOf(id)};
                db.update("delete from srv_table where db_id=?", arg);
                try {
                    db.update("delete from grp_map_table where db_srv_id=?", arg);
                } catch (IOException ignored) {
                }
            }
            for (Channel c : channels) {
                if (gone.contains(c.id)) continue;
                if (c.dirtyName) {
                    db.update("update srv_table set name=? where db_id=?",
                            c.name == null ? "" : c.name, String.valueOf(c.id));
                }
                if (c.dirtyFav) syncFavourites(c);
            }
            if (structureChanged) renumber(channels, gone);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    /**
     * The box numbers every service in one run: TV first, then radio. Run only
     * after an edit removed a service; a file whose numbering is its own keeps it.
     */
    private void renumber(List<Channel> channels, Set<Long> gone) throws IOException {
        int next = 1;
        for (int type = 0; type < 2; type++) {
            for (Channel c : channels) {
                if (c.type != type || gone.contains(c.id)) continue;
                int want = next++;
                Integer have = numOf.get(c.id);
                if (have != null && have == want) continue;
                String[] args = {String.valueOf(want), String.valueOf(want), String.valueOf(c.id)};
                db.update("update srv_table set chan_num=?, chan_order=? where db_id=?", args);
                numOf.put(c.id, want);
            }
        }
    }

    private void syncFavourites(Channel c) throws IOException {
        try {
            String[] prog = {String.valueOf(c.id)};
            Set<Integer> wanted = new HashSet<Integer>();
            for (int g = 0; g < 31; g++) if ((c.fav & (1 << g)) != 0) wanted.add(g + 1);
            List<String[]> rows = db.query("select db_id, db_grp_id from grp_map_table where db_srv_id=?", prog);
            Map<Integer, Long> have = new HashMap<Integer, Long>();
            for (String[] r : rows) have.put(num(r[1]), (long) num(r[0]));
            for (Map.Entry<Integer, Long> e : have.entrySet()) {
                if (wanted.contains(e.getKey())) continue;
                db.update("delete from grp_map_table where db_id=?", String.valueOf(e.getValue()));
            }
            for (Integer group : wanted) {
                if (have.containsKey(group)) continue;
                db.update("insert into grp_map_table (db_srv_id, db_grp_id, service_type) values (?,?,?)",
                        String.valueOf(c.id), String.valueOf(group), String.valueOf(c.type == ChannelStore.RADIO ? 2 : 1));
            }
        } catch (IOException ignored) {
        }
    }

    public List<Long> loadFavouriteOrder(int group) {
        List<Long> out = new ArrayList<Long>();
        try {
            for (String[] r : db.query("select db_srv_id from grp_map_table where db_grp_id=? order by db_id",
                    String.valueOf(group + 1))) {
                out.add((long) num(r[0]));
            }
        } catch (IOException ignored) {
        }
        return out;
    }

    public void setFavouriteOrder(int group, List<Long> ids) {
        try {
            // The order inside a group is the db_id order of its rows. New ids are
            // handed out above every id in the table, so no row collides on the way.
            long base = 1;
            for (String[] r : db.query("select max(db_id) from grp_map_table")) {
                long top = num(r[0]);
                if (top >= base) base = top + 1;
            }
            long next = base;
            for (Long id : ids) {
                List<String[]> rows = db.query(
                        "select db_id from grp_map_table where db_grp_id=? and db_srv_id=?",
                        String.valueOf(group + 1), String.valueOf(id));
                if (rows.isEmpty()) continue;
                db.update("update grp_map_table set db_id=? where db_id=?",
                        String.valueOf(next), rows.get(0)[0]);
                next++;
            }
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    public boolean canEditFavouriteGroups() {
        return false;
    }

    public void setFavouriteGroups(int[] newOrder, List<String> names) {
    }

    public boolean canAddTransponders() { return true; }

    public int addTransponders(List<Satellite> newSatellites, List<TpEntry> newEntries,
                               List<MergePlan.Change> changes) {
        int added = 0;
        try {
            java.util.Map<Integer, Integer> satIdOfPos = new java.util.HashMap<Integer, Integer>();
            for (Satellite s : loadSatellites()) {
                if (s.hasPosition() && !satIdOfPos.containsKey(Integer.valueOf(s.posTenths))) {
                    satIdOfPos.put(Integer.valueOf(s.posTenths), Integer.valueOf(s.id));
                }
            }
            for (TpEntry e : newEntries) {
                Integer sat = satIdOfPos.get(Integer.valueOf(e.posTenths));
                if (sat == null) continue;
                db.update("insert into ts_table (db_sat_para_id, freq, symb, polar) values (?, ?, ?, ?)",
                        String.valueOf(sat), String.valueOf(e.freqMHz * 1000),
                        String.valueOf(e.srKsym * 1000), String.valueOf(e.polar));
                added++;
            }
            for (MergePlan.Change ch : changes) {
                db.update("update ts_table set freq=?, symb=?, polar=? where db_id=?",
                        String.valueOf(ch.newFreq * 1000), String.valueOf(ch.newSr * 1000),
                        String.valueOf(ch.newPolar), String.valueOf(ch.tp.id));
            }
            return added;
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    public void close() {
        db.close();
    }
}
