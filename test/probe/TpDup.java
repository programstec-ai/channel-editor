import com.programstec.channeleditor.core.*;
import com.programstec.channeleditor.test.JdbcChannelDb;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** The 4.2 duplicate groups and the one-step undo, on a copy of his own file. */
public class TpDup {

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

    static List<String> order(ChannelStore s) {
        List<String> out = new ArrayList<String>();
        for (Channel c : s.all(ChannelStore.TV)) out.add(c.id + ":" + c.idx + ":" + c.name);
        return out;
    }

    public static void main(String[] a) throws Exception {
        File f = new File("/tmp/t402_dup.nsvc");
        copy(new File(SRC), f);
        JdbcChannelDb db = new JdbcChannelDb(f.getAbsolutePath());
        ChannelStore s = new ChannelStore();
        s.load(db);

        // ---- duplicates
        List<List<Channel>> groups = s.duplicateGroups(ChannelStore.TV);
        check("duplicate groups were found", !groups.isEmpty(), "none");
        int inside = 0;
        boolean allSame = true, allTwo = true;
        Set<Long> seen = new HashSet<Long>();
        for (List<Channel> g : groups) {
            if (g.size() < 2) allTwo = false;
            String first = g.get(0).name == null ? "" : g.get(0).name.trim().toLowerCase();
            for (Channel c : g) {
                inside++;
                String n = c.name == null ? "" : c.name.trim().toLowerCase();
                if (!n.equals(first)) allSame = false;
                if (!seen.add(Long.valueOf(c.id))) allSame = false;
            }
        }
        check("every group holds at least two channels", allTwo, "a group of one");
        check("every group holds one name only", allSame, "two names in a group");
        check("no channel appears in two groups", seen.size() == inside, "a channel twice");
        int big = 0;
        for (List<Channel> g : groups) if (g.size() > 2) big++;
        System.out.println("  groups " + groups.size() + ", copies " + inside + " of " + s.all(ChannelStore.TV).size()
                + ", groups over two " + big);

        // ---- undo of a swap
        List<String> before = order(s);
        Channel c1 = s.atPosition(ChannelStore.TV, 1500);
        Channel c2 = s.atPosition(ChannelStore.TV, 15);
        s.beginUndo();
        s.swapPositions(c1, c2);
        check("the swap changed the order", !order(s).equals(before), "nothing changed");
        check("undo says it has something to do", s.canUndo(), "empty");
        check("undo ran", s.undo(), "refused");
        check("the order came back exactly", order(s).equals(before), "order differs");
        check("a second undo does nothing", !s.undo(), "ran twice");
        check("after the undo the store is clean again", !s.isDirty(), "still dirty");

        // ---- undo of a delete, then a save
        before = order(s);
        List<Channel> one = new ArrayList<Channel>();
        one.add(s.atPosition(ChannelStore.TV, 1500));
        long goneId = one.get(0).id;
        s.beginUndo();
        s.delete(one);
        check("the delete took one out", s.all(ChannelStore.TV).size() == before.size() - 1, "size");
        s.undo();
        check("the deleted channel is back", s.all(ChannelStore.TV).size() == before.size(), "size");
        check("it is back at its own place", order(s).equals(before), "order differs");
        check("and it is the same channel", s.atPosition(ChannelStore.TV, 1500) != null
                && s.atPosition(ChannelStore.TV, 1500).id == goneId, "wrong channel");
        s.flush(db);
        s.forgetUndo();
        db.close();
        JdbcChannelDb r = new JdbcChannelDb(f.getAbsolutePath());
        ChannelStore back = new ChannelStore();
        back.load(r);
        check("after the save the file still has every channel", back.all(ChannelStore.TV).size() == before.size(),
                "size " + back.all(ChannelStore.TV).size());
        check("and the undone channel is still there", back.atPosition(ChannelStore.TV, 1500) != null
                && back.atPosition(ChannelStore.TV, 1500).id == goneId, "missing");

        // ---- undo of a replace
        Channel x = back.atPosition(ChannelStore.TV, 1500);
        Channel y = back.atPosition(ChannelStore.TV, 15);
        List<String> beforeReplace = new ArrayList<String>();
        for (Channel c : back.all(ChannelStore.TV)) beforeReplace.add(c.id + ":" + c.idx);
        back.beginUndo();
        back.replaceWith(x, y);
        back.undo();
        List<String> afterUndo = new ArrayList<String>();
        for (Channel c : back.all(ChannelStore.TV)) afterUndo.add(c.id + ":" + c.idx);
        check("the replace was taken back", afterUndo.equals(beforeReplace), "differs");

        // ---- one undo only
        check("undo is empty after it ran", !back.canUndo(), "still there");
        r.close();
        System.out.println("RESULT pass=" + pass + " fail=" + fail);
    }
}
