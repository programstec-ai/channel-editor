import com.programstec.channeleditor.core.*;
import com.programstec.channeleditor.test.JdbcChannelDb;
import com.programstec.channeleditor.test.JdbcSql;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.List;

/** Editing and deleting a transponder on a real file, written and read back. */
public class TpProbe {
    static int pass = 0, fail = 0;

    static void check(String what, boolean ok, String detail) {
        if (ok) { pass++; System.out.println("  PASS  " + what); }
        else { fail++; System.out.println("  FAIL  " + what + "  -> " + detail); }
    }

    static void copy(File from, File to) throws Exception {
        FileInputStream in = new FileInputStream(from);
        FileOutputStream out = new FileOutputStream(to);
        byte[] buf = new byte[65536];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        in.close();
        out.close();
    }

    static void icon(String path) throws Exception {
        System.out.println("== iCon nsvc " + path);
        File work = new File("/tmp/tp-icon.nsvc");
        copy(new File(path), work);
        JdbcChannelDb db = new JdbcChannelDb(work.getAbsolutePath());
        ChannelStore store = new ChannelStore();
        store.load(db);
        check("edit flag", store.canEditTransponders(db), "false");
        check("delete flag", store.canDeleteTransponders(db), "false");
        List<Transponder> tps = store.transponders();
        check("has transponders", tps.size() > 5, "count " + tps.size());
        Transponder t = null;
        for (Transponder x : tps) {
            if (store.channelsOfTp(x.id) > 0) { t = x; break; }
        }
        check("found one with channels", t != null, "none");
        if (t == null) return;
        int channels = store.channelsOfTp(t.id);
        int total = store.size();
        int newFreq = t.freq + 1;
        int newSr = t.symbolRate + 100;
        check("edit accepted", store.editTransponder(t, newFreq, newSr), "refused");
        check("same values change nothing", !store.editTransponder(t, newFreq, newSr), "reported a change");
        check("bad values refused", !store.editTransponder(t, 0, 0), "accepted");
        store.flush(db);
        db.close();
        JdbcChannelDb back = new JdbcChannelDb(work.getAbsolutePath());
        ChannelStore s2 = new ChannelStore();
        s2.load(back);
        Transponder t2 = null;
        for (Transponder x : s2.transponders()) if (x.id == t.id) t2 = x;
        check("frequency survived", t2 != null && t2.freq == newFreq, t2 == null ? "gone" : "" + t2.freq);
        check("symbol rate survived", t2 != null && t2.symbolRate == newSr, t2 == null ? "gone" : "" + t2.symbolRate);
        check("its channels stayed", s2.channelsOfTp(t.id) == channels, "count " + s2.channelsOfTp(t.id));
        check("no channel lost overall", s2.size() == total, "count " + s2.size());
        back.close();

        File del = new File("/tmp/tp-icon-del.nsvc");
        copy(new File(path), del);
        JdbcChannelDb ddb = new JdbcChannelDb(del.getAbsolutePath());
        ChannelStore ds = new ChannelStore();
        ds.load(ddb);
        Transponder victim = null;
        for (Transponder x : ds.transponders()) {
            if (ds.channelsOfTp(x.id) > 1) { victim = x; break; }
        }
        check("found a transponder to delete", victim != null, "none");
        if (victim == null) return;
        int mine = ds.channelsOfTp(victim.id);
        int before = ds.size();
        int removed = ds.deleteTransponder(victim);
        check("delete reports its channels", removed == mine, removed + " of " + mine);
        ds.flush(ddb);
        ddb.close();
        JdbcChannelDb dback = new JdbcChannelDb(del.getAbsolutePath());
        ChannelStore s3 = new ChannelStore();
        s3.load(dback);
        boolean stillThere = false;
        for (Transponder x : s3.transponders()) if (x.id == victim.id) stillThere = true;
        check("transponder gone", !stillThere, "still there");
        check("its channels gone", s3.channelsOfTp(victim.id) == 0, "left over");
        check("channel count down by its own", s3.size() == before - mine, "count " + s3.size());
        dback.close();
    }

    static void sqlbox(String path) throws Exception {
        System.out.println("== Hero/StarNet sqlite " + path);
        File work = new File("/tmp/tp-sqlbox.bin");
        copy(new File(path), work);
        SqlBoxDb db = new SqlBoxDb(new JdbcSql(work.getAbsolutePath()));
        ChannelStore store = new ChannelStore();
        store.load(db);
        check("edit flag", store.canEditTransponders(db), "false");
        check("delete flag", store.canDeleteTransponders(db), "false");
        Transponder t = null;
        for (Transponder x : store.transponders()) {
            if (store.channelsOfTp(x.id) > 0) { t = x; break; }
        }
        check("found one with channels", t != null, "none");
        if (t == null) return;
        int channels = store.channelsOfTp(t.id);
        int total = store.size();
        int newFreq = t.freq + 1;
        int newSr = t.symbolRate + 100;
        check("edit accepted", store.editTransponder(t, newFreq, newSr), "refused");
        store.flush(db);
        db.close();
        SqlBoxDb back = new SqlBoxDb(new JdbcSql(work.getAbsolutePath()));
        ChannelStore s2 = new ChannelStore();
        s2.load(back);
        Transponder t2 = null;
        for (Transponder x : s2.transponders()) if (x.id == t.id) t2 = x;
        check("frequency survived", t2 != null && t2.freq == newFreq, t2 == null ? "gone" : "" + t2.freq);
        check("symbol rate survived", t2 != null && t2.symbolRate == newSr, t2 == null ? "gone" : "" + t2.symbolRate);
        check("its channels stayed", s2.channelsOfTp(t.id) == channels, "count " + s2.channelsOfTp(t.id));
        check("no channel lost overall", s2.size() == total, "count " + s2.size());
        back.close();

        File del = new File("/tmp/tp-sqlbox-del.bin");
        copy(new File(path), del);
        SqlBoxDb ddb = new SqlBoxDb(new JdbcSql(del.getAbsolutePath()));
        ChannelStore ds = new ChannelStore();
        ds.load(ddb);
        Transponder victim = null;
        for (Transponder x : ds.transponders()) {
            if (ds.channelsOfTp(x.id) > 1) { victim = x; break; }
        }
        check("found a transponder to delete", victim != null, "none");
        if (victim == null) return;
        int mine = ds.channelsOfTp(victim.id);
        int before = ds.size();
        int removed = ds.deleteTransponder(victim);
        check("delete reports its channels", removed == mine, removed + " of " + mine);
        ds.flush(ddb);
        ddb.close();
        SqlBoxDb dback = new SqlBoxDb(new JdbcSql(del.getAbsolutePath()));
        ChannelStore s3 = new ChannelStore();
        s3.load(dback);
        boolean stillThere = false;
        for (Transponder x : s3.transponders()) if (x.id == victim.id) stillThere = true;
        check("transponder gone", !stillThere, "still there");
        check("its channels gone", s3.channelsOfTp(victim.id) == 0, "left over");
        check("channel count down by its own", s3.size() == before - mine, "count " + s3.size());
        dback.close();
    }

    public static void main(String[] a) throws Exception {
        for (int i = 0; i < a.length; i++) {
            String kind = a[i];
            String path = a[++i];
            if ("nsvc".equals(kind)) icon(path);
            else if ("sqlbox".equals(kind)) sqlbox(path);
        }
        System.out.println("RESULT pass=" + pass + " fail=" + fail);
        if (fail > 0) System.exit(1);
    }
}
