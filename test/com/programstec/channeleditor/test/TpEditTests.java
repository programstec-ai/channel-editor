package com.programstec.channeleditor.test;

import com.programstec.channeleditor.core.Channel;
import com.programstec.channeleditor.core.ChannelStore;
import com.programstec.channeleditor.core.Transponder;

import java.io.File;
import java.util.List;

/** Editing, adding and deleting one transponder, written to a real file and read back. */
public class TpEditTests {

    static Transponder byId(ChannelStore s, int id) {
        for (Transponder t : s.transponders()) if (t.id == id) return t;
        return null;
    }

    public static void run() throws Exception {
        File work = new File("/tmp/test-tpedit.nsvc");
        CoreTests.write(work, CoreTests.read(new File("/downloads/SVC_261116_ar2 (1).nsvc")));

        JdbcChannelDb db = new JdbcChannelDb(work.getAbsolutePath());
        ChannelStore store = new ChannelStore();
        store.load(db);

        // --- editing a frequency and symbol rate
        Transponder edit = null;
        for (Transponder t : store.transponders()) if (t.freq > 0) { edit = t; break; }
        CoreTests.check("a transponder to edit was found", edit != null, "none with a frequency");
        final int editId = edit.id;
        final int channelsOnIt = store.channelsOfTp(editId);
        CoreTests.check("edit writes the new frequency and rate", store.editTransponder(edit, 12000, 27500, edit.polar),
                "edit refused");
        CoreTests.eq("frequency in memory", 12000, edit.freq);
        CoreTests.eq("symbol rate in memory", 27500, edit.symbolRate);
        CoreTests.check("the same values again change nothing", !store.editTransponder(edit, 12000, 27500, edit.polar),
                "second edit said changed");
        CoreTests.check("a zero frequency is refused", !store.editTransponder(edit, 0, 27500, edit.polar), "accepted");
        CoreTests.check("a zero symbol rate is refused", !store.editTransponder(edit, 12000, 0, edit.polar), "accepted");
        CoreTests.eq("editing leaves its channels alone", channelsOnIt, store.channelsOfTp(editId));

        // --- adding one transponder
        int satId = store.satellites().get(0).id;
        CoreTests.check("the edited frequency is seen as taken", store.hasTransponder(edit.satId, 12000, edit.polar),
                "duplicate not seen");
        CoreTests.check("another frequency is free", !store.hasTransponder(satId, 12654, 1), "seen as taken");
        Transponder added = store.addTransponder(db, satId, 12654, 33000, 1);
        CoreTests.check("a transponder can be added", added != null && added.id >= 0,
                added == null ? "refused" : "id " + added.id);
        CoreTests.eq("the new transponder holds no channels", 0, store.channelsOfTp(added.id));
        CoreTests.check("it sits on the satellite it was given", added.satId == satId, "wrong satellite");
        CoreTests.check("it is in the satellite's list", store.transpondersOf(satId).contains(added), "missing");
        CoreTests.check("it is now seen as taken", store.hasTransponder(satId, 12654, 1), "not seen");
        CoreTests.check("a zero frequency is not added", store.addTransponder(db, satId, 0, 33000, 1) == null,
                "added anyway");

        // --- deleting a transponder that holds channels
        Transponder doomed = null;
        for (Transponder t : store.transponders()) if (store.channelsOfTp(t.id) > 2) { doomed = t; break; }
        CoreTests.check("a transponder with channels was found", doomed != null, "none");
        final int doomedId = doomed.id;
        final int doomedChannels = store.channelsOfTp(doomedId);
        int before = store.size();
        int removed = store.deleteTransponder(doomed);
        CoreTests.eq("its channels went with it", doomedChannels, removed);
        CoreTests.eq("the store is smaller by that many", before - doomedChannels, store.size());
        CoreTests.eq("no channel points at it now", 0, store.channelsOfTp(doomedId));

        // --- everything written to the file and read back
        store.flush(db);
        db.close();

        JdbcChannelDb again = new JdbcChannelDb(work.getAbsolutePath());
        ChannelStore after = new ChannelStore();
        after.load(again);
        Transponder edited = byId(after, editId);
        CoreTests.check("the edit survived the save", edited != null && edited.freq == 12000 && edited.symbolRate == 27500,
                edited == null ? "gone" : edited.freq + "/" + edited.symbolRate);
        Transponder fresh = byId(after, added.id);
        CoreTests.check("the added transponder survived the save",
                fresh != null && fresh.freq == 12654 && fresh.symbolRate == 33000 && fresh.satId == satId,
                fresh == null ? "gone" : fresh.freq + "/" + fresh.symbolRate);
        CoreTests.check("the deleted transponder is gone from the file", byId(after, doomedId) == null, "still there");
        CoreTests.eq("its channels are gone from the file too", 0, after.channelsOfTp(doomedId));
        CoreTests.eq("the file holds the channels that are left", store.size(), after.size());
        again.close();
    }
}
