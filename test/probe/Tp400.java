import com.programstec.channeleditor.core.*;
import com.programstec.channeleditor.core.tp.*;
import com.programstec.channeleditor.test.JdbcChannelDb;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * The 4.0 change, run on the real 81-satellite list and on a copy of his own file:
 * the picker hands the merge a list cut down to the satellites he chose, and nothing
 * outside that choice may move.
 */
public class Tp400 {

    static final String SRC = "/downloads/SVC_261116_ar2 (1).nsvc";
    static final String LIST = "/home/sandbox/proj/ce/tplist-repo/tplist.xml";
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

    static byte[] readAll(File f) throws Exception {
        byte[] data = new byte[(int) f.length()];
        InputStream in = new FileInputStream(f);
        int off = 0;
        while (off < data.length) {
            int n = in.read(data, off, data.length - off);
            if (n <= 0) break;
            off += n;
        }
        in.close();
        return data;
    }

    static int countTpsOn(ChannelStore s, int posTenths) {
        int n = 0;
        for (Transponder t : s.transponders()) {
            Satellite sat = s.satellite(t.satId);
            if (sat != null && sat.posTenths == posTenths) n++;
        }
        return n;
    }

    static int satIdAt(ChannelStore s, int posTenths) {
        for (Satellite sat : s.satellites()) if (sat.posTenths == posTenths) return sat.id;
        return -1;
    }

    public static void main(String[] a) throws Exception {
        TpList list = TpXml.parse(readAll(new File(LIST)), TpXml.MAX_ENTRIES);
        System.out.println("list: " + list.entries.size() + " transponders, "
                + list.positions().size() + " satellites, date " + list.date);
        check("the list parses with every satellite it claims",
                list.entries.size() == 2319 && list.positions().size() == 81,
                list.entries.size() + "/" + list.positions().size());

        // ---------------------------------------------------------- filter alone
        TpList all = list.filter(list.positions());
        check("filtering on every position keeps every transponder",
                all.entries.size() == list.entries.size(), String.valueOf(all.entries.size()));
        check("the filtered list keeps its source and date",
                list.date.equals(all.date) && list.sourceName.equals(all.sourceName), all.date);

        int p1 = list.positions().get(0).intValue();
        int p2 = list.positions().get(5).intValue();
        List<Integer> two = new ArrayList<Integer>();
        two.add(Integer.valueOf(p1));
        two.add(Integer.valueOf(p2));
        TpList pair = list.filter(two);
        int want = list.entriesOf(p1).size() + list.entriesOf(p2).size();
        check("two chosen satellites keep exactly their own transponders",
                pair.entries.size() == want, pair.entries.size() + " of " + want);
        int stray = 0;
        for (TpEntry e : pair.entries) if (e.posTenths != p1 && e.posTenths != p2) stray++;
        check("no transponder of another satellite comes along", stray == 0, "stray " + stray);
        check("choosing nothing keeps nothing",
                list.filter(new ArrayList<Integer>()).entries.isEmpty(), null);

        // ---------------------------------------------------------- plan per satellite
        JdbcChannelDb db = new JdbcChannelDb(SRC);
        ChannelStore store = new ChannelStore();
        store.load(db);
        System.out.println("file: " + store.satellites().size() + " satellites, "
                + store.transponders().size() + " transponders");

        MergePlan whole = store.planMerge(list, db);
        int wholeNew = whole.newEntries.size(), wholeChanged = whole.changes.size();
        System.out.println("whole list would add " + wholeNew + " and change " + wholeChanged);

        int sumNew = 0, sumChanged = 0, badPos = 0, badExtra = 0, badChange = 0, tried = 0;
        for (Integer posObj : list.positions()) {
            int pos = posObj.intValue();
            List<Integer> one = new ArrayList<Integer>();
            one.add(posObj);
            MergePlan part = store.planMerge(list.filter(one), db);
            tried++;
            for (TpEntry e : part.newEntries) if (e.posTenths != pos) badPos++;
            for (MergePlan.Change c : part.changes) {
                Satellite sat = store.satellite(c.tp.satId);
                if (sat == null || sat.posTenths != pos) badChange++;
            }
            for (Transponder t : part.extras) {
                Satellite sat = store.satellite(t.satId);
                if (sat == null || sat.posTenths != pos) badExtra++;
            }
            sumNew += part.newEntries.size();
            sumChanged += part.changes.size();
        }
        check("every satellite was planned on its own", tried == 81, String.valueOf(tried));
        check("a chosen satellite brings no new transponder of another", badPos == 0, "bad " + badPos);
        check("a chosen satellite brings no change on another", badChange == 0, "bad " + badChange);
        check("the comparison stays inside the chosen satellite", badExtra == 0, "bad " + badExtra);
        check("the parts add up to the whole for new transponders", sumNew == wholeNew,
                sumNew + " vs " + wholeNew);
        check("the parts add up to the whole for changes", sumChanged == wholeChanged,
                sumChanged + " vs " + wholeChanged);

        // ---------------------------------------------------------- write one satellite only
        // His file already holds the whole list, so two transponders are taken out of a copy
        // first: the list then has them again, and only the chosen satellite may get them back.
        File f = new File("/tmp/t400_pick.nsvc");
        copy(new File(SRC), f);
        JdbcChannelDb d2 = new JdbcChannelDb(f.getAbsolutePath());
        ChannelStore s2 = new ChannelStore();
        s2.load(d2);

        int pick = Integer.MIN_VALUE;
        for (Integer posObj : list.positions()) {
            int id = satIdAt(s2, posObj.intValue());
            if (id < 0) continue;
            int n = 0;
            for (Transponder t : s2.transponders()) if (t.satId == id) n++;
            if (n >= 3) { pick = posObj.intValue(); break; }
        }
        check("a satellite of his own file has transponders to take out",
                pick != Integer.MIN_VALUE, "none");

        int other = Integer.MIN_VALUE;
        for (Integer posObj : list.positions()) {
            if (posObj.intValue() == pick) continue;
            if (satIdAt(s2, posObj.intValue()) >= 0) { other = posObj.intValue(); break; }
        }
        check("a second satellite of his file exists to watch", other != Integer.MIN_VALUE, "none");

        int pickId = satIdAt(s2, pick);
        List<Transponder> mine = new ArrayList<Transponder>();
        for (Transponder t : s2.transponders()) if (t.satId == pickId) mine.add(t);
        s2.flush(d2);
        // the rows are taken out of the file itself, so the copy really lacks them
        int removed = 0;
        java.sql.Connection raw =
                java.sql.DriverManager.getConnection("jdbc:sqlite:" + f.getAbsolutePath());
        for (int i = 0; i < 2 && i < mine.size(); i++) {
            java.sql.PreparedStatement ps = raw.prepareStatement("DELETE FROM _tpInfo WHERE id = ?");
            ps.setInt(1, mine.get(i).id);
            removed += ps.executeUpdate();
            ps.close();
        }
        raw.close();
        check("two transponders were taken out of the copy", removed == 2, "removed " + removed);
        d2.close();
        d2 = new JdbcChannelDb(f.getAbsolutePath());
        s2 = new ChannelStore();
        s2.load(d2);

        int mineBefore = countTpsOn(s2, pick);
        int otherBefore = countTpsOn(s2, other);
        List<Integer> one = new ArrayList<Integer>();
        one.add(Integer.valueOf(pick));
        MergePlan part = s2.planMerge(list.filter(one), d2);
        check("the list offers back exactly what was taken out",
                part.newEntries.size() == 2, String.valueOf(part.newEntries.size()));
        int bad = 0;
        for (TpEntry e : part.newEntries) if (e.posTenths != pick) bad++;
        check("nothing of another satellite is in that plan", bad == 0, "bad " + bad);

        List<Integer> onlyOther = new ArrayList<Integer>();
        onlyOther.add(Integer.valueOf(other));
        MergePlan quiet = s2.planMerge(list.filter(onlyOther), d2);
        check("choosing only the untouched satellite merges nothing", quiet.isEmpty(),
                quiet.addCount() + " additions");

        int added = s2.applyMerge(d2, part);
        check("the merge writes the chosen satellite only", added == 2, added + " of 2");
        int mineAfter = countTpsOn(s2, pick);
        check("the chosen satellite got its two back", mineAfter == mineBefore + 2,
                mineBefore + " -> " + mineAfter);
        check("the other satellite did not move", countTpsOn(s2, other) == otherBefore,
                otherBefore + " -> " + countTpsOn(s2, other));
        s2.flush(d2);
        d2.close();
        JdbcChannelDb d3 = new JdbcChannelDb(f.getAbsolutePath());
        ChannelStore s3 = new ChannelStore();
        s3.load(d3);
        check("it survives a reload", countTpsOn(s3, pick) == mineBefore + 2,
                String.valueOf(countTpsOn(s3, pick)));
        d3.close();
        System.out.println("wrote 2 transponders on position " + pick
                + ", left position " + other + " at " + otherBefore);

        // ---------------------------------------------------------- a satellite the file lacks
        int missing = -1;
        for (int cand = 10; cand <= 1800 && missing < 0; cand += 10) {
            if (satIdAt(store, cand) < 0) missing = cand;
        }
        check("a position outside his file was found", missing >= 0, "none");
        if (missing >= 0) {
            TpList synthetic = new TpList();
            synthetic.sourceName = list.sourceName;
            synthetic.date = list.date;
            synthetic.entries.add(new TpEntry(missing, "Test Bird", 12000, 27500, TpEntry.H, "DVB-S"));
            synthetic.entries.add(new TpEntry(missing, "Test Bird", 12100, 27500, TpEntry.V, "DVB-S"));
            synthetic.entries.add(new TpEntry(p1, "Other", 12050, 27500, TpEntry.H, "DVB-S"));
            List<Integer> onlyNew = new ArrayList<Integer>();
            onlyNew.add(Integer.valueOf(missing));
            MergePlan part2 = store.planMerge(synthetic.filter(onlyNew), db);
            boolean addedSat = part2.newSatellites.size() == 1
                    && part2.newSatellites.get(0).posTenths == missing;
            boolean blocked = part2.newSatellites.isEmpty()
                    && part2.blockedPositions.contains(Integer.valueOf(missing));
            check("a satellite the file lacks is added alone or named as unmatched",
                    addedSat || blocked,
                    "new " + part2.newSatellites.size() + ", blocked " + part2.blockedPositions);
            int wrong = 0;
            for (TpEntry e : part2.newEntries) if (e.posTenths != missing) wrong++;
            check("nothing of another satellite slips in", wrong == 0, "wrong " + wrong);
            check("and no more than its own two transponders are offered",
                    part2.newEntries.size() <= 2, String.valueOf(part2.newEntries.size()));
        }

        db.close();
        System.out.println("RESULT pass=" + pass + " fail=" + fail);
        if (fail > 0) System.exit(1);
    }
}
