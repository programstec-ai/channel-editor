import com.programstec.channeleditor.core.*;
import com.programstec.channeleditor.test.JdbcChannelDb;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.*;

/**
 * Reproduces what the screen does when a search is on and a channel is moved:
 * mainView = the channels that match the search (staged ones excluded), numbered by
 * store.setRowNumbers(mainView, isFiltered()) with isFiltered() true, then the move is
 * committed with store.moveTo(one, typedNumber) exactly as ChannelsActivity does.
 */
public class SearchMoveProbe {

    static ChannelStore store;
    static List<Channel> tvList;

    static void dump(String label, List<Channel> view, String query) {
        System.out.println("--- " + label + " (query=" + query + ")");
        int i = 0;
        for (Channel c : view) {
            System.out.println(String.format("  row %d  fileIdx %d  sat %d  %s",
                    store.displayNumber(c), c.idx + 1, c.satId, c.name));
            if (++i >= 12) { System.out.println("  ..."); break; }
        }
    }

    static List<Channel> filtered(String query) {
        List<Channel> out = new ArrayList<Channel>();
        for (Channel c : tvList) if (NameSearch.matches(c.name, query)) out.add(c);
        return out;
    }

    public static void main(String[] a) throws Exception {
        File src = new File(a.length > 0 ? a[0] : "/downloads/SVC_261116_ar2.nsvc");
        File work = new File("/tmp/searchmove.nsvc");
        Files.copy(Paths.get(src.getAbsolutePath()), Paths.get(work.getAbsolutePath()),
                java.nio.file.StandardCopyOption.REPLACE_EXISTING);

        JdbcChannelDb db = new JdbcChannelDb(work.getAbsolutePath());
        store = new ChannelStore();
        store.load(db);
        tvList = store.all(ChannelStore.TV);
        System.out.println("TV channels: " + tvList.size() + "  satellites: " + store.satellites().size());

        // A search that matches channels on more than one satellite.
        String query = null;
        for (String q : new String[]{"a", "e", "ق", "ا", "1"}) {
            List<Channel> f = filtered(q);
            Set<Integer> sats = new HashSet<Integer>();
            for (Channel c : f) sats.add(c.satId);
            if (f.size() >= 6 && f.size() <= 60 && sats.size() >= 2) { query = q; break; }
        }
        if (query == null) query = "a";
        List<Channel> mainView = filtered(query);

        store.setRowNumbers(mainView, false);  // a search is on: one continuous run, no per-satellite restart
        dump("filtered view as the screen numbers it", mainView, query);

        // Every number that appears more than once in the view: the first row wins the lookup.
        Map<Integer, Integer> counts = new HashMap<Integer, Integer>();
        for (Channel c : mainView) {
            Integer n = Integer.valueOf(store.displayNumber(c));
            counts.put(n, Integer.valueOf(counts.containsKey(n) ? counts.get(n).intValue() + 1 : 1));
        }
        int dup = 0;
        for (Integer n : counts.keySet()) if (counts.get(n).intValue() > 1) dup++;
        System.out.println("distinct row numbers: " + counts.size() + "   numbers used more than once: " + dup);

        // The row he reads a number on, in the third block, and the move typed with that number.
        Channel moving = mainView.get(mainView.size() - 1);
        Channel target = mainView.get(mainView.size() - 2);
        int wanted = store.displayNumber(target);
        System.out.println("\nmoving: [" + moving.name + "] fileIdx " + (moving.idx + 1) + " sat " + moving.satId);
        System.out.println("target row he read: number " + wanted + " = [" + target.name
                + "] fileIdx " + (target.idx + 1) + " sat " + target.satId);

        List<Channel> one = new ArrayList<Channel>();
        one.add(moving);
        store.beginUndo();
        MoveResult r = store.moveTo(one, String.valueOf(wanted));
        System.out.println("move status " + r.status + " position " + r.position);

        // Where did it actually land, and which channel is right after it?
        List<Channel> after = store.all(ChannelStore.TV);
        int at = -1;
        for (int i = 0; i < after.size(); i++) if (after.get(i) == moving) { at = i; break; }
        System.out.println("landed at fileIdx " + (at + 1) + "  (sat " + moving.satId + ")");
        if (at > 0) System.out.println("  before it: [" + after.get(at - 1).name + "] sat " + after.get(at - 1).satId);
        if (at + 1 < after.size()) System.out.println("  after it:  [" + after.get(at + 1).name + "] sat " + after.get(at + 1).satId);
        System.out.println("expected: directly in front of [" + target.name + "] (fileIdx "
                + (target.idx + 1) + ", sat " + target.satId + ")");
        boolean ok = at + 1 < after.size() && after.get(at + 1) == target;
        System.out.println(ok ? "RESULT: landed where he pointed" : "RESULT: LANDED SOMEWHERE ELSE");

        // Second case: a number bigger than the filtered view has rows.
        List<Channel> mv2 = filtered(query);
        store.setRowNumbers(mv2, false);
        int beyond = mv2.size() + 5;
        Channel m2 = mv2.get(0);
        System.out.println("\ncase 2: view holds " + mv2.size() + " rows, typed number " + beyond);
        List<Channel> two = new ArrayList<Channel>();
        two.add(m2);
        store.beginUndo();
        MoveResult r2 = store.moveTo(two, String.valueOf(beyond));
        System.out.println("move status " + r2.status + " position " + r2.position);
        List<Channel> after2 = store.all(ChannelStore.TV);
        int at2 = -1;
        for (int i = 0; i < after2.size(); i++) if (after2.get(i) == m2) { at2 = i; break; }
        System.out.println("landed at fileIdx " + (at2 + 1) + " of " + after2.size());

        // Guard: even if a view somehow restarts its numbering, the row nearest the moving
        // channel wins, not the first row carrying that number.
        List<Channel> mv3 = filtered(query);
        store.setRowNumbers(mv3, true);
        Map<Integer,Integer> c3 = new HashMap<Integer,Integer>();
        int dup3 = 0;
        for (Channel c : mv3) { Integer n = Integer.valueOf(store.displayNumber(c)); c3.put(n, Integer.valueOf(c3.containsKey(n)?c3.get(n).intValue()+1:1)); }
        for (Integer n : c3.keySet()) if (c3.get(n).intValue() > 1) dup3++;
        Channel m3 = mv3.get(mv3.size() - 1);
        Channel t3 = mv3.get(mv3.size() - 2);
        int w3 = store.displayNumber(t3);
        List<Channel> three = new ArrayList<Channel>();
        three.add(m3);
        store.beginUndo();
        store.moveTo(three, String.valueOf(w3));
        List<Channel> after3 = store.all(ChannelStore.TV);
        int at3 = -1;
        for (int i = 0; i < after3.size(); i++) if (after3.get(i) == m3) { at3 = i; break; }
        boolean ok3 = at3 + 1 < after3.size() && after3.get(at3 + 1) == t3;
        System.out.println("\nguard (numbering restarted on purpose, duplicates=" + dup3 + "): "
                + (ok3 ? "landed where he pointed" : "LANDED SOMEWHERE ELSE"));
    }
}
