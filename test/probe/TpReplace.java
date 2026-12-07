import com.programstec.channeleditor.core.*;
import com.programstec.channeleditor.test.JdbcChannelDb;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

/** The 4.1 replace-two-channels action, on a copy of his own file through the same store. */
public class TpReplace {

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

    static java.util.Map<Integer, Integer> idxCounts(ChannelStore s) {
        java.util.Map<Integer, Integer> m = new java.util.TreeMap<Integer, Integer>();
        for (Channel c : s.all(ChannelStore.TV)) {
            Integer k = Integer.valueOf(c.idx);
            Integer n = m.get(k);
            m.put(k, Integer.valueOf(n == null ? 1 : n.intValue() + 1));
        }
        return m;
    }

    static boolean numbered(ChannelStore s) {
        List<Channel> list = s.all(ChannelStore.TV);
        for (int i = 0; i < list.size(); i++) if (list.get(i).idx != i) return false;
        return true;
    }

    static Channel find(ChannelStore s, long id) {
        for (Channel c : s.all(ChannelStore.TV)) if (c.id == id) return c;
        for (Channel c : s.all(ChannelStore.RADIO)) if (c.id == id) return c;
        return null;
    }

    static String nameAt(ChannelStore s, int number) {
        Channel c = s.atPosition(ChannelStore.TV, number);
        return c == null ? null : c.name;
    }

    public static void main(String[] a) throws Exception {
        File src = new File(SRC);
        File f = new File("/tmp/t401_replace.nsvc");
        copy(src, f);
        JdbcChannelDb db = new JdbcChannelDb(f.getAbsolutePath());
        ChannelStore s = new ChannelStore();
        s.load(db);
        int total = s.all(ChannelStore.TV).size();
        System.out.println("TV channels " + total);

        // his example: two channels with the same name at two numbers
        Channel first = s.atPosition(ChannelStore.TV, 1500);
        Channel second = s.atPosition(ChannelStore.TV, 15);
        check("a channel at 1500", first != null, null);
        check("a channel at 15", second != null, null);
        if (first == null || second == null) { db.close(); return; }

        java.util.Map<Integer, Integer> numbersBefore = idxCounts(s);
        String n1 = first.name, n2 = second.name;
        int tp1 = first.tpId, tp2 = second.tpId;
        long id1 = first.id, id2 = second.id;

        // ---- swap
        check("the swap is accepted", s.swapPositions(first, second), "refused");
        check("the first name is now at 15", n1.equals(nameAt(s, 15)), nameAt(s, 15));
        check("the second name is now at 1500", n2.equals(nameAt(s, 1500)), nameAt(s, 1500));
        check("the transponders did not move", s.atPosition(ChannelStore.TV, 15).tpId == tp1
                && s.atPosition(ChannelStore.TV, 1500).tpId == tp2, "tp changed");
        check("the numbers are the same set as before the swap", idxCounts(s).equals(numbersBefore), "numbers changed");
        check("the list size did not change", s.all(ChannelStore.TV).size() == total, "size changed");
        check("the same channel twice is refused", !s.swapPositions(first, first), "accepted");
        check("a radio channel cannot be swapped with a TV one",
                !s.swapPositions(first, s.all(ChannelStore.RADIO).isEmpty()
                        ? first : s.all(ChannelStore.RADIO).get(0)), "accepted");

        // swap back, and the order is the original one again
        s.swapPositions(s.atPosition(ChannelStore.TV, 15), s.atPosition(ChannelStore.TV, 1500));
        check("swapping back restores the order", n1.equals(nameAt(s, 1500)) && n2.equals(nameAt(s, 15)), "order");

        // ---- delete one and move the other into its place
        first = s.atPosition(ChannelStore.TV, 1500);
        second = s.atPosition(ChannelStore.TV, 15);
        int impact = s.replaceImpact(first, second);
        check("the impact is counted", impact > 0, "impact " + impact);
        int changed = s.replaceWith(first, second);
        check("the replace is accepted", changed == impact, changed + " vs " + impact);
        check("the replaced channel is gone from its number", s.atPosition(ChannelStore.TV, 1500) == null
                || s.atPosition(ChannelStore.TV, 1500).id != id1, "still there");
        check("the replacement is at the replaced number", s.atPosition(ChannelStore.TV, 1500) != null
                && s.atPosition(ChannelStore.TV, 1500).id == id2, "not there");
        check("the replacement kept its own transponder", s.atPosition(ChannelStore.TV, 1500).tpId == tp2, "tp changed");
        check("one channel left the list", s.all(ChannelStore.TV).size() == total - 1, "size " + s.all(ChannelStore.TV).size());
        check("the numbers are 1..n with no gap", numbered(s), "a gap");
        check("the replaced channel cannot be found by id any more", find(s, id1) == null, "still found");
        check("the replacement is still found by id", find(s, id2) != null, "lost");

        // ---- and it survives the save
        s.flush(db);
        db.close();
        JdbcChannelDb r = new JdbcChannelDb(f.getAbsolutePath());
        ChannelStore back = new ChannelStore();
        back.load(r);
        check("after the save the list is one shorter", back.all(ChannelStore.TV).size() == total - 1,
                "size " + back.all(ChannelStore.TV).size());
        check("after the save the replacement is at 1500", back.atPosition(ChannelStore.TV, 1500) != null
                && back.atPosition(ChannelStore.TV, 1500).id == id2, "missing");
        check("after the save the replaced channel is gone", find(back, id1) == null, "still found");
        check("after the save the numbers are 1..n", numbered(back), "a gap");
        check("after the save the names still read", n2.equals(back.atPosition(ChannelStore.TV, 1500).name),
                back.atPosition(ChannelStore.TV, 1500).name);
        r.close();
        System.out.println("RESULT pass=" + pass + " fail=" + fail);
    }
}
