package com.programstec.channeleditor.test;

import com.programstec.channeleditor.core.Channel;
import com.programstec.channeleditor.core.ChannelStore;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/** Lock and skip: the two flags the channel database keeps beside the encrypted flag. */
public class LockSkipTests {

    public static void run() throws Exception {
        File work = new File("/tmp/test-lockskip.nsvc");
        CoreTests.write(work, CoreTests.read(new File("/downloads/SVC_261116.nsvc")));

        JdbcChannelDb db = new JdbcChannelDb(work.getAbsolutePath());
        ChannelStore store = new ChannelStore();
        store.load(db);

        CoreTests.check("the file offers lock and skip", db.canEditLockSkip(), "capability missing");

        List<Channel> tv = store.all(ChannelStore.TV);
        int skippedBefore = store.countSkipped(tv);
        int lockedBefore = store.countLocked(tv);
        CoreTests.check("skip flags are read from the file", skippedBefore > 0,
                "no skipped channel was read, got " + skippedBefore);
        CoreTests.eq("nothing is locked in this file", 0, lockedBefore);

        // three channels that are not skipped yet
        List<Channel> three = new ArrayList<Channel>();
        for (Channel c : tv) {
            if (c.skip == 0 && three.size() < 3) three.add(c);
        }
        CoreTests.eq("three channels to work on", 3, three.size());

        boolean on = store.toggleSkip(three);
        CoreTests.check("skip turns on for the picked channels", on, "toggle said off");
        boolean allSkipped = true;
        for (Channel c : three) if (c.skip != 1 || !c.dirtySkip) allSkipped = false;
        CoreTests.check("every picked channel is skipped and marked to write", allSkipped, "a flag was not set");
        CoreTests.eq("the skipped count grew by three", skippedBefore + 3, store.countSkipped(tv));

        boolean off = store.toggleSkip(three);
        CoreTests.check("the same press takes it off again", !off, "toggle said on");
        boolean allClear = true;
        for (Channel c : three) if (c.skip != 0) allClear = false;
        CoreTests.check("every picked channel is unskipped", allClear, "a flag stayed on");
        CoreTests.eq("the skipped count is back", skippedBefore, store.countSkipped(tv));

        boolean locked = store.toggleLock(three);
        CoreTests.check("lock turns on", locked, "toggle said off");
        CoreTests.eq("three channels are locked", 3, store.countLocked(three));

        // a mixed set goes to off, so one press always means one thing
        three.get(0).lock = 1;
        boolean mixed = store.toggleLock(three);
        CoreTests.check("a mixed set is unlocked in one press", !mixed, "toggle said on");
        CoreTests.eq("nothing stays locked", 0, store.countLocked(three));

        // what is written comes back
        store.toggleSkip(three);
        store.toggleLock(three);
        store.flush(db);
        db.close();

        JdbcChannelDb again = new JdbcChannelDb(work.getAbsolutePath());
        ChannelStore after = new ChannelStore();
        after.load(again);
        boolean keptSkip = true, keptLock = true;
        for (Channel c : three) {
            Channel r = CoreTests.findById(after, c.id);
            if (r == null || r.skip != 1) keptSkip = false;
            if (r == null || r.lock != 1) keptLock = false;
        }
        CoreTests.check("the skip flag survived the save", keptSkip, "skip lost on save");
        CoreTests.check("the lock flag survived the save", keptLock, "lock lost on save");
        CoreTests.eq("the other channels kept their skip state", skippedBefore + 3, after.countSkipped(after.all(ChannelStore.TV)));
        // setting the flags outright, the way the progress bar's slices do it
        List<Channel> slice = after.all(ChannelStore.TV).subList(0, 4);
        CoreTests.eq("setLock clears four channels", 4, after.setLock(slice, false));
        CoreTests.eq("nothing locked after setLock off", 0, after.countLocked(slice));
        CoreTests.eq("setSkip clears four channels", 4, after.setSkip(slice, false));
        CoreTests.eq("nothing skipped after setSkip off", 0, after.countSkipped(slice));
        CoreTests.check("setLock marks the store dirty", after.isDirty(), "store not dirty");
        CoreTests.eq("setLock on an empty list does nothing", 0, after.setLock(new ArrayList<Channel>(), true));
        CoreTests.eq("setSkip on an empty list does nothing", 0, after.setSkip(null, false));
        again.close();
    }
}
