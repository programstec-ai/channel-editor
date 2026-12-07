import com.programstec.channeleditor.core.*;

import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.*;

/** The same numbering check on a text format: xml and chl. */
public class NumberProbe2 {
    static int fails = 0;

    static void ok(boolean c, String what) {
        System.out.println((c ? "OK   " : "FAIL ") + what);
        if (!c) fails++;
    }

    public static void main(String[] a) throws Exception {
        byte[] data = Files.readAllBytes(Paths.get(a[0]));
        String kind;
        ChannelDb db;
        if (XmlBoxDb.looksLike(data)) {
            kind = "xml";
            db = XmlBoxDb.parse(data);
        } else if (ChlDoc.looksLike(data)) {
            kind = "chl";
            db = new ChlDb(ChlDoc.parse(data));
        } else {
            System.out.println("SKIP " + a[0] + ": not xml or chl");
            return;
        }
        System.out.println("== " + kind + " " + a[0]);

        ChannelStore store = new ChannelStore();
        store.load(db);

        store.setRowNumbers(store.all(ChannelStore.TV), false);
        boolean keeps = true;
        for (int type = 0; type < 2; type++) {
            for (Channel c : store.all(type)) if (store.displayNumber(c) != c.idx + 1) keeps = false;
        }
        ok(keeps, "every satellite on screen: each row keeps the file's own number");

        Map<Integer, Integer> counts = new LinkedHashMap<Integer, Integer>();
        for (Channel c : store.all(ChannelStore.TV)) {
            Integer was = counts.get(Integer.valueOf(c.satId));
            counts.put(Integer.valueOf(c.satId), Integer.valueOf(was == null ? 1 : was.intValue() + 1));
        }
        int sat = 0, best = -1;
        for (Map.Entry<Integer, Integer> e : counts.entrySet()) {
            if (e.getValue().intValue() > best) { best = e.getValue().intValue(); sat = e.getKey().intValue(); }
        }
        String name = store.satellite(sat) == null ? "?" : store.satellite(sat).name;
        List<Channel> view = new ArrayList<Channel>();
        for (Channel c : store.all(ChannelStore.TV)) if (c.satId == sat) view.add(c);
        store.setRowNumbers(view, true);
        int n = 0;
        boolean fromOne = true;
        for (Channel c : store.all(ChannelStore.TV)) {
            if (c.satId != sat) continue;
            n++;
            if (store.displayNumber(c) != n) fromOne = false;
        }
        ok(n > 0 && fromOne, "filtered to " + name + ": its " + n + " channels run 1 to " + n);

        // every satellite on screen inside a filter: each one counts from one
        store.setRowNumbers(store.all(ChannelStore.TV), true);
        boolean othersStartAtOne = true;
        Set<Integer> started = new HashSet<Integer>();
        for (Channel c : store.all(ChannelStore.TV)) {
            if (c.satId == sat) continue;
            if (!started.contains(Integer.valueOf(c.satId))) {
                started.add(Integer.valueOf(c.satId));
                if (store.displayNumber(c) != 1) othersStartAtOne = false;
            }
        }
        ok(othersStartAtOne, "every other satellite also starts at 1 (" + started.size() + " of them)");

        if ("xml".equals(kind)) {
            store.flush(db);
            ok(Arrays.equals(data, ((XmlBoxDb) db).toBytes()),
                    "a save after filtering left the file byte for byte the same");
        } else {
            store.flush(db);
            System.out.println("NOTE chl: bytes checked by the caller");
        }
        System.out.println(fails == 0 ? "ALL OK" : fails + " FAILED");
        if (fails != 0) System.exit(1);
    }
}
