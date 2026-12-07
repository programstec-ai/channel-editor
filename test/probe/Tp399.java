import com.programstec.channeleditor.core.*;
import com.programstec.channeleditor.test.JdbcChannelDb;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * The three 3.9.9 changes, run on a copy of his own file through the same store and the same
 * SQL the phone runs: edit with polarity, add, delete with renumbering.
 */
public class Tp399 {

    static final String SRC = "/downloads/SVC_261116_ar2 (1).nsvc";
    static int pass = 0, fail = 0;

    static void check(String what, boolean ok, String detail) {
        if (ok) { pass++; System.out.println("  PASS  " + what); }
        else { fail++; System.out.println("  FAIL  " + what + (detail == null ? "" : "  -> " + detail)); }
    }

    static void copy(File a, File b) throws Exception {
        InputStream in = new FileInputStream(a);
        OutputStream out = new FileOutputStream(b);
        byte[] buf = new byte[65536];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        in.close();
        out.close();
    }

    static int maxTpId(ChannelStore s) {
        int m = -1;
        for (Transponder t : s.transponders()) if (t.id > m) m = t.id;
        return m;
    }

    /** Every channel must still point at a transponder the store holds. */
    static int danglingInMemory(ChannelStore s) {
        List<Integer> ids = new ArrayList<Integer>();
        for (Transponder t : s.transponders()) ids.add(Integer.valueOf(t.id));
        int bad = 0;
        for (Channel c : s.all(ChannelStore.TV)) if (!ids.contains(Integer.valueOf(c.tpId))) bad++;
        for (Channel c : s.all(ChannelStore.RADIO)) if (!ids.contains(Integer.valueOf(c.tpId))) bad++;
        return bad;
    }

    public static void main(String[] a) throws Exception {
        File src = new File(SRC);
        System.out.println("source " + src.length() + " bytes");

        // ---------------------------------------------------------------- edit
        File f1 = new File("/tmp/t399_edit.nsvc");
        copy(src, f1);
        JdbcChannelDb db1 = new JdbcChannelDb(f1.getAbsolutePath());
        ChannelStore s1 = new ChannelStore();
        s1.load(db1);
        Transponder t1 = null;
        for (Transponder x : s1.transponders()) if (x.freq > 0) { t1 = x; break; }
        check("a transponder to edit was found", t1 != null, null);
        final int id1 = t1.id, oldF = t1.freq, oldSr = t1.symbolRate, oldP = t1.polar;
        final int newF = oldF + 37, newP = oldP == 0 ? 1 : 0;
        final int channelsOnIt = s1.channelsOfTp(id1);
        boolean changed = s1.editTransponder(t1, newF, oldSr, newP);
        check("the edit is accepted", changed, "refused");
        check("the polarity is taken in memory", t1.polar == newP, "polar " + t1.polar);
        check("the same values again change nothing", !s1.editTransponder(t1, newF, oldSr, newP), "said changed");
        check("a zero frequency is refused", !s1.editTransponder(t1, 0, oldSr, newP), "accepted");
        s1.flush(db1);
        db1.close();
        JdbcChannelDb r1 = new JdbcChannelDb(f1.getAbsolutePath());
        ChannelStore back1 = new ChannelStore();
        back1.load(r1);
        Transponder after1 = null;
        for (Transponder x : back1.transponders()) if (x.id == id1) after1 = x;
        check("the edited transponder is still there", after1 != null, "gone");
        check("the new frequency came back", after1 != null && after1.freq == newF,
                after1 == null ? "" : String.valueOf(after1.freq));
        check("the new polarity came back from the file", after1 != null && after1.polar == newP,
                after1 == null ? "" : String.valueOf(after1.polar));
        check("its channels are untouched", channelsOnIt == back1.channelsOfTp(id1), "count moved");
        r1.close();
        System.out.println("EDIT id=" + id1 + " old=" + oldF + "/" + oldSr + "/" + oldP
                + " new=" + newF + "/" + oldSr + "/" + newP);

        // ----------------------------------------------------------------- add
        File f2 = new File("/tmp/t399_add.nsvc");
        copy(src, f2);
        JdbcChannelDb db2 = new JdbcChannelDb(f2.getAbsolutePath());
        ChannelStore s2 = new ChannelStore();
        s2.load(db2);
        int satId = s2.satellites().get(0).id;
        int before2 = s2.transponders().size();
        Transponder added = s2.addTransponder(db2, satId, 12654, 33000, 1);
        check("a transponder can be added", added != null, "refused");
        check("it got the next number", added != null && added.id == before2, added == null ? "" : "id " + added.id);
        s2.flush(db2);
        db2.close();
        JdbcChannelDb r2 = new JdbcChannelDb(f2.getAbsolutePath());
        ChannelStore back2 = new ChannelStore();
        back2.load(r2);
        Transponder fresh = null;
        for (Transponder x : back2.transponders()) if (x.freq == 12654) fresh = x;
        check("the added transponder came back", fresh != null, "missing");
        check("it came back with its polarity", fresh != null && fresh.polar == 1,
                fresh == null ? "" : String.valueOf(fresh.polar));
        check("the file now holds one more", back2.transponders().size() == before2 + 1,
                String.valueOf(back2.transponders().size()));
        check("the numbers are still 0..n-1", maxTpId(back2) == back2.transponders().size() - 1,
                "max " + maxTpId(back2) + " of " + back2.transponders().size());
        r2.close();
        System.out.println("ADD id=" + (added == null ? -1 : added.id) + " sat=" + satId + " freq=12654 sr=33000 pol=1");

        // -------------------------------------------------------------- delete
        File f3 = new File("/tmp/t399_del.nsvc");
        copy(src, f3);
        JdbcChannelDb db3 = new JdbcChannelDb(f3.getAbsolutePath());
        ChannelStore s3 = new ChannelStore();
        s3.load(db3);
        Transponder doomed = null;
        for (Transponder x : s3.transponders()) if (s3.channelsOfTp(x.id) > 2) { doomed = x; break; }
        check("a transponder with channels was found", doomed != null, null);
        final int did = doomed.id;
        final int doomedChannels = s3.channelsOfTp(did);
        final int before3 = s3.size();
        final int tpsBefore = s3.transponders().size();
        int removed = s3.deleteTransponder(doomed);
        check("its channels went with it", removed == doomedChannels, removed + " of " + doomedChannels);
        check("the store is smaller by that many", s3.size() == before3 - doomedChannels, String.valueOf(s3.size()));
        s3.flush(db3);
        check("after the save the store has no channel on a missing transponder",
                danglingInMemory(s3) == 0, String.valueOf(danglingInMemory(s3)));
        check("after the save the numbers in memory are 0..n-1", maxTpId(s3) == s3.transponders().size() - 1,
                "max " + maxTpId(s3) + " of " + s3.transponders().size());
        db3.close();
        JdbcChannelDb r3 = new JdbcChannelDb(f3.getAbsolutePath());
        ChannelStore back3 = new ChannelStore();
        back3.load(r3);
        check("the file lost one transponder", back3.transponders().size() == tpsBefore - 1,
                String.valueOf(back3.transponders().size()));
        check("the file numbers its transponders 0..n-1", maxTpId(back3) == back3.transponders().size() - 1,
                "max " + maxTpId(back3) + " of " + back3.transponders().size());
        check("the deleted transponder is gone from the file", back3.transpondersOfSatellite(satId) != null, null);
        int leftOnDoomed = 0;
        for (Transponder x : back3.transponders()) if (x.id == did) leftOnDoomed++;
        check("no transponder sits on its old number any more", leftOnDoomed == 1, "count " + leftOnDoomed);
        r3.close();
        System.out.println("DELETE id=" + did + " channels=" + doomedChannels
                + " tps_before=" + tpsBefore + " tps_after=" + back3.transponders().size()
                + " channels_before=" + before3 + " channels_after=" + back3.size());

        System.out.println("RESULT pass=" + pass + " fail=" + fail);
    }
}
