import com.programstec.channeleditor.core.*;
import com.programstec.channeleditor.core.tp.TpEntry;

import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The write side of a .chl file, checked record by record: a save with no edits must
 * give the file back unchanged, and every kind of edit must change only the records
 * that edit touches while the index record keeps counting exactly what follows it.
 */
public class ChlSaveProbe {

    static int fails = 0;
    static int checks = 0;

    static void check(String what, boolean ok, String detail) {
        checks++;
        if (!ok) fails++;
        System.out.println((ok ? "PASS  " : "FAIL  ") + what + (detail == null || detail.isEmpty() ? "" : "   [" + detail + "]"));
    }

    static byte[] read(String p) throws Exception {
        File f = new File(p);
        byte[] d = new byte[(int) f.length()];
        DataInputStream in = new DataInputStream(new FileInputStream(f));
        in.readFully(d);
        in.close();
        return d;
    }

    interface Edit {
        void run(ChannelStore store, ChlDb db) throws Exception;
    }

    static ChlDoc parse(byte[] data) throws Exception {
        return ChlDoc.parse(data);
    }

    /** Loads the file the way the app does, runs the edit, flushes and returns the bytes a save would write. */
    static byte[] apply(byte[] in, Edit edit) throws Exception {
        ChlDoc doc = parse(in);
        ChlDb db = new ChlDb(doc);
        ChannelStore store = new ChannelStore();
        store.nameField = NameField.text();
        store.load(db);
        edit.run(store, db);
        store.flush(db);
        return ChlWriter.toBytes(doc);
    }

    /** Each record's bytes, keyed by its kind and its place among the records of that kind. */
    static Map<String, byte[]> records(byte[] data) throws Exception {
        ChlDoc doc = parse(data);
        Map<String, byte[]> out = new LinkedHashMap<String, byte[]>();
        if (doc.index != null) out.put("index", slice(data, doc.index));
        put(out, data, "sat", doc.sats);
        put(out, data, "tp", doc.tps);
        put(out, data, "fav", doc.favs);
        put(out, data, "ch", doc.chans);
        return out;
    }

    static void put(Map<String, byte[]> out, byte[] data, String kind, List<ChlDoc.Obj> list) {
        for (int i = 0; i < list.size(); i++) out.put(kind + "@" + i, slice(data, list.get(i)));
    }

    static byte[] slice(byte[] data, ChlDoc.Obj o) {
        byte[] b = new byte[o.end - o.start];
        System.arraycopy(data, o.start, b, 0, b.length);
        return b;
    }

    /** The records whose bytes differ between two files, plus the ones that came and went. */
    static List<String> diff(byte[] before, byte[] after) throws Exception {
        Map<String, byte[]> a = records(before);
        Map<String, byte[]> b = records(after);
        List<String> out = new ArrayList<String>();
        for (Map.Entry<String, byte[]> e : a.entrySet()) {
            byte[] other = b.get(e.getKey());
            if (other == null) out.add("-" + e.getKey());
            else if (!java.util.Arrays.equals(e.getValue(), other)) out.add(e.getKey());
        }
        for (String k : b.keySet()) if (!a.containsKey(k)) out.add("+" + k);
        return out;
    }

    /** The index record must count exactly the records that follow it. */
    static void checkIndex(String label, byte[] data) throws Exception {
        ChlDoc doc = parse(data);
        int tv = 0;
        int radio = 0;
        for (ChlDoc.Obj o : doc.chans) {
            if ("TV".equals(o.str("TVType"))) tv++;
            else radio++;
        }
        boolean ok = doc.index.num("Sat") == doc.sats.size()
                && doc.index.num("TP") == doc.tps.size()
                && doc.index.num("ChTV") == tv
                && doc.index.num("CHRadio") == radio
                && doc.index.num("FAV") == doc.favs.size();
        check(label + ": index counts match the records", ok,
                "index Sat=" + doc.index.num("Sat") + " TP=" + doc.index.num("TP")
                        + " ChTV=" + doc.index.num("ChTV") + " CHRadio=" + doc.index.num("CHRadio")
                        + " FAV=" + doc.index.num("FAV") + " | records sats=" + doc.sats.size()
                        + " tps=" + doc.tps.size() + " tv=" + tv + " radio=" + radio + " favs=" + doc.favs.size());
    }

    /** Every favourite entry still names a channel the file holds. */
    static void checkFavourites(String label, byte[] data) throws Exception {
        ChlDoc doc = parse(data);
        java.util.Set<String> have = new java.util.HashSet<String>();
        for (ChlDoc.Obj o : doc.chans) have.add(o.num("TPIndex") + "-" + o.num("SID"));
        int bad = 0;
        int total = 0;
        for (ChlDoc.Obj f : doc.favs) {
            for (String e : f.list("TVChs")) { total++; if (!have.contains(e)) bad++; }
            for (String e : f.list("RadioChs")) { total++; if (!have.contains(e)) bad++; }
        }
        check(label + ": every favourite entry resolves", bad == 0, total + " entries, " + bad + " dangling");
    }

    /** Every channel names a transponder the file holds, every transponder names a satellite, and no number repeats. */
    static void checkRefs(String label, byte[] data) throws Exception {
        ChlDoc doc = parse(data);
        java.util.Set<Integer> tpIdx = new java.util.HashSet<Integer>();
        for (ChlDoc.Obj o : doc.tps) tpIdx.add(Integer.valueOf(o.num("Index")));
        java.util.Set<Integer> satIdx = new java.util.HashSet<Integer>();
        for (ChlDoc.Obj o : doc.sats) satIdx.add(Integer.valueOf(o.num("Index")));
        int badTp = 0;
        int badSat = 0;
        for (ChlDoc.Obj c : doc.chans) if (!tpIdx.contains(Integer.valueOf(c.num("TPIndex")))) badTp++;
        for (ChlDoc.Obj t : doc.tps) if (!satIdx.contains(Integer.valueOf(t.num("SatIndex")))) badSat++;
        check(label + ": every channel finds its transponder and satellite", badTp == 0 && badSat == 0,
                "channels without a transponder " + badTp + ", transponders without a satellite " + badSat);
        java.util.Set<Integer> chNums = new java.util.HashSet<Integer>();
        for (ChlDoc.Obj c : doc.chans) chNums.add(Integer.valueOf(c.num("Index")));
        java.util.Set<Integer> tpNums = new java.util.HashSet<Integer>();
        for (ChlDoc.Obj t : doc.tps) tpNums.add(Integer.valueOf(t.num("Index")));
        java.util.Set<Integer> satNums = new java.util.HashSet<Integer>();
        for (ChlDoc.Obj t : doc.sats) satNums.add(Integer.valueOf(t.num("Index")));
        boolean uniq = chNums.size() == doc.chans.size() && tpNums.size() == doc.tps.size()
                && satNums.size() == doc.sats.size();
        boolean runs = chNums.size() == doc.chans.size() && tpNums.size() == doc.tps.size()
                && satNums.size() == doc.sats.size()
                && chNums.contains(Integer.valueOf(doc.chans.size() - 1))
                && tpNums.contains(Integer.valueOf(doc.tps.size() - 1))
                && satNums.contains(Integer.valueOf(doc.sats.size() - 1));
        check(label + ": the record numbers are unique and run from zero", uniq && runs,
                "channels " + chNums.size() + "/" + doc.chans.size() + " tps " + tpNums.size() + "/"
                        + doc.tps.size() + " sats " + satNums.size() + "/" + doc.sats.size());
    }

    /** Keeps the written file so the original reader can be run over it afterwards. */
    static void out(String name, byte[] data) throws Exception {
        java.io.File dir = new java.io.File("/tmp/chl-out");
        if (!dir.exists()) dir.mkdirs();
        java.io.FileOutputStream o = new java.io.FileOutputStream(new java.io.File(dir, name + ".chl"));
        o.write(data);
        o.close();
    }

    /** Reads the file back through the editor's own reader. */
    static ChannelStore reload(byte[] data) throws Exception {
        ChlDb db = new ChlDb(parse(data));
        ChannelStore store = new ChannelStore();
        store.nameField = NameField.text();
        store.load(db);
        return store;
    }

    static Channel byName(ChannelStore store, String name) {
        for (int t = 0; t < 2; t++) for (Channel c : store.all(t)) if (name.equals(c.name)) return c;
        return null;
    }

    static Channel byTpSid(ChannelStore store, int tpIndex, int sid) {
        for (int t = 0; t < 2; t++) {
            for (Channel c : store.all(t)) {
                if (c.sid == sid) {
                    Transponder tp = null;
                    for (Transponder x : store.transponders()) if (x.id == c.tpId) tp = x;
                    if (tp != null && tp.id - 1 == tpIndex) return c;
                }
            }
        }
        return null;
    }

    public static void main(String[] a) throws Exception {
        for (String path : a) {
            final byte[] original = read(path);
            System.out.println("==== " + new File(path).getName() + "  " + original.length + " bytes");
            ChlDoc doc = parse(original);
            final int sats0 = doc.sats.size();
            final int tps0 = doc.tps.size();
            final int chans0 = doc.chans.size();
            final int favs0 = doc.favs.size();
            System.out.println("     records: sats " + sats0 + " tps " + tps0 + " favs " + favs0
                    + " channels " + chans0 + " = " + (1 + sats0 + tps0 + favs0 + chans0) + " records");

            // 1. A save with no edits gives the file back unchanged.
            byte[] noop = apply(original, new Edit() {
                public void run(ChannelStore store, ChlDb db) {}
            });
            check("no-op save is byte-identical", java.util.Arrays.equals(original, noop),
                    original.length + " -> " + noop.length + " bytes, differing " + differing(original, noop));
            check("no-op save leaves every record untouched", diff(original, noop).isEmpty(),
                    "changed records " + diff(original, noop));

            // 2. A rename changes that channel's record and nothing else.
            final int targetIdx = 4;
            final String newName = "قناة اختبار";
            byte[] renamed = apply(original, new Edit() {
                public void run(ChannelStore store, ChlDb db) {
                    store.rename(store.all(0).get(targetIdx), newName);
                }
            });
            List<String> d2 = diff(original, renamed);
            check("rename changes exactly one channel record",
                    d2.size() == 1 && d2.get(0).startsWith("ch@"), "changed " + d2);
            check("rename reads back", newName.equals(reload(renamed).all(0).get(targetIdx).name),
                    "name now " + reload(renamed).all(0).get(targetIdx).name);
            checkIndex("rename", renamed); checkRefs("rename", renamed); out("rename", renamed);

            // 3. Skip and lock flags.
            byte[] flags = apply(original, new Edit() {
                public void run(ChannelStore store, ChlDb db) {
                    List<Channel> two = new ArrayList<Channel>();
                    two.add(store.all(0).get(1));
                    two.add(store.all(0).get(2));
                    store.setSkip(two, true);
                    store.setLock(two, true);
                }
            });
            List<String> d3 = diff(original, flags);
            check("skip and lock change exactly two channel records",
                    d3.size() == 2 && d3.get(0).startsWith("ch@") && d3.get(1).startsWith("ch@"), "changed " + d3);
            ChannelStore back3 = reload(flags);
            check("skip and lock read back",
                    back3.all(0).get(1).skip == 1 && back3.all(0).get(1).lock == 1
                            && back3.all(0).get(2).skip == 1 && back3.all(0).get(2).lock == 1,
                    "skip " + back3.all(0).get(1).skip + " lock " + back3.all(0).get(1).lock);

            // 4. Deleting channels: records go, the index counts drop, favourites lose them.
            final int[] gone = new int[]{10, 11, 12};
            byte[] deleted = apply(original, new Edit() {
                public void run(ChannelStore store, ChlDb db) {
                    List<Channel> sel = new ArrayList<Channel>();
                    for (int i : gone) sel.add(store.all(0).get(i));
                    store.delete(sel);
                }
            });
            ChannelStore back4 = reload(deleted);
            check("delete removes three channels", back4.all(0).size() == chans0 - (chans0 - countAll(back4)) - 0
                    ? false : back4.all(0).size() + back4.all(1).size() == chans0 - 3,
                    "channels " + (back4.all(0).size() + back4.all(1).size()) + " from " + chans0);
            checkIndex("delete", deleted); checkRefs("delete", deleted); out("delete", deleted);
            checkFavourites("delete", deleted);

            // 5. A channel joins a favourite group.
            final int group = 0;
            byte[] faved = apply(original, new Edit() {
                public void run(ChannelStore store, ChlDb db) {
                    Channel c = store.all(0).get(20);
                    store.addFavorite(c, group);
                }
            });
            List<String> d5 = diff(original, faved);
            check("favourite changes only that group's record",
                    d5.size() == 1 && d5.get(0).equals("fav@0"), "changed " + d5);
            checkFavourites("favourite", faved);
            checkIndex("favourite", faved); checkRefs("favourite", faved); out("favourite", faved);
            ChlDoc favDoc = parse(faved);
            String favName = reload(original).all(0).get(20).name;
            String wantEntry = "";
            for (ChlDoc.Obj o : favDoc.chans) if (favName.equals(Pad.strip(o.str("Name")))) wantEntry = o.num("TPIndex") + "-" + o.num("SID");
            int grewBy = favDoc.favs.get(0).list("TVChs").size() - parse(original).favs.get(0).list("TVChs").size();
            check("the new favourite entry is in the group",
                    !wantEntry.isEmpty() && favDoc.favs.get(0).list("TVChs").contains(wantEntry) && grewBy == 1,
                    "entry " + wantEntry + " added, group went from "
                            + parse(original).favs.get(0).list("TVChs").size() + " to "
                            + favDoc.favs.get(0).list("TVChs").size());

            // 6. Moving a channel to the top of the TV list.
            byte[] moved = apply(original, new Edit() {
                public void run(ChannelStore store, ChlDb db) {
                    List<Channel> one = new ArrayList<Channel>();
                    one.add(store.all(0).get(7));
                    store.moveToPosition(store.all(0), one, 1);
                }
            });
            ChannelStore back6 = reload(moved);
            String movedName = reload(original).all(0).get(7).name;
            check("move puts the channel first", movedName.equals(back6.all(0).get(0).name),
                    "first is now " + back6.all(0).get(0).name + ", wanted " + movedName);
            checkIndex("move", moved); checkRefs("move", moved); out("move", moved);
            checkFavourites("move", moved);
            check("move keeps every channel", back6.all(0).size() + back6.all(1).size() == chans0,
                    "channels " + (back6.all(0).size() + back6.all(1).size()));

            // 7. Renaming a satellite.
            final int satIdx = 3;
            final String satName = "قمر اختبار";
            byte[] satRenamed = apply(original, new Edit() {
                public void run(ChannelStore store, ChlDb db) {
                    store.renameSatellite(store.satellitesInOrder().get(satIdx), satName);
                }
            });
            List<String> d7 = diff(original, satRenamed);
            check("satellite rename changes one record", d7.size() == 1 && d7.get(0).startsWith("sat@"),
                    "changed " + d7);
            check("satellite rename reads back", satName.equals(reload(satRenamed).satellitesInOrder().get(satIdx).name),
                    "name now " + reload(satRenamed).satellitesInOrder().get(satIdx).name);

            // 8. Moving a satellite.
            byte[] satMoved = apply(original, new Edit() {
                public void run(ChannelStore store, ChlDb db) {
                    store.moveSatellite(store.satellitesInOrder().get(5), 1);
                }
            });
            ChannelStore back8 = reload(satMoved);
            String wanted = reload(original).satellitesInOrder().get(5).name;
            check("satellite move puts it first", wanted.equals(back8.satellitesInOrder().get(0).name),
                    "first is now " + back8.satellitesInOrder().get(0).name + ", wanted " + wanted);
            check("satellite move keeps every channel and transponder",
                    back8.all(0).size() + back8.all(1).size() == chans0 && back8.transponders().size() == tps0,
                    "channels " + (back8.all(0).size() + back8.all(1).size()) + " tps " + back8.transponders().size());
            checkIndex("satellite move", satMoved); checkRefs("satellite move", satMoved); out("satellite-move", satMoved);
            checkFavourites("satellite move", satMoved);

            // 9. Editing a transponder.
            byte[] tpEdited = apply(original, new Edit() {
                public void run(ChannelStore store, ChlDb db) {
                    store.editTransponder(store.transponders().get(2), 12345, 27500, 1);
                }
            });
            ChannelStore back9 = reload(tpEdited);
            boolean found = false;
            for (Transponder t : back9.transponders()) {
                if (t.freq == 12345 && t.symbolRate == 27500 && t.polar == 1) found = true;
            }
            check("transponder edit reads back", found, "freq 12345 present " + found);
            List<String> d9 = diff(original, tpEdited);
            check("transponder edit changes one record", d9.size() == 1 && d9.get(0).startsWith("tp@"), "changed " + d9);
            checkIndex("transponder edit", tpEdited); checkRefs("transponder edit", tpEdited); out("transponder-edit", tpEdited);

            // 10. Adding a transponder.
            byte[] tpAdded = apply(original, new Edit() {
                public void run(ChannelStore store, ChlDb db) {
                    store.addTransponder(db, store.satellitesInOrder().get(0).id, 11111, 22222, 0);
                }
            });
            ChannelStore back10 = reload(tpAdded);
            boolean added = false;
            for (Transponder t : back10.transponders()) if (t.freq == 11111 && t.symbolRate == 22222) added = true;
            check("added transponder reads back", added && back10.transponders().size() == tps0 + 1,
                    "tps " + back10.transponders().size() + " from " + tps0);
            List<String> d10 = diff(original, tpAdded);
            check("adding a transponder changes only the index record and adds one",
                    d10.size() == 2 && d10.contains("index") && d10.contains("+tp@" + tps0), "changed " + d10);
            checkIndex("add transponder", tpAdded); checkRefs("add transponder", tpAdded); out("add-transponder", tpAdded);

            // 11. Deleting a transponder with its channels.
            final int tpChannels = reload(original).channelsOfTp(reload(original).transponders().get(3).id);
            byte[] tpDeleted = apply(original, new Edit() {
                public void run(ChannelStore store, ChlDb db) {
                    store.deleteTransponder(store.transponders().get(3));
                }
            });
            ChannelStore back11 = reload(tpDeleted);
            check("deleting a transponder takes its channels",
                    back11.transponders().size() == tps0 - 1
                            && back11.all(0).size() + back11.all(1).size() == chans0 - tpChannels,
                    "tps " + back11.transponders().size() + " channels " + (back11.all(0).size() + back11.all(1).size())
                            + " (wanted " + (chans0 - tpChannels) + ")");
            checkIndex("delete transponder", tpDeleted); checkRefs("delete transponder", tpDeleted); out("delete-transponder", tpDeleted);
            checkFavourites("delete transponder", tpDeleted);

            // 12. Deleting a satellite with everything under it.
            ChannelStore before12 = reload(original);
            final int satId12 = before12.satellitesInOrder().get(2).id;
            final int chans12 = before12.all(0).size() + before12.all(1).size();
            byte[] satDeleted = apply(original, new Edit() {
                public void run(ChannelStore store, ChlDb db) {
                    store.deleteSatellite(store.satellite(satId12));
                }
            });
            ChannelStore back12 = reload(satDeleted);
            check("deleting a satellite takes its transponders and channels",
                    back12.satellitesInOrder().size() == sats0 - 1
                            && back12.all(0).size() + back12.all(1).size() < chans12,
                    "sats " + back12.satellitesInOrder().size() + " channels "
                            + (back12.all(0).size() + back12.all(1).size()) + " from " + chans12);
            checkIndex("delete satellite", satDeleted); checkRefs("delete satellite", satDeleted); out("delete-satellite", satDeleted);
            checkFavourites("delete satellite", satDeleted);

            // 13. A merge that adds a satellite and transponders.
            byte[] merged = apply(original, new Edit() {
                public void run(ChannelStore store, ChlDb db) {
                    List<Satellite> newSats = new ArrayList<Satellite>();
                    Satellite s = new Satellite(0, "قمر جديد", 0, 210);
                    newSats.add(s);
                    List<TpEntry> entries = new ArrayList<TpEntry>();
                    entries.add(new TpEntry(210, "قمر جديد", 11500, 27500, TpEntry.V, "DVB-S2"));
                    entries.add(new TpEntry(210, "قمر جديد", 11600, 27500, TpEntry.H, "DVB-S2"));
                    db.addTransponders(newSats, entries, new ArrayList<com.programstec.channeleditor.core.tp.MergePlan.Change>());
                }
            });
            ChannelStore back13 = reload(merged);
            check("merge adds a satellite and two transponders",
                    back13.satellitesInOrder().size() == sats0 + 1 && back13.transponders().size() == tps0 + 2,
                    "sats " + back13.satellitesInOrder().size() + " tps " + back13.transponders().size());
            checkIndex("merge", merged); checkRefs("merge", merged); out("merge", merged);
            check("merge keeps every channel", back13.all(0).size() + back13.all(1).size() == chans0,
                    "channels " + (back13.all(0).size() + back13.all(1).size()));

            // 14. Favourite group rename and move.
            byte[] groups = apply(original, new Edit() {
                public void run(ChannelStore store, ChlDb db) {
                    int n = store.favoriteNames().size();
                    int[] order = new int[n];
                    for (int i = 0; i < n; i++) order[i] = i;
                    List<String> names = new ArrayList<String>(store.favoriteNames());
                    names.set(1, "مجموعة اختبار");
                    db.setFavouriteGroups(order, names);
                }
            });
            check("favourite group rename reads back",
                    "مجموعة اختبار".equals(reload(groups).favoriteNames().get(1)),
                    "name now " + reload(groups).favoriteNames().get(1));
            checkFavourites("favourite group rename", groups);
            checkIndex("favourite group rename", groups); checkRefs("favourite group rename", groups); out("favourite-group-rename", groups);

            // 15a. A name holding a quote and a backslash survives the write.
            final String tricky = "قناة \"اختبار\" \\ نجاح";
            byte[] trickySaved = apply(original, new Edit() {
                public void run(ChannelStore store, ChlDb db) {
                    store.rename(store.all(0).get(0), tricky);
                }
            });
            check("a name with a quote and a backslash reads back",
                    tricky.equals(reload(trickySaved).all(0).get(0).name),
                    "name now " + reload(trickySaved).all(0).get(0).name);
            checkIndex("quote in a name", trickySaved); checkRefs("quote in a name", trickySaved); out("quote-in-a-name", trickySaved);

            // 15b. Renaming every channel at once, the way arabize does.
            byte[] allRenamed = apply(original, new Edit() {
                public void run(ChannelStore store, ChlDb db) {
                    for (int t = 0; t < 2; t++) {
                        List<Channel> list = store.all(t);
                        for (int i = 0; i < list.size(); i++) store.rename(list.get(i), "قناة " + (i + 1));
                    }
                }
            });
            ChannelStore backAll = reload(allRenamed);
            boolean everyName = true;
            for (int t = 0; t < 2; t++) {
                List<Channel> list = backAll.all(t);
                for (int i = 0; i < list.size(); i++) if (!("قناة " + (i + 1)).equals(list.get(i).name)) everyName = false;
            }
            check("renaming every channel reads back", everyName,
                    "channels " + (backAll.all(0).size() + backAll.all(1).size()));
            checkIndex("rename every channel", allRenamed); checkRefs("rename every channel", allRenamed); out("rename-every-channel", allRenamed);

            // 16. Every record of the original still round-trips after a full write/read cycle.
            byte[] again = apply(noop, new Edit() {
                public void run(ChannelStore store, ChlDb db) {}
            });
            check("a second no-op save is still byte-identical", java.util.Arrays.equals(noop, again),
                    "differing " + differing(noop, again));
        }
        System.out.println();
        System.out.println(fails == 0 ? "ALL CHECKS PASSED (" + checks + ")" : fails + " OF " + checks + " CHECKS FAILED");
        if (fails != 0) System.exit(1);
    }

    static int countAll(ChannelStore store) {
        return store.all(0).size() + store.all(1).size();
    }

    static int differing(byte[] a, byte[] b) {
        int n = Math.min(a.length, b.length);
        int d = Math.abs(a.length - b.length);
        for (int i = 0; i < n; i++) if (a[i] != b[i]) d++;
        return d;
    }
}
