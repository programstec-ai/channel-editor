package com.programstec.channeleditor.android;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import com.programstec.channeleditor.core.Channel;
import com.programstec.channeleditor.core.ChannelDb;
import com.programstec.channeleditor.core.DvbText;
import com.programstec.channeleditor.core.Satellite;
import com.programstec.channeleditor.core.Transponder;
import com.programstec.channeleditor.core.tp.MergePlan;
import com.programstec.channeleditor.core.tp.TpEntry;

import java.io.File;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class AndroidChannelDb implements ChannelDb {
    private static final Charset UTF8 = Charset.forName("UTF-8");
    private final SQLiteDatabase db;

    public AndroidChannelDb(File file) {
        db = SQLiteDatabase.openDatabase(file.getAbsolutePath(), null, SQLiteDatabase.OPEN_READWRITE);
    }

    /** Set while loading: this file really keeps svc_is_skip and svc_is_lock. */
    private boolean hasLockSkip;

    /** True when the table really holds the column, so an older file is read as it is. */
    private boolean hasColumn(String table, String column) {
        Cursor c = null;
        try {
            c = db.rawQuery("pragma table_info(" + table + ")", null);
            while (c.moveToNext()) {
                String name = c.getString(1);
                if (name != null && name.equalsIgnoreCase(column)) return true;
            }
        } catch (Throwable ignored) {
            return false;
        } finally {
            if (c != null) c.close();
        }
        return false;
    }

    public List<Channel> loadChannels() {
        List<Channel> out = new ArrayList<Channel>();
        boolean sid = hasColumn("_svcInfo", "svc_id");
        boolean vid = hasColumn("_svcInfo", "svc_video_pid");
        boolean aud = hasColumn("_svcInfo", "svc_audio_pid");
        boolean pmt = hasColumn("_svcInfo", "svc_pmt_pid");
        boolean skip = hasColumn("_svcInfo", "svc_is_skip");
        boolean lock = hasColumn("_svcInfo", "svc_is_lock");
        hasLockSkip = skip && lock;
        Cursor c = db.rawQuery(
                "select id, svc_idx, svc_type, svc_tp_index, svc_name, svc_is_cas, svc_is_hd,"
                        + " svc_favorite_index, svc_is_renamed"
                        + (sid ? ", svc_id" : ", 0") + (vid ? ", svc_video_pid" : ", -1")
                        + (aud ? ", svc_audio_pid" : ", -1") + (pmt ? ", svc_pmt_pid" : ", -1")
                        + (skip ? ", svc_is_skip" : ", 0") + (lock ? ", svc_is_lock" : ", 0")
                        + " from _svcInfo", null);
        try {
            while (c.moveToNext()) {
                Channel ch = new Channel();
                ch.id = c.getLong(0);
                ch.idx = c.getInt(1);
                ch.type = c.getInt(2);
                ch.tpId = c.getInt(3);
                ch.rawName = c.getBlob(4);
                ch.name = DvbText.decode(ch.rawName);
                ch.cas = c.getInt(5);
                ch.hd = c.getInt(6);
                ch.fav = c.getInt(7);
                ch.renamed = c.getInt(8);
                ch.sid = sid && !c.isNull(9) ? c.getInt(9) : Channel.NO_ID;
                ch.videoPid = vid && !c.isNull(10) ? c.getInt(10) : Channel.NO_ID;
                ch.audioPid = aud && !c.isNull(11) ? c.getInt(11) : Channel.NO_ID;
                ch.pmtPid = pmt && !c.isNull(12) ? c.getInt(12) : Channel.NO_ID;
                ch.skip = c.getInt(13);
                ch.lock = c.getInt(14);
                out.add(ch);
            }
        } finally {
            c.close();
        }
        return out;
    }

    public List<Satellite> loadSatellites() {
        List<Satellite> out = new ArrayList<Satellite>();
        boolean angle = hasColumn("_satInfo", "sat_angle");
        Cursor c = db.rawQuery("select id, sat_name, sat_sort_num"
                + (angle ? ", sat_angle" : ", 0") + " from _satInfo", null);
        try {
            while (c.moveToNext()) {
                int at = angle && !c.isNull(3) ? c.getInt(3) : 0;
                out.add(new Satellite(c.getInt(0), DvbText.decode(c.getBlob(1)), c.getInt(2), position(at)));
            }
        } finally {
            c.close();
        }
        return out;
    }

    public List<Transponder> loadTransponders() {
        List<Transponder> out = new ArrayList<Transponder>();
        Cursor c = db.rawQuery(
                "select id, tp_sat_index, tp_frequency, tp_symbol_rate, tp_polar_qam from _tpInfo", null);
        try {
            while (c.moveToNext()) {
                out.add(new Transponder(c.getInt(0), c.getInt(1), c.getInt(2), c.getInt(3), c.getInt(4)));
            }
        } finally {
            c.close();
        }
        return out;
    }

    /** sat_angle is tenths of a degree counting east from 0; west is written as 3600 minus the angle. */
    static int position(int angle) {
        if (angle <= 0 || angle >= 3600) return Satellite.NO_POSITION;
        return angle > 1800 ? angle - 3600 : angle;
    }

    static int angleOf(int posTenths) {
        return posTenths < 0 ? 3600 + posTenths : posTenths;
    }

    public List<String> loadFavoriteNames() {
        List<String> out = new ArrayList<String>();
        Cursor c = db.rawQuery("select fav_name from _favName order by id", null);
        try {
            while (c.moveToNext()) out.add(DvbText.decode(c.getBlob(0)));
        } finally {
            c.close();
        }
        return out;
    }

    public void save(List<Channel> channels, List<Long> deletedIds) {
        db.beginTransaction();
        try {
            for (Long id : deletedIds) {
                db.delete("_svcInfo", "id=?", new String[]{String.valueOf(id)});
            }
            for (Channel ch : channels) {
                if (!ch.isDirty()) continue;
                ContentValues cv = new ContentValues();
                if (ch.dirtyIdx) cv.put("svc_idx", ch.idx);
                if (ch.dirtyName) {
                    cv.put("svc_name", new String(ch.rawName, UTF8));
                    cv.put("svc_is_renamed", ch.renamed);
                }
                if (ch.dirtyFav) cv.put("svc_favorite_index", ch.fav);
                if (ch.dirtySkip && hasLockSkip) cv.put("svc_is_skip", ch.skip);
                if (ch.dirtyLock && hasLockSkip) cv.put("svc_is_lock", ch.lock);
                if (cv.size() > 0) {
                    db.update("_svcInfo", cv, "id=?", new String[]{String.valueOf(ch.id)});
                }
            }
            if (pendingGroupOrder != null) {
                applyGroups();
                pendingGroupOrder = null;
                pendingGroupNames = null;
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    public boolean canEditLockSkip() { return hasLockSkip; }

    public boolean canAddTransponders() { return true; }

    public boolean canAddSatellites() { return true; }

    public boolean canEditSatellites() { return true; }

    public boolean canDeleteSatellites() { return true; }

    public void saveSatelliteOrder(List<Satellite> ordered) {
        db.beginTransaction();
        try {
            for (int i = 0; i < ordered.size(); i++) {
                db.execSQL("update _satInfo set sat_sort_num=? where id=?",
                        new Object[]{Integer.valueOf(i), Integer.valueOf(ordered.get(i).id)});
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    public void saveSatelliteName(int satId, String name) {
        ContentValues cv = new ContentValues();
        cv.put("sat_name", DvbText.encode(name));
        db.update("_satInfo", cv, "id=?", new String[]{String.valueOf(satId)});
    }

    public boolean canEditTransponders() { return true; }

    public boolean canDeleteTransponders() { return true; }

    /** Frequency, symbol rate and polarity in one write: the polarity was being left out of an edit. */
    public void saveTransponder(int tpId, int freqMHz, int srKsym, int polar) {
        db.execSQL("update _tpInfo set tp_frequency=?, tp_symbol_rate=?, tp_polar_qam=? where id=?",
                new Object[]{Integer.valueOf(freqMHz), Integer.valueOf(srKsym), Integer.valueOf(polar),
                        Integer.valueOf(tpId)});
    }

    public int addTransponder(int satId, int freqMHz, int srKsym, int polar) {
        ContentValues cv = new ContentValues();
        cv.put("tp_sat_index", satId);
        cv.put("tp_frequency", freqMHz);
        cv.put("tp_symbol_rate", srKsym);
        cv.put("tp_polar_qam", polar);
        cv.put("tp_used", 1);
        // The file holds a number in every number column and no empty one, so a new row is
        // written with zeros there instead of being left empty.
        cv.put("tp_ts_id", 0);
        cv.put("tp_org_network_id", 0);
        cv.put("tp_network_id", 0);
        cv.put("tp_bouquet_id", 0);
        cv.put("tp_channel_number", 0);
        cv.put("tp_channel_index", 0);
        cv.put("tp_gmt_time", 0);
        cv.put("tp_calibrate_tick", 0);
        cv.put("tp_calibrate", 0);
        cv.put("tp_is_ota", 0);
        long id = db.insert("_tpInfo", null, cv);
        return id < 0 ? -1 : (int) id;
    }

    /**
     * Removes a transponder with its channels, then moves the rest down so the file keeps its
     * transponders numbered from zero with no gap: the receiver reads them by that number.
     */
    public void deleteTransponder(int tpId) {
        db.beginTransaction();
        try {
            db.delete("_svcInfo", "svc_tp_index=?", new String[]{String.valueOf(tpId)});
            db.delete("_tpInfo", "id=?", new String[]{String.valueOf(tpId)});
            renumberTransponders();
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    /**
     * Moves every surviving transponder to its place in the list (0, 1, 2 ...) and takes every
     * channel with its transponder. The new numbers are written in two passes, first all ids up
     * out of the way, so a new id is never written over a row that has not moved yet.
     */
    private void renumberTransponders() {
        List<Integer> ids = new ArrayList<Integer>();
        Cursor c = null;
        try {
            c = db.rawQuery("select id from _tpInfo order by id", null);
            while (c.moveToNext()) ids.add(Integer.valueOf(c.getInt(0)));
        } catch (Throwable ignored) {
            return;
        } finally {
            if (c != null) c.close();
        }
        boolean inPlace = true;
        for (int i = 0; i < ids.size(); i++) {
            if (ids.get(i).intValue() != i) { inPlace = false; break; }
        }
        if (inPlace) return;
        final int away = 1000000;
        db.execSQL("update _svcInfo set svc_tp_index = svc_tp_index + " + away
                + " where svc_tp_index in (select id from _tpInfo)");
        db.execSQL("update _tpInfo set id = id + " + away);
        for (int i = 0; i < ids.size(); i++) {
            int oldId = ids.get(i).intValue() + away;
            db.execSQL("update _tpInfo set id=? where id=?",
                    new Object[]{Integer.valueOf(i), Integer.valueOf(oldId)});
            db.execSQL("update _svcInfo set svc_tp_index=? where svc_tp_index=?",
                    new Object[]{Integer.valueOf(i), Integer.valueOf(oldId)});
        }
    }

    public void deleteSatellite(int satId) {
        db.beginTransaction();
        try {
            db.execSQL("delete from _svcInfo where svc_tp_index in"
                    + " (select id from _tpInfo where tp_sat_index=?)",
                    new Object[]{Integer.valueOf(satId)});
            db.delete("_tpInfo", "tp_sat_index=?", new String[]{String.valueOf(satId)});
            db.delete("_satInfo", "id=?", new String[]{String.valueOf(satId)});
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    public int addTransponders(List<Satellite> newSatellites, List<TpEntry> newEntries,
                               List<MergePlan.Change> changes) {
        int added = 0;
        db.beginTransaction();
        try {
            Map<Integer, Integer> idOfPos = new HashMap<Integer, Integer>();
            int sort = 0;
            for (Satellite s : loadSatellites()) {
                if (s.hasPosition() && !idOfPos.containsKey(Integer.valueOf(s.posTenths))) {
                    idOfPos.put(Integer.valueOf(s.posTenths), Integer.valueOf(s.id));
                }
                if (s.sortNum >= sort) sort = s.sortNum + 1;
            }
            for (Satellite s : newSatellites) {
                if (idOfPos.containsKey(Integer.valueOf(s.posTenths))) continue;
                ContentValues cv = new ContentValues();
                cv.put("sat_name", s.name == null ? "" : s.name);
                cv.put("sat_angle", angleOf(s.posTenths));
                cv.put("sat_sort_num", sort);
                cv.put("sat_is_used", 1);
                long id = db.insert("_satInfo", null, cv);
                if (id > 0) {
                    idOfPos.put(Integer.valueOf(s.posTenths), Integer.valueOf((int) id));
                    sort++;
                }
            }
            for (TpEntry e : newEntries) {
                Integer sat = idOfPos.get(Integer.valueOf(e.posTenths));
                if (sat == null) continue;
                ContentValues cv = new ContentValues();
                cv.put("tp_sat_index", sat.intValue());
                cv.put("tp_frequency", e.freqMHz);
                cv.put("tp_symbol_rate", e.srKsym);
                cv.put("tp_polar_qam", e.polar);
                cv.put("tp_used", 1);
                if (db.insert("_tpInfo", null, cv) > 0) added++;
            }
            for (MergePlan.Change ch : changes) {
                ContentValues cv = new ContentValues();
                cv.put("tp_frequency", ch.newFreq);
                cv.put("tp_symbol_rate", ch.newSr);
                cv.put("tp_polar_qam", ch.newPolar);
                db.update("_tpInfo", cv, "id=?", new String[]{String.valueOf(ch.tp.id)});
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
        return added;
    }

    public void close() {
        try { db.close(); } catch (Exception ignored) { }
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

    private void applyGroups() {
        int n = pendingGroupOrder.length;
        int[] newPos = new int[n];
        for (int i = 0; i < n; i++) newPos[pendingGroupOrder[i]] = i;
        Cursor c = db.rawQuery("select id, svc_favorite_index from _svcInfo", null);
        List<long[]> rows = new ArrayList<long[]>();
        try {
            while (c.moveToNext()) rows.add(new long[]{c.getLong(0), c.getLong(1)});
        } finally {
            c.close();
        }
        for (long[] row : rows) {
            int old = (int) row[1];
            if (old == 0) continue;
            int mask = 0;
            for (int g = 0; g < n; g++) if ((old & (1 << g)) != 0) mask |= 1 << newPos[g];
            if (mask == old) continue;
            db.execSQL("update _svcInfo set svc_favorite_index=? where id=?",
                    new Object[]{Integer.valueOf(mask), Long.valueOf(row[0])});
        }
        for (int i = 0; i < n && i < pendingGroupNames.size(); i++) {
            db.execSQL("update _favName set fav_name=? where id=?",
                    new Object[]{DvbText.encode(pendingGroupNames.get(i)), Integer.valueOf(i)});
        }
    }
}
