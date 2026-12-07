package com.programstec.channeleditor.test;

import com.programstec.channeleditor.core.Channel;
import com.programstec.channeleditor.core.ChannelDb;
import com.programstec.channeleditor.core.DvbText;
import com.programstec.channeleditor.core.Satellite;
import com.programstec.channeleditor.core.Transponder;
import com.programstec.channeleditor.core.tp.MergePlan;
import com.programstec.channeleditor.core.tp.TpEntry;

import java.nio.charset.Charset;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

/** Same queries as AndroidChannelDb, on the JVM, so the real file can be edited in tests. */
public class JdbcChannelDb implements ChannelDb {

    private boolean hasLockSkip;
    private static final Charset UTF8 = Charset.forName("UTF-8");
    private final Connection cn;

    public JdbcChannelDb(String path) throws Exception {
        Class.forName("org.sqlite.JDBC");
        cn = DriverManager.getConnection("jdbc:sqlite:" + path);
    }

    private boolean hasColumn(String table, String column) {
        try {
            Statement st = cn.createStatement();
            ResultSet rs = st.executeQuery("pragma table_info(" + table + ")");
            while (rs.next()) {
                String name = rs.getString(2);
                if (name != null && name.equalsIgnoreCase(column)) { rs.close(); st.close(); return true; }
            }
            rs.close();
            st.close();
        } catch (Exception ignored) {
        }
        return false;
    }

    public List<Channel> loadChannels() {
        List<Channel> out = new ArrayList<Channel>();
        boolean hasSid = hasColumn("_svcInfo", "svc_id");
        boolean hasVid = hasColumn("_svcInfo", "svc_video_pid");
        boolean hasAud = hasColumn("_svcInfo", "svc_audio_pid");
        boolean hasPmt = hasColumn("_svcInfo", "svc_pmt_pid");
        boolean hasSkip = hasColumn("_svcInfo", "svc_is_skip");
        boolean hasLock = hasColumn("_svcInfo", "svc_is_lock");
        hasLockSkip = hasSkip && hasLock;
        try {
            Statement st = cn.createStatement();
            ResultSet rs = st.executeQuery(
                    "select id, svc_idx, svc_type, svc_tp_index, svc_name, svc_is_cas, svc_is_hd,"
                            + " svc_favorite_index, svc_is_renamed"
                            + (hasSid ? ", svc_id" : ", 0") + (hasVid ? ", svc_video_pid" : ", -1")
                            + (hasAud ? ", svc_audio_pid" : ", -1") + (hasPmt ? ", svc_pmt_pid" : ", -1")
                            + (hasSkip ? ", svc_is_skip" : ", 0") + (hasLock ? ", svc_is_lock" : ", 0")
                            + " from _svcInfo");
            while (rs.next()) {
                Channel ch = new Channel();
                ch.id = rs.getLong(1);
                ch.idx = rs.getInt(2);
                ch.type = rs.getInt(3);
                ch.tpId = rs.getInt(4);
                ch.rawName = rs.getBytes(5);
                ch.name = DvbText.decode(ch.rawName);
                ch.cas = rs.getInt(6);
                ch.hd = rs.getInt(7);
                ch.fav = rs.getInt(8);
                ch.renamed = rs.getInt(9);
                ch.sid = hasSid ? rs.getInt(10) : Channel.NO_ID;
                ch.videoPid = hasVid ? rs.getInt(11) : Channel.NO_ID;
                ch.audioPid = hasAud ? rs.getInt(12) : Channel.NO_ID;
                ch.pmtPid = hasPmt ? rs.getInt(13) : Channel.NO_ID;
                ch.skip = rs.getInt(14);
                ch.lock = rs.getInt(15);
                out.add(ch);
            }
            rs.close();
            st.close();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        return out;
    }

    public List<Satellite> loadSatellites() {
        List<Satellite> out = new ArrayList<Satellite>();
        try {
            Statement st = cn.createStatement();
            boolean hasAngle = hasColumn("_satInfo", "sat_angle");
            ResultSet rs = st.executeQuery("select id, sat_name, sat_sort_num"
                    + (hasAngle ? ", sat_angle" : ", 0") + " from _satInfo");
            while (rs.next()) {
                int angle = hasAngle ? rs.getInt(4) : 0;
                int pos = (angle <= 0 || angle >= 3600) ? Satellite.NO_POSITION
                        : (angle > 1800 ? angle - 3600 : angle);
                out.add(new Satellite(rs.getInt(1), DvbText.decode(rs.getBytes(2)), rs.getInt(3), pos));
            }
            rs.close();
            st.close();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        return out;
    }

    public List<Transponder> loadTransponders() {
        List<Transponder> out = new ArrayList<Transponder>();
        try {
            Statement st = cn.createStatement();
            ResultSet rs = st.executeQuery("select id, tp_sat_index, tp_frequency, tp_symbol_rate, tp_polar_qam from _tpInfo");
            while (rs.next()) out.add(new Transponder(rs.getInt(1), rs.getInt(2), rs.getInt(3), rs.getInt(4), rs.getInt(5)));
            rs.close();
            st.close();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        return out;
    }

    public List<String> loadFavoriteNames() {
        List<String> out = new ArrayList<String>();
        try {
            Statement st = cn.createStatement();
            ResultSet rs = st.executeQuery("select fav_name from _favName order by id");
            while (rs.next()) out.add(DvbText.decode(rs.getBytes(1)));
            rs.close();
            st.close();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        return out;
    }

    public boolean canEditLockSkip() { return hasLockSkip; }

    public void save(List<Channel> channels, List<Long> deletedIds) {
        try {
            cn.setAutoCommit(false);
            PreparedStatement del = cn.prepareStatement("delete from _svcInfo where id=?");
            for (Long id : deletedIds) { del.setLong(1, id); del.executeUpdate(); }
            del.close();
            for (Channel ch : channels) {
                if (!ch.isDirty()) continue;
                StringBuilder sql = new StringBuilder("update _svcInfo set ");
                List<Object> args = new ArrayList<Object>();
                if (ch.dirtyIdx) { sql.append("svc_idx=?, "); args.add(Integer.valueOf(ch.idx)); }
                if (ch.dirtyName) {
                    sql.append("svc_name=?, svc_is_renamed=?, ");
                    args.add(new String(ch.rawName, UTF8));
                    args.add(Integer.valueOf(ch.renamed));
                }
                if (ch.dirtyFav) { sql.append("svc_favorite_index=?, "); args.add(Integer.valueOf(ch.fav)); }
                if (ch.dirtySkip && hasLockSkip) { sql.append("svc_is_skip=?, "); args.add(Integer.valueOf(ch.skip)); }
                if (ch.dirtyLock && hasLockSkip) { sql.append("svc_is_lock=?, "); args.add(Integer.valueOf(ch.lock)); }
                sql.setLength(sql.length() - 2);
                sql.append(" where id=?");
                args.add(Long.valueOf(ch.id));
                PreparedStatement up = cn.prepareStatement(sql.toString());
                for (int i = 0; i < args.size(); i++) {
                    Object a = args.get(i);
                    if (a instanceof Integer) up.setInt(i + 1, ((Integer) a).intValue());
                    else if (a instanceof Long) up.setLong(i + 1, ((Long) a).longValue());
                    else up.setString(i + 1, (String) a);
                }
                up.executeUpdate();
                up.close();
            }
            if (pendingGroupOrder != null) {
                applyGroups();
                pendingGroupOrder = null;
                pendingGroupNames = null;
            }
            cn.commit();
            cn.setAutoCommit(true);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    public boolean canAddTransponders() { return true; }

    public boolean canAddSatellites() { return true; }

    public boolean canEditSatellites() { return true; }

    public boolean canDeleteSatellites() { return true; }

    public void saveSatelliteOrder(List<Satellite> ordered) {
        try {
            Statement st = cn.createStatement();
            for (int i = 0; i < ordered.size(); i++) {
                st.executeUpdate("update _satInfo set sat_sort_num=" + i + " where id="
                        + ordered.get(i).id);
            }
            st.close();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    public void saveSatelliteName(int satId, String name) {
        try {
            PreparedStatement ps = cn.prepareStatement("update _satInfo set sat_name=? where id=?");
            ps.setBytes(1, DvbText.encode(name));
            ps.setInt(2, satId);
            ps.executeUpdate();
            ps.close();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    public boolean canEditTransponders() { return true; }

    public boolean canDeleteTransponders() { return true; }

    public void saveTransponder(int tpId, int freqMHz, int srKsym, int polar) {
        try {
            Statement st = cn.createStatement();
            st.executeUpdate("update _tpInfo set tp_frequency=" + freqMHz + ", tp_symbol_rate=" + srKsym
                    + ", tp_polar_qam=" + polar + " where id=" + tpId);
            st.close();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    public int addTransponder(int satId, int freqMHz, int srKsym, int polar) {
        try {
            Statement st = cn.createStatement();
            st.executeUpdate("insert into _tpInfo (tp_sat_index, tp_frequency, tp_symbol_rate, tp_polar_qam, tp_used,"
                    + " tp_ts_id, tp_org_network_id, tp_network_id, tp_bouquet_id, tp_channel_number, tp_channel_index,"
                    + " tp_gmt_time, tp_calibrate_tick, tp_calibrate, tp_is_ota)"
                    + " values (" + satId + ", " + freqMHz + ", " + srKsym + ", " + polar + ", 1"
                    + ", 0, 0, 0, 0, 0, 0, 0, 0, 0, 0)");
            java.sql.ResultSet rs = st.executeQuery("select last_insert_rowid()");
            int id = rs.next() ? rs.getInt(1) : -1;
            rs.close();
            st.close();
            return id;
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    public void deleteTransponder(int tpId) {
        try {
            boolean auto = cn.getAutoCommit();
            cn.setAutoCommit(false);
            Statement st = cn.createStatement();
            st.executeUpdate("delete from _svcInfo where svc_tp_index=" + tpId);
            st.executeUpdate("delete from _tpInfo where id=" + tpId);
            renumber(st);
            st.close();
            cn.commit();
            cn.setAutoCommit(auto);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    /** The same renumbering the phone does: every surviving transponder down to 0..n-1, channels following. */
    private void renumber(Statement st) throws Exception {
        List<Integer> ids = new java.util.ArrayList<Integer>();
        java.sql.ResultSet rs = st.executeQuery("select id from _tpInfo order by id");
        while (rs.next()) ids.add(Integer.valueOf(rs.getInt(1)));
        rs.close();
        boolean inPlace = true;
        for (int i = 0; i < ids.size(); i++) {
            if (ids.get(i).intValue() != i) { inPlace = false; break; }
        }
        if (inPlace) return;
        final int away = 1000000;
        st.executeUpdate("update _svcInfo set svc_tp_index = svc_tp_index + " + away
                + " where svc_tp_index in (select id from _tpInfo)");
        st.executeUpdate("update _tpInfo set id = id + " + away);
        for (int i = 0; i < ids.size(); i++) {
            int oldId = ids.get(i).intValue() + away;
            st.executeUpdate("update _tpInfo set id=" + i + " where id=" + oldId);
            st.executeUpdate("update _svcInfo set svc_tp_index=" + i + " where svc_tp_index=" + oldId);
        }
    }

    public void deleteSatellite(int satId) {
        try {
            Statement st = cn.createStatement();
            st.executeUpdate("delete from _svcInfo where svc_tp_index in"
                    + " (select id from _tpInfo where tp_sat_index=" + satId + ")");
            st.executeUpdate("delete from _tpInfo where tp_sat_index=" + satId);
            st.executeUpdate("delete from _satInfo where id=" + satId);
            st.close();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    public int addTransponders(List<Satellite> newSatellites, List<TpEntry> newEntries,
                               List<MergePlan.Change> changes) {
        int added = 0;
        try {
            cn.setAutoCommit(false);
            java.util.Map<Integer, Integer> idOfPos = new java.util.HashMap<Integer, Integer>();
            int sort = 0;
            for (Satellite s : loadSatellites()) {
                if (s.hasPosition() && !idOfPos.containsKey(Integer.valueOf(s.posTenths))) {
                    idOfPos.put(Integer.valueOf(s.posTenths), Integer.valueOf(s.id));
                }
                if (s.sortNum >= sort) sort = s.sortNum + 1;
            }
            for (Satellite s : newSatellites) {
                if (idOfPos.containsKey(Integer.valueOf(s.posTenths))) continue;
                int angle = s.posTenths < 0 ? 3600 + s.posTenths : s.posTenths;
                PreparedStatement ins = cn.prepareStatement(
                        "insert into _satInfo (sat_name, sat_angle, sat_sort_num, sat_is_used)"
                                + " values (?, ?, ?, 1)");
                ins.setString(1, s.name == null ? "" : s.name);
                ins.setInt(2, angle);
                ins.setInt(3, sort);
                ins.executeUpdate();
                ins.close();
                Statement st = cn.createStatement();
                ResultSet rs = st.executeQuery("select last_insert_rowid()");
                int id = rs.next() ? rs.getInt(1) : -1;
                rs.close();
                st.close();
                if (id > 0) {
                    idOfPos.put(Integer.valueOf(s.posTenths), Integer.valueOf(id));
                    sort++;
                }
            }
            PreparedStatement tp = cn.prepareStatement(
                    "insert into _tpInfo (tp_sat_index, tp_frequency, tp_symbol_rate, tp_polar_qam, tp_used)"
                            + " values (?, ?, ?, ?, 1)");
            for (TpEntry e : newEntries) {
                Integer sat = idOfPos.get(Integer.valueOf(e.posTenths));
                if (sat == null) continue;
                tp.setInt(1, sat.intValue());
                tp.setInt(2, e.freqMHz);
                tp.setInt(3, e.srKsym);
                tp.setInt(4, e.polar);
                if (tp.executeUpdate() > 0) added++;
            }
            tp.close();
            PreparedStatement up = cn.prepareStatement(
                    "update _tpInfo set tp_frequency=?, tp_symbol_rate=?, tp_polar_qam=? where id=?");
            for (MergePlan.Change ch : changes) {
                up.setInt(1, ch.newFreq);
                up.setInt(2, ch.newSr);
                up.setInt(3, ch.newPolar);
                up.setInt(4, ch.tp.id);
                up.executeUpdate();
            }
            up.close();
            cn.commit();
            cn.setAutoCommit(true);
            return added;
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    public void close() {
        try { cn.close(); } catch (Exception ignored) { }
    }

    private int[] pendingGroupOrder;
    private List<String> pendingGroupNames;

    public List<Long> loadFavouriteOrder(int group) {
        return new ArrayList<Long>();
    }

    public void setFavouriteOrder(int group, List<Long> ids) {
    }

    public boolean canEditFavouriteGroups() {
        return true;
    }

    public void setFavouriteGroups(int[] newOrder, List<String> names) {
        pendingGroupOrder = newOrder;
        pendingGroupNames = new ArrayList<String>(names);
    }

    private void applyGroups() throws Exception {
        int n = pendingGroupOrder.length;
        int[] newPos = new int[n];
        for (int i = 0; i < n; i++) newPos[pendingGroupOrder[i]] = i;
        Statement st = cn.createStatement();
        ResultSet rs = st.executeQuery("select id, svc_favorite_index from _svcInfo");
        List<long[]> rows = new ArrayList<long[]>();
        while (rs.next()) rows.add(new long[]{rs.getLong(1), rs.getLong(2)});
        rs.close();
        st.close();
        PreparedStatement up = cn.prepareStatement("update _svcInfo set svc_favorite_index=? where id=?");
        for (long[] row : rows) {
            int old = (int) row[1];
            if (old == 0) continue;
            int mask = 0;
            for (int g = 0; g < n; g++) if ((old & (1 << g)) != 0) mask |= 1 << newPos[g];
            if (mask == old) continue;
            up.setInt(1, mask);
            up.setLong(2, row[0]);
            up.executeUpdate();
        }
        up.close();
        PreparedStatement nm = cn.prepareStatement("update _favName set fav_name=? where id=?");
        for (int i = 0; i < n && i < pendingGroupNames.size(); i++) {
            nm.setString(1, new String(DvbText.encode(pendingGroupNames.get(i)), UTF8));
            nm.setInt(2, i);
            nm.executeUpdate();
        }
        nm.close();
    }
}
