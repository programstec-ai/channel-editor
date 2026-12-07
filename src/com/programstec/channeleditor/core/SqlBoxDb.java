package com.programstec.channeleditor.core;

import com.programstec.channeleditor.core.tp.MergePlan;
import com.programstec.channeleditor.core.tp.TpEntry;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The channel list of the SQLite box files that serve the Hero V3, the StarNet
 * 4000 Twin Plus and the StarNet 5000: rows of program_table ordered by
 * disp_order, favourites kept as rows of fav_prog_table.
 */
public class SqlBoxDb implements ChannelDb {

    private final Sql db;
    private final Map<Long, Integer> dispOf = new HashMap<Long, Integer>();
    private final Map<Integer, Integer> satOfTp = new HashMap<Integer, Integer>();
    private final Set<Integer> knownTp = new HashSet<Integer>();

    public SqlBoxDb(Sql db) {
        this.db = db;
    }

    /** True when the bytes hold the tables this box family writes. */
    public static boolean looksLike(byte[] data) {
        return contains(data, "program_table") && contains(data, "satellite_transponder_table");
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
            return Integer.parseInt(s.trim());
        } catch (Exception e) {
            return 0;
        }
    }

    private static int polar(String s) {
        String p = s == null ? "" : s.trim();
        if ("1".equals(p)) return 1;
        if ("2".equals(p)) return 3;
        return 0;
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
            boolean hasAngle = hasColumn("satellite_table", "angle");
            boolean hasDir = hasColumn("satellite_table", "sat_dir");
            List<String[]> rows = db.query(
                    "select id, name" + (hasAngle ? ", angle" : ", 0") + (hasDir ? ", sat_dir" : ", 0")
                            + " from satellite_table order by disp_order, id");
            int i = 0;
            for (String[] r : rows) {
                out.add(new Satellite(num(r[0]), Pad.strip(r[1]), i, position(r[2], r[3])));
                i++;
            }
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
        return out;
    }

    /** angle is tenths of a degree and sat_dir says which side of zero it is on. */
    static int position(String angle, String dir) {
        int a = num(angle);
        if (a <= 0 || a > 1800) return Satellite.NO_POSITION;
        return "1".equals(dir == null ? "" : dir.trim()) ? -a : a;
    }

    public List<Transponder> loadTransponders() {
        List<Transponder> out = new ArrayList<Transponder>();
        satOfTp.clear();
        knownTp.clear();
        try {
            List<String[]> rows = db.query("select id, sat_id, freq, sym_rate, pol from satellite_transponder_table"
                    + " order by disp_order, id");
            for (String[] r : rows) {
                int id = num(r[0]);
                int sat = num(r[1]);
                satOfTp.put(id, sat);
                knownTp.add(id);
                out.add(new Transponder(id, sat, num(r[2]), num(r[3]), polar(r[4])));
            }
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
        return out;
    }

    public List<String> loadFavoriteNames() {
        List<String> out = new ArrayList<String>();
        try {
            for (String[] r : db.query("select fav_name from fav_name_table order by id")) {
                out.add(Pad.strip(r[0]));
            }
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
        return out;
    }

    public List<Channel> loadChannels() {
        List<Channel> out = new ArrayList<Channel>();
        dispOf.clear();
        Map<Long, Integer> favBits = new HashMap<Long, Integer>();
        try {
            for (String[] r : db.query("select prog_id, fav_group_id from fav_prog_table")) {
                long prog = num(r[0]);
                int group = num(r[1]);
                if (group < 1) continue;
                Integer bits = favBits.get(prog);
                favBits.put(prog, (bits == null ? 0 : bits) | (1 << (group - 1)));
            }
            boolean hasSid = hasColumn("program_table", "service_id");
            boolean hasVid = hasColumn("program_table", "vid_pid");
            boolean hasPmt = hasColumn("program_table", "pmt_pid");
            List<String[]> rows = db.query("select id, tp_id, name, tv_type, disp_order, video_height,"
                    + " ca_systemid_list, ecm_index"
                    + (hasSid ? ", service_id" : ", -1") + (hasVid ? ", vid_pid" : ", -1")
                    + (hasPmt ? ", pmt_pid" : ", -1")
                    + " from program_table order by disp_order, id");
            int[] next = new int[2];
            for (String[] r : rows) {
                Channel c = new Channel();
                c.id = num(r[0]);
                c.tpId = num(r[1]);
                c.name = Pad.strip(r[2]);
                c.rawName = null;
                c.type = num(r[3]) == 1 ? ChannelStore.RADIO : ChannelStore.TV;
                int disp = num(r[4]);
                dispOf.put(c.id, disp);
                c.hd = num(r[5]) >= 720 ? 1 : 0;
                c.cas = (r[6] != null && r[6].length() > 0) || num(r[7]) > 0 ? 1 : 0;
                Integer bits = favBits.get(c.id);
                c.fav = bits == null ? 0 : bits;
                c.renamed = 0;
                c.idx = next[c.type]++;
                Integer sat = satOfTp.get(c.tpId);
                c.satId = sat == null ? 0 : sat;
                c.sid = hasSid && r[8] != null ? num(r[8]) : Channel.NO_ID;
                c.videoPid = hasVid && r[9] != null ? num(r[9]) : Channel.NO_ID;
                c.pmtPid = hasPmt && r[10] != null ? num(r[10]) : Channel.NO_ID;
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
            for (Long id : deletedIds) {
                String[] arg = {String.valueOf(id)};
                db.update("delete from program_table where id=?", arg);
                db.update("delete from sat_program_mapping_table where program_id=?", arg);
                db.update("delete from audio_table where prog_id=?", arg);
                db.update("delete from subtitle_table where prog_id=?", arg);
                db.update("delete from fav_prog_table where prog_id=?", arg);
                db.update("delete from timer_info_table where prog_id=?", arg);
            }
            for (Channel c : channels) {
                if (gone.contains(c.id)) continue;
                if (c.dirtyName) {
                    db.update("update program_table set name=? where id=?",
                            Pad.strip(c.name), String.valueOf(c.id));
                }
                if (c.dirtyFav) syncFavourites(c);
            }
            for (int type = 0; type < 2; type++) {
                List<Channel> list = new ArrayList<Channel>();
                for (Channel c : channels) if (c.type == type && !gone.contains(c.id)) list.add(c);
                if (list.isEmpty()) continue;
                List<Integer> values = new ArrayList<Integer>();
                boolean inOrder = true;
                int last = Integer.MIN_VALUE;
                for (Channel c : list) {
                    Integer d = dispOf.get(c.id);
                    if (d == null) continue;
                    values.add(d);
                    if (d < last) inOrder = false;
                    last = d;
                }
                if (inOrder) continue;
                Collections.sort(values);
                if (values.size() != list.size()) continue;
                for (int i = 0; i < list.size(); i++) {
                    Channel c = list.get(i);
                    int want = values.get(i);
                    Integer have = dispOf.get(c.id);
                    if (have != null && have == want) continue;
                    db.update("update program_table set disp_order=? where id=?",
                            String.valueOf(want), String.valueOf(c.id));
                    dispOf.put(c.id, want);
                }
            }
            applyFavouriteOrders();
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    /** Makes fav_prog_table hold exactly the groups the channel is marked with. */
    private void syncFavourites(Channel c) throws IOException {
        String[] prog = {String.valueOf(c.id)};
        Set<Integer> wanted = new HashSet<Integer>();
        for (int g = 0; g < 31; g++) if ((c.fav & (1 << g)) != 0) wanted.add(g + 1);
        List<String[]> rows = db.query("select id, fav_group_id from fav_prog_table where prog_id=?", prog);
        Map<Integer, Long> have = new HashMap<Integer, Long>();
        for (String[] r : rows) have.put(num(r[1]), (long) num(r[0]));
        for (Map.Entry<Integer, Long> e : have.entrySet()) {
            if (wanted.contains(e.getKey())) continue;
            db.update("delete from fav_prog_table where id=?", String.valueOf(e.getValue()));
        }
        for (Integer group : wanted) {
            if (have.containsKey(group)) continue;
            List<String[]> max = db.query("select ifnull(max(disp_order), 0) from fav_prog_table where fav_group_id=?",
                    String.valueOf(group));
            int next = max.isEmpty() ? 1 : num(max.get(0)[0]) + 1;
            db.update("insert into fav_prog_table (prog_id, fav_group_id, disp_order, tv_type) values (?,?,?,?)",
                    String.valueOf(c.id), String.valueOf(group), String.valueOf(next),
                    String.valueOf(c.type));
        }
        db.update("update program_table set fav=? where id=?", String.valueOf(wanted.size()), String.valueOf(c.id));
    }

    public List<Long> loadFavouriteOrder(int group) {
        List<Long> out = new ArrayList<Long>();
        try {
            for (String[] r : db.query("select prog_id from fav_prog_table where fav_group_id=?"
                    + " order by disp_order, id", String.valueOf(group + 1))) {
                out.add((long) num(r[0]));
            }
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
        return out;
    }

    private final Map<Integer, List<Long>> pendingFavOrder = new HashMap<Integer, List<Long>>();

    public void setFavouriteOrder(int group, List<Long> ids) {
        pendingFavOrder.put(group, new ArrayList<Long>(ids));
    }

    public boolean canEditFavouriteGroups() {
        return true;
    }

    /** Moves whole groups by renumbering their ids in fav_prog_table and their names in fav_name_table. */
    public void setFavouriteGroups(int[] newOrder, List<String> names) {
        try {
            int n = newOrder.length;
            int[] newPos = new int[n];
            for (int i = 0; i < n; i++) newPos[newOrder[i]] = i;
            for (int old = 0; old < n; old++) {
                db.update("update fav_prog_table set fav_group_id=? where fav_group_id=?",
                        String.valueOf(1000 + old + 1), String.valueOf(old + 1));
            }
            for (int old = 0; old < n; old++) {
                db.update("update fav_prog_table set fav_group_id=? where fav_group_id=?",
                        String.valueOf(newPos[old] + 1), String.valueOf(1000 + old + 1));
            }
            for (int i = 0; i < n && i < names.size(); i++) {
                db.update("update fav_name_table set fav_name=? where id=?", names.get(i), String.valueOf(i + 1));
            }
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    private void applyFavouriteOrders() {
        try {
            for (Map.Entry<Integer, List<Long>> e : pendingFavOrder.entrySet()) {
                List<Long> ids = e.getValue();
                for (int i = 0; i < ids.size(); i++) {
                    db.update("update fav_prog_table set disp_order=? where prog_id=? and fav_group_id=?",
                            String.valueOf(i + 1), String.valueOf(ids.get(i)), String.valueOf(e.getKey() + 1));
                }
            }
            pendingFavOrder.clear();
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    public boolean canAddTransponders() { return true; }

    public boolean canAddSatellites() { return true; }

    public boolean canEditSatellites() { return true; }

    public void saveSatelliteOrder(List<Satellite> ordered) {
        try {
            for (int i = 0; i < ordered.size(); i++) {
                db.update("update satellite_table set disp_order=? where id=?",
                        String.valueOf(i), String.valueOf(ordered.get(i).id));
            }
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    public boolean canEditTransponders() { return true; }

    public boolean canDeleteTransponders() { return true; }

    /** This format keeps no polarity for a transponder, so only the two numbers are written. */
    public void saveTransponder(int tpId, int freqMHz, int srKsym, int polar) {
        try {
            db.update("update satellite_transponder_table set freq=?, sym_rate=? where id=?",
                    String.valueOf(freqMHz), String.valueOf(srKsym), String.valueOf(tpId));
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    public void deleteTransponder(int tpId) {
        String id = String.valueOf(tpId);
        try {
            String inPrograms = "(select id from program_table where tp_id=" + id + ")";
            db.update("delete from audio_table where prog_id in " + inPrograms);
            db.update("delete from subtitle_table where prog_id in " + inPrograms);
            db.update("delete from fav_prog_table where prog_id in " + inPrograms);
            db.update("delete from timer_info_table where prog_id in " + inPrograms);
            db.update("delete from sat_program_mapping_table where program_id in " + inPrograms);
            db.update("delete from program_table where tp_id=" + id);
            db.update("delete from satellite_transponder_table where id=" + id);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    public void saveSatelliteName(int satId, String name) {
        try {
            db.update("update satellite_table set name=? where id=?",
                    name == null ? "" : name, String.valueOf(satId));
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    public int addTransponders(List<Satellite> newSatellites, List<TpEntry> newEntries,
                               List<MergePlan.Change> changes) {
        int added = 0;
        try {
            Map<Integer, Integer> idOfPos = new HashMap<Integer, Integer>();
            int disp = 0;
            for (Satellite s : loadSatellites()) {
                if (s.hasPosition() && !idOfPos.containsKey(Integer.valueOf(s.posTenths))) {
                    idOfPos.put(Integer.valueOf(s.posTenths), Integer.valueOf(s.id));
                }
                disp++;
            }
            for (Satellite s : newSatellites) {
                if (idOfPos.containsKey(Integer.valueOf(s.posTenths))) continue;
                int angle = Math.abs(s.posTenths);
                db.update("insert into satellite_table (disp_order, name, angle, sat_dir) values (?, ?, ?, ?)",
                        String.valueOf(disp), s.name == null ? "" : s.name, String.valueOf(angle),
                        s.posTenths < 0 ? "1" : "0");
                int id = lastId();
                if (id > 0) {
                    idOfPos.put(Integer.valueOf(s.posTenths), Integer.valueOf(id));
                    disp++;
                }
            }
            for (TpEntry e : newEntries) {
                Integer sat = idOfPos.get(Integer.valueOf(e.posTenths));
                if (sat == null) continue;
                db.update("insert into satellite_transponder_table (sat_id, disp_order, freq, sym_rate, pol)"
                                + " values (?, ?, ?, ?, ?)",
                        String.valueOf(sat), "0", String.valueOf(e.freqMHz), String.valueOf(e.srKsym),
                        String.valueOf(pol(e.polar)));
                added++;
            }
            for (MergePlan.Change ch : changes) {
                db.update("update satellite_transponder_table set freq=?, sym_rate=?, pol=? where id=?",
                        String.valueOf(ch.newFreq), String.valueOf(ch.newSr), String.valueOf(pol(ch.newPolar)),
                        String.valueOf(ch.tp.id));
            }
            return added;
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    private int lastId() throws IOException {
        List<String[]> rows = db.query("select last_insert_rowid()");
        if (rows.isEmpty() || rows.get(0).length == 0) return -1;
        return num(rows.get(0)[0]);
    }

    private static int pol(int polar) {
        if (polar == 1) return 1;
        if (polar == 3) return 2;
        return 0;
    }

    public void close() {
        db.close();
    }
}
