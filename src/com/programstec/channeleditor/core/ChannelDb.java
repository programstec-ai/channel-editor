package com.programstec.channeleditor.core;

import com.programstec.channeleditor.core.tp.MergePlan;
import com.programstec.channeleditor.core.tp.TpEntry;

import java.util.List;

/** Storage behind the editor: the .nsvc database, or service.db inside a .ngz. */
public interface ChannelDb {
    List<Channel> loadChannels();
    List<Satellite> loadSatellites();
    List<Transponder> loadTransponders();
    List<String> loadFavoriteNames();
    /** Writes every channel whose dirty flags are set and removes the deleted ids, in one transaction. */
    void save(List<Channel> channels, List<Long> deletedIds);
    /** The order the file keeps inside one favourite group, as channel ids; empty when it keeps none. */
    List<Long> loadFavouriteOrder(int group);

    /** Remembers the wanted order inside one favourite group; written with the next save. */
    void setFavouriteOrder(int group, List<Long> ids);

    /** True when the file stores a name and an order for its favourite groups. */
    boolean canEditFavouriteGroups();

    /** Remembers the wanted group order (newOrder[i] is the old group now at position i) and their names. */
    void setFavouriteGroups(int[] newOrder, List<String> names);

    /** True when this file keeps a lock flag and a skip flag for every channel. */
    default boolean canEditLockSkip() { return false; }

    /** True when this file can store a transponder that is not in it yet. */
    default boolean canAddTransponders() { return false; }

    /** True when this file can also store a satellite it does not have. */
    default boolean canAddSatellites() { return false; }

    /** True when this file keeps an order and a name per satellite that can be written back. */
    default boolean canEditSatellites() { return false; }

    /** True when a satellite and everything under it can be removed from this file. */
    default boolean canDeleteSatellites() { return false; }

    /** Writes the satellite order; ordered.get(i) becomes place i. */
    default void saveSatelliteOrder(List<Satellite> ordered) {
    }

    /** Writes one satellite's new name. */
    default void saveSatelliteName(int satId, String name) {
    }

    /** Removes a satellite with its transponders and its channels. */
    default void deleteSatellite(int satId) {
    }

    /** True when this file can write a transponder's frequency and symbol rate back. */
    default boolean canEditTransponders() { return false; }

    /** True when a transponder and its channels can be removed from this file. */
    default boolean canDeleteTransponders() { return false; }

    /** Writes a transponder's new frequency, symbol rate and polarity; its channels stay where they are. */
    default void saveTransponder(int tpId, int freqMHz, int srKsym, int polar) {
    }

    /** Removes a transponder with its channels. */
    /** Adds one transponder to a satellite and returns its new id, or -1 when the file cannot. */
    default int addTransponder(int satId, int freqMHz, int srKsym, int polar) {
        return -1;
    }

    default void deleteTransponder(int tpId) {
    }

    /**
     * Adds the satellites and transponders of a merge and writes the changed
     * parameters, in one write. Called only when canAddTransponders() is true.
     * Returns how many transponders the file really took: an entry whose satellite
     * is not in the file is skipped, and the screen has to say how many.
     */
    default int addTransponders(List<Satellite> newSatellites, List<TpEntry> newEntries,
                                List<MergePlan.Change> changes) {
        return 0;
    }

    void close();
}
