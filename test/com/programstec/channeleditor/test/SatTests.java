package com.programstec.channeleditor.test;

import com.programstec.channeleditor.core.Channel;
import com.programstec.channeleditor.core.ChannelDb;
import com.programstec.channeleditor.core.ChannelStore;
import com.programstec.channeleditor.core.MoveResult;
import com.programstec.channeleditor.core.Satellite;

import java.util.List;

/** Satellite order, rename and delete on the store, without touching a file. */
public class SatTests {

    /** A file that can edit satellites but not delete them, to check the flags are honoured. */
    static class EditOnly implements ChannelDb {
        public List<Channel> loadChannels() { return new java.util.ArrayList<Channel>(); }
        public List<Satellite> loadSatellites() { return new java.util.ArrayList<Satellite>(); }
        public List<com.programstec.channeleditor.core.Transponder> loadTransponders() {
            return new java.util.ArrayList<com.programstec.channeleditor.core.Transponder>();
        }
        public List<String> loadFavoriteNames() { return new java.util.ArrayList<String>(); }
        public void save(List<Channel> channels, List<Long> deletedIds) { }
        public List<Long> loadFavouriteOrder(int group) { return new java.util.ArrayList<Long>(); }
        public void setFavouriteOrder(int group, List<Long> ids) { }
        public boolean canEditFavouriteGroups() { return false; }
        public void setFavouriteGroups(int[] newOrder, List<String> names) { }
        public boolean canEditSatellites() { return true; }
        public void close() { }
    }

    public static void run() {
        JdbcChannelDb db;
        try {
            db = new JdbcChannelDb("/tmp/test-work.nsvc");
        } catch (Exception e) {
            CoreTests.check("sat: file opens", false, e.toString());
            return;
        }
        ChannelStore store = new ChannelStore();
        store.load(db);
        CoreTests.check("sat: icon file can write an order", store.canEditSatellites(db), "flag false");
        CoreTests.check("sat: icon file can delete", store.canDeleteSatellites(db), "flag false");
        CoreTests.check("sat: a file that cannot delete says so", !store.canDeleteSatellites(new EditOnly()),
                "wrongly allowed");
        CoreTests.check("sat: a file that cannot edit says so", !store.canEditSatellites(null), "null allowed");

        List<Satellite> ordered = store.satellitesInOrder();
        CoreTests.check("sat: the file has satellites", ordered.size() > 2, "count " + ordered.size());
        CoreTests.eq("sat: places run from 1", 1, store.satellitePlace(ordered.get(0).id));
        CoreTests.eq("sat: last place equals the count", ordered.size(),
                store.satellitePlace(ordered.get(ordered.size() - 1).id));

        Satellite last = ordered.get(ordered.size() - 1);
        MoveResult r = store.moveSatellite(last, 1);
        CoreTests.check("sat: moving the last to the top works", r.status == MoveResult.OK, "status " + r.status);
        CoreTests.eq("sat: it reports the new place", 1, r.position);
        CoreTests.check("sat: it really is first now",
                store.satellitesInOrder().get(0).id == last.id, "order wrong");
        CoreTests.check("sat: moving the first to the top changes nothing",
                store.moveSatellite(last, 1).status == MoveResult.NO_CHANGE, "it moved");
        MoveResult far = store.moveSatellite(last, 9999);
        CoreTests.check("sat: a place past the end puts it last", far.status == MoveResult.OK, "status " + far.status);
        CoreTests.eq("sat: and reports the last place", store.satellitesInOrder().size(), far.position);
        CoreTests.eq("sat: places stay contiguous", ordered.size(), store.satellitesInOrder().size());

        CoreTests.check("sat: rename works", store.renameSatellite(last, "قمر تجريبي"), "refused");
        CoreTests.check("sat: an empty name is refused", !store.renameSatellite(last, "  "), "accepted");
        CoreTests.check("sat: the same name changes nothing", !store.renameSatellite(last, "قمر تجريبي"),
                "reported a change");

        int before = store.size();
        int mine = 0;
        for (Channel c : store.all(ChannelStore.TV)) if (c.satId == last.id) mine++;
        for (Channel c : store.all(ChannelStore.RADIO)) if (c.satId == last.id) mine++;
        int removed = store.deleteSatellite(last);
        CoreTests.eq("sat: delete reports its channels", mine, removed);
        CoreTests.eq("sat: the channels leave the list", before - mine, store.size());
        CoreTests.check("sat: the satellite leaves the list", store.satellite(last.id) == null, "still there");
        CoreTests.check("sat: its transponders leave too", store.transpondersOf(last.id).isEmpty(), "left over");
        CoreTests.check("sat: the others stay", store.satellitesInOrder().size() == ordered.size() - 1,
                "count " + store.satellitesInOrder().size());
        // The group move: several satellites keep their order and land as one block.
        java.util.List<Satellite> all = store.satellitesInOrder();
        if (all.size() >= 4) {
            java.util.List<Satellite> group = new java.util.ArrayList<Satellite>();
            group.add(all.get(1));
            group.add(all.get(2));
            MoveResult g = store.moveSatellites(group, 1);
            CoreTests.check("sat group: moving two to the top works", g.status == MoveResult.OK,
                    "status " + g.status);
            CoreTests.eq("sat group: it counts both", 2, g.count);
            CoreTests.eq("sat group: the first lands at the typed place", 1, g.position);
            java.util.List<Satellite> now = store.satellitesInOrder();
            CoreTests.check("sat group: the first is first now", now.get(0).id == all.get(1).id, "order wrong");
            CoreTests.check("sat group: the second follows it", now.get(1).id == all.get(2).id, "order wrong");
            CoreTests.check("sat group: the same place changes nothing",
                    store.moveSatellites(group, 1).status == MoveResult.NO_CHANGE, "it moved");
            CoreTests.check("sat group: a place past the end is accepted",
                    store.moveSatellites(group, 9999).status == MoveResult.OK, "refused");
            java.util.List<Satellite> tail = store.satellitesInOrder();
            int n = tail.size();
            CoreTests.check("sat group: the pair ends the list in its own order",
                    tail.get(n - 2).id == group.get(0).id && tail.get(n - 1).id == group.get(1).id,
                    "order wrong");
            CoreTests.check("sat group: an empty group is refused",
                    store.moveSatellites(new java.util.ArrayList<Satellite>(), 1).status
                            == MoveResult.NO_SELECTION, "accepted");
            CoreTests.eq("sat group: no satellite is lost", n, store.satellitesInOrder().size());
        }
        db.close();
    }
}
