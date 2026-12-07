import com.programstec.channeleditor.core.*;
import com.programstec.channeleditor.test.JdbcChannelDb;
import com.programstec.channeleditor.test.JdbcSql;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.List;

/** Moving, renaming and deleting satellites, written to a real file and read back. */
public class SatProbe {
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

    static String order(ChannelStore s) {
        StringBuilder b = new StringBuilder();
        for (Satellite x : s.satellitesInOrder()) b.append(x.id).append(',');
        return b.toString();
    }

    static void icon(String path) throws Exception {
        System.out.println("== iCon nsvc " + path);
        File work = new File("/tmp/sat-icon.nsvc");
        copy(new File(path), work);
        JdbcChannelDb db = new JdbcChannelDb(work.getAbsolutePath());
        ChannelStore store = new ChannelStore();
        store.load(db);
        check("edit flag", store.canEditSatellites(db), "false");
        check("delete flag", store.canDeleteSatellites(db), "false");
        List<Satellite> ordered = store.satellitesInOrder();
        check("has satellites", ordered.size() > 2, "count " + ordered.size());
        Satellite last = ordered.get(ordered.size() - 1);
        Satellite first = ordered.get(0);
        String before = order(store);
        int channelsBefore = store.size();
        MoveResult r = store.moveSatellite(last, 1);
        check("move last to 1 -> OK", r.status == MoveResult.OK, "status " + r.status);
        check("now first", store.satellitesInOrder().get(0).id == last.id, order(store));
        check("place reports 1", store.satellitePlace(last.id) == 1, "place " + store.satellitePlace(last.id));
        check("same place again -> NO_CHANGE", store.moveSatellite(last, 1).status == MoveResult.NO_CHANGE, "changed");
        check("channels untouched by a move", store.size() == channelsBefore, "size changed");
        check("rename ok", store.renameSatellite(last, "قمر الاختبار"), "refused");
        check("empty rename refused", !store.renameSatellite(last, "   "), "accepted");
        store.flush(db);
        db.close();
        JdbcChannelDb back = new JdbcChannelDb(work.getAbsolutePath());
        ChannelStore s2 = new ChannelStore();
        s2.load(back);
        check("order survived", s2.satellitesInOrder().get(0).id == last.id, order(s2));
        Satellite again = s2.satellite(last.id);
        check("name survived", again != null && "قمر الاختبار".equals(again.name),
                again == null ? "gone" : again.name);
        check("every satellite still there", s2.satellitesInOrder().size() == ordered.size(),
                "count " + s2.satellitesInOrder().size());
        check("every channel still there", s2.size() == channelsBefore, "count " + s2.size());
        back.close();

        // deletion on its own copy, so nothing above is disturbed
        File del = new File("/tmp/sat-icon-del.nsvc");
        copy(new File(path), del);
        JdbcChannelDb ddb = new JdbcChannelDb(del.getAbsolutePath());
        ChannelStore ds = new ChannelStore();
        ds.load(ddb);
        List<Satellite> all = ds.satellitesInOrder();
        Satellite victim = all.get(all.size() - 1);
        int satCount = all.size();
        int total = ds.size();
        int mine = 0;
        for (Channel c : ds.all(ChannelStore.TV)) if (c.satId == victim.id) mine++;
        for (Channel c : ds.all(ChannelStore.RADIO)) if (c.satId == victim.id) mine++;
        int removed = ds.deleteSatellite(victim);
        check("delete removes its channels", removed == mine, "removed " + removed + " of " + mine);
        ds.flush(ddb);
        ddb.close();
        JdbcChannelDb dback = new JdbcChannelDb(del.getAbsolutePath());
        ChannelStore s3 = new ChannelStore();
        s3.load(dback);
        check("satellite gone", s3.satellite(victim.id) == null, "still there");
        check("satellite count down by one", s3.satellitesInOrder().size() == satCount - 1,
                "count " + s3.satellitesInOrder().size());
        check("channels gone from the file", s3.size() == total - mine, "count " + s3.size());
        check("its transponders gone", s3.transpondersOf(victim.id).isEmpty(), "left over");
        check("first satellite still there", s3.satellite(first.id) != null, "lost");
        dback.close();
        System.out.println("  (order before: " + before + ")");
    }

    static void sqlbox(String path) throws Exception {
        System.out.println("== Hero/StarNet sqlite " + path);
        File work = new File("/tmp/sat-sqlbox.bin");
        copy(new File(path), work);
        SqlBoxDb db = new SqlBoxDb(new JdbcSql(work.getAbsolutePath()));
        ChannelStore store = new ChannelStore();
        store.load(db);
        check("edit flag", store.canEditSatellites(db), "false");
        check("delete flag is off here", !store.canDeleteSatellites(db), "on");
        List<Satellite> ordered = store.satellitesInOrder();
        check("has satellites", ordered.size() > 1, "count " + ordered.size());
        Satellite last = ordered.get(ordered.size() - 1);
        check("move last to 1 -> OK", store.moveSatellite(last, 1).status == MoveResult.OK, "refused");
        check("rename ok", store.renameSatellite(last, "قمر الاختبار"), "refused");
        int total = store.size();
        store.flush(db);
        db.close();
        SqlBoxDb back = new SqlBoxDb(new JdbcSql(work.getAbsolutePath()));
        ChannelStore s2 = new ChannelStore();
        s2.load(back);
        check("order survived", s2.satellitesInOrder().get(0).id == last.id, order(s2));
        Satellite again = s2.satellite(last.id);
        check("name survived", again != null && "قمر الاختبار".equals(again.name),
                again == null ? "gone" : again.name);
        check("channels still there", s2.size() == total, "count " + s2.size());
        back.close();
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
