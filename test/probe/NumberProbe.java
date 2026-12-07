import com.programstec.channeleditor.core.*;
import com.programstec.channeleditor.test.JdbcChannelDb;

import java.nio.file.Files;
import java.nio.file.Paths;
import java.sql.*;
import java.util.*;

/**
 * The number on a row follows the filter: a filtered view counts its own rows from one and
 * restarts at every satellite in it; with nothing filtered the numbers are the file's own.
 * The stored numbers never move because of a filter.
 */
public class NumberProbe {
    static int fails = 0;

    static void ok(boolean c, String what) {
        System.out.println((c ? "OK   " : "FAIL ") + what);
        if (!c) fails++;
    }

    /** svc_idx of every channel, read straight from the file. */
    static Map<Long, Integer> stored(String path) throws Exception {
        Map<Long, Integer> out = new TreeMap<Long, Integer>();
        Connection cn = DriverManager.getConnection("jdbc:sqlite:" + path);
        Statement st = cn.createStatement();
        ResultSet rs = st.executeQuery("select id, svc_idx from _svcInfo order by id");
        while (rs.next()) out.put(Long.valueOf(rs.getLong(1)), Integer.valueOf(rs.getInt(2)));
        rs.close();
        st.close();
        cn.close();
        return out;
    }

    static ViewMode mode(int kind, int satScope) {
        ViewMode m = new ViewMode();
        m.mode = kind;
        m.satScope = satScope;
        m.satId = satScope;
        return m;
    }

    public static void main(String[] a) throws Exception {
        Class.forName("org.sqlite.JDBC");
        String work = a[0];
        Map<Long, Integer> before = stored(work);

        JdbcChannelDb db = new JdbcChannelDb(work);
        ChannelStore store = new ChannelStore();
        store.nameField = NameField.icon();
        store.load(db);

        // ---------------------------------------------------------- nothing filtered
        List<Channel> allTv = store.all(ChannelStore.TV);
        store.setRowNumbers(allTv, false);
        boolean oneRun = true;
        for (int i = 0; i < allTv.size(); i++) {
            if (store.displayNumber(allTv.get(i)) != i + 1) oneRun = false;
        }
        ok(oneRun, "nothing filtered: one run 1 to " + allTv.size() + " in the file's order");
        int sameAsFile = 0;
        for (Channel c : allTv) if (store.displayNumber(c) == c.idx + 1) sameAsFile++;
        System.out.println("     " + sameAsFile + " of " + allTv.size()
                + " rows carry exactly the number the file holds for them");

        // ---------------------------------------------------------- one satellite
        Map<Integer, Integer> counts = new LinkedHashMap<Integer, Integer>();
        for (Channel c : store.all(ChannelStore.TV)) {
            Integer was = counts.get(Integer.valueOf(c.satId));
            counts.put(Integer.valueOf(c.satId), Integer.valueOf(was == null ? 1 : was.intValue() + 1));
        }
        int sat = 0, best = -1;
        for (Map.Entry<Integer, Integer> e : counts.entrySet()) {
            if (e.getValue().intValue() > best) { best = e.getValue().intValue(); sat = e.getKey().intValue(); }
        }
        String satName = store.satellite(sat) == null ? "?" : store.satellite(sat).name;

        List<Channel> satView = store.view(mode(ViewMode.SAT_TV, sat));
        store.setRowNumbers(satView, true);
        boolean oneToOne = true;
        for (int i = 0; i < satView.size(); i++) {
            if (store.displayNumber(satView.get(i)) != i + 1) oneToOne = false;
        }
        ok(oneToOne, "filtered to " + satName + ": its " + satView.size() + " channels run 1 to "
                + satView.size());

        // ---------------------------------------------------------- encrypted only, one satellite
        List<Channel> encView = store.view(mode(ViewMode.TV_ENC, sat));
        store.setRowNumbers(encView, true);
        boolean encRuns = !encView.isEmpty();
        int encWrong = 0;
        for (int i = 0; i < encView.size(); i++) {
            if (encView.get(i).cas != 1) encRuns = false;
            if (store.displayNumber(encView.get(i)) != i + 1) { encRuns = false; encWrong++; }
        }
        ok(encRuns, "encrypted only in " + satName + ": " + encView.size()
                + " rows run 1 to " + encView.size() + ", not from the file's numbers");

        // ---------------------------------------------------------- encrypted only, every satellite
        List<Channel> encAll = store.view(mode(ViewMode.TV_ENC, -1));
        store.setRowNumbers(encAll, true);
        Set<Integer> started = new HashSet<Integer>();
        boolean eachStartsAtOne = true;
        int groups = 0;
        for (Channel c : encAll) {
            if (started.add(Integer.valueOf(c.satId))) {
                groups++;
                if (store.displayNumber(c) != 1) eachStartsAtOne = false;
            }
        }
        ok(eachStartsAtOne, "encrypted only, every satellite: each of the " + groups
                + " satellites starts at 1");

        // ---------------------------------------------------------- the boxes read the same numbers
        store.setRowNumbers(encView, true);
        Channel firstEnc = encView.get(0);
        int place = store.placeForDisplayNumber(store.all(ChannelStore.TV),
                new ArrayList<Channel>(), 1);
        ok(place == firstEnc.idx + 1, "a typed 1 in the move box means the first row on screen"
                + " (file place " + place + ")");
        Channel byNumber = store.atPosition(ChannelStore.TV, 1);
        ok(byNumber != null && byNumber.id == firstEnc.id,
                "the replace box at 1 picks the first row on screen");

        // ---------------------------------------------------------- a save after filtering
        store.flush(db);
        ok(before.equals(stored(work)), "a save after filtering left every stored number identical");
        ok(!store.isDirty(), "the save had nothing to write");
        db.close();
        ok(Arrays.equals(Files.readAllBytes(Paths.get(a[1])), Files.readAllBytes(Paths.get(work))),
                "the working file is byte for byte the one that was opened");

        // ---------------------------------------------------------- a move moves the number with it
        JdbcChannelDb db2 = new JdbcChannelDb(work);
        ChannelStore moved = new ChannelStore();
        moved.nameField = NameField.icon();
        moved.load(db2);
        moved.setRowNumbers(moved.all(ChannelStore.TV), false);
        Channel victim = moved.all(ChannelStore.TV).get(1200);
        int was = moved.displayNumber(victim);
        List<Channel> one = new ArrayList<Channel>();
        one.add(victim);
        MoveResult r = moved.moveTo(one, "5");
        moved.setRowNumbers(moved.all(ChannelStore.TV), false);
        ok(r.status == MoveResult.OK && moved.displayNumber(victim) == 5,
                "a moved channel takes the number of the place it lands in (was " + was + ", now "
                        + moved.displayNumber(victim) + ")");
        db2.close();

        System.out.println(fails == 0 ? "ALL OK" : fails + " FAILED");
        if (fails != 0) System.exit(1);
    }
}
