package com.programstec.channeleditor.test;

import com.programstec.channeleditor.core.Channel;
import com.programstec.channeleditor.core.Db15;
import com.programstec.channeleditor.core.Db15Db;
import com.programstec.channeleditor.core.Enigma;
import com.programstec.channeleditor.core.EnigmaDb;
import com.programstec.channeleditor.core.TwinDb;
import com.programstec.channeleditor.core.ChannelStore;
import com.programstec.channeleditor.core.DvbText;
import com.programstec.channeleditor.core.Hb8;
import com.programstec.channeleditor.core.Hb8Db;
import com.programstec.channeleditor.core.SqlBoxDb;
import com.programstec.channeleditor.core.XmlBoxDb;
import com.programstec.channeleditor.core.Lang;
import com.programstec.channeleditor.core.Fmt;
import com.programstec.channeleditor.core.MoveResult;
import com.programstec.channeleditor.core.Ngz;
import com.programstec.channeleditor.core.ViewMode;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class CoreTests {
    static int pass = 0, fail = 0;
    private static final Charset UTF8 = Charset.forName("UTF-8");

    static void check(String what, boolean ok, String detail) {
        if (ok) { pass++; System.out.println("PASS  " + what); }
        else { fail++; System.out.println("FAIL  " + what + "  -> " + detail); }
    }

    static void eq(String what, long expected, long actual) {
        check(what, expected == actual, "expected " + expected + " got " + actual);
    }

    static Map<String, Integer> expected() throws Exception {
        Map<String, Integer> m = new HashMap<String, Integer>();
        String all = new String(read(new File("/tmp/expected.txt")), UTF8);
        for (String line : all.split("\n")) {
            if (line.trim().isEmpty()) continue;
            String[] p = line.split("=");
            m.put(p[0].trim(), Integer.valueOf(p[1].trim()));
        }
        return m;
    }

    public static void main(String[] args) throws Exception {
        Map<String, Integer> exp = expected();

        File src = new File("/downloads/SVC_261116.nsvc");
        File work = new File("/tmp/test-work.nsvc");
        write(work, read(src));

        // language: Arabic unless he picks otherwise, and a junk value never breaks it
        check("language defaults to Arabic", "ar".equals(Lang.normalize(null)), "got " + Lang.normalize(null));
        check("empty language is Arabic", "ar".equals(Lang.normalize("  ")), "got " + Lang.normalize("  "));
        check("english accepted", "en".equals(Lang.normalize("en")), "got " + Lang.normalize("en"));
        check("french accepted", "fr".equals(Lang.normalize("FR")), "got " + Lang.normalize("FR"));
        check("locale form accepted", "fr".equals(Lang.normalize("fr-CA")), "got " + Lang.normalize("fr-CA"));
        check("unknown language falls back to Arabic", "ar".equals(Lang.normalize("de")), "got " + Lang.normalize("de"));
        check("arabic is rtl", Lang.isRightToLeft("ar") && !Lang.isRightToLeft("en"), "rtl flag wrong");
        check("choice list is arabic, english, french",
                Lang.indexOf("ar") == 0 && Lang.indexOf("en") == 1 && Lang.indexOf("fr") == 2,
                "order wrong");

        JdbcChannelDb db = new JdbcChannelDb(work.getAbsolutePath());
        ChannelStore store = new ChannelStore();
        store.load(db);

        eq("total channels", exp.get("total"), store.size());
        eq("tv channels", exp.get("tv"), store.count(ChannelStore.TV));
        eq("radio channels", exp.get("radio"), store.count(ChannelStore.RADIO));
        eq("satellites", exp.get("sats"), store.satellites().size());
        eq("transponders", exp.get("tps"), store.transponders().size());
        eq("favourite groups", exp.get("favs"), store.favoriteNames().size());

        Channel first = store.all(ChannelStore.TV).get(0);
        check("first TV name decoded", "AL Oula HD".equals(first.name), "got [" + first.name + "]");
        eq("first TV index", 1, first.idx + 1);

        ViewMode m = new ViewMode();
        m.mode = ViewMode.TV_ALL;
        eq("view tv all", exp.get("tv"), store.view(m).size());
        m.mode = ViewMode.TV_ENC;
        eq("view tv encrypted", exp.get("tv_enc"), store.view(m).size());
        m.mode = ViewMode.TV_FREE;
        eq("view tv free", exp.get("tv_free"), store.view(m).size());
        m.mode = ViewMode.RADIO_ALL;
        eq("view radio all", exp.get("radio"), store.view(m).size());
        m.mode = ViewMode.RADIO_ENC;
        eq("view radio encrypted", exp.get("radio_enc"), store.view(m).size());
        m.mode = ViewMode.RADIO_FREE;
        eq("view radio free", exp.get("radio_free"), store.view(m).size());

        m.mode = ViewMode.SAT_TV;
        m.satId = 15;
        List<Channel> nilesat = store.view(m);
        eq("view nilesat tv", exp.get("nilesat_tv"), nilesat.size());
        boolean allNilesat = true;
        for (Channel c : nilesat) if (c.satId != 15) allNilesat = false;
        check("nilesat view only holds nilesat channels", allNilesat, "found a channel from another satellite");

        m.mode = ViewMode.TP_TV;
        m.tpId = 192;
        eq("view tp 192 tv", exp.get("tp192_tv"), store.view(m).size());

        m.mode = ViewMode.SAT_TV;
        m.satId = 999999;
        eq("unknown satellite gives empty view", 0, store.view(m).size());

        eq("tv duplicate position in the source file", 1, duplicateCount(store.all(ChannelStore.TV)));
        check("radio idx contiguous", contiguous(store.all(ChannelStore.RADIO)), "indexes have a gap or a duplicate");

        List<Channel> tv = store.all(ChannelStore.TV);
        int total = tv.size();
        Channel target10 = tv.get(9);
        List<Channel> sel = new ArrayList<Channel>(tv.subList(0, 3));
        List<Channel> orderBefore = new ArrayList<Channel>();
        for (Channel c : tv) if (!sel.contains(c)) orderBefore.add(c);
        MoveResult r = store.moveToPosition(tv, sel, 10);
        eq("move result ok", MoveResult.OK, r.status);
        eq("tv count after move", total, tv.size());
        check("moved group starts at 10", tv.get(9) == sel.get(0) && tv.get(10) == sel.get(1) && tv.get(11) == sel.get(2),
                "positions 10-12 hold " + tv.get(9).name + " / " + tv.get(10).name + " / " + tv.get(11).name);
        List<Channel> rest = new ArrayList<Channel>();
        for (Channel c : tv) if (!sel.contains(c)) rest.add(c);
        boolean sameOrder = true;
        for (int i = 0; i < rest.size(); i++) if (rest.get(i) != orderBefore.get(i)) sameOrder = false;
        check("the other channels kept their order", sameOrder, "order of the untouched channels changed");
        eq("channel that was at 10 moved down by 3", 7, tv.indexOf(target10) + 1);
        check("tv idx contiguous after move", contiguous(tv), "gap after move");
        eq("moved count reported", 3, r.count);
        eq("moved position reported", 10, r.position);

        Channel mover = tv.get(0);
        Channel anchor = tv.get(19);
        store.clearSelection();
        mover.selected = true;
        MoveResult r2 = store.moveTo(store.selected(tv), anchor.name);
        eq("move by name ok", MoveResult.OK, r2.status);
        int anchorPos = tv.indexOf(anchor);
        check("channel sits right before the named one", tv.get(anchorPos - 1) == mover,
                "got " + tv.get(anchorPos - 1).name + " before " + anchor.name);
        check("contiguous after name move", contiguous(tv), "gap");

        store.clearSelection();
        List<Channel> doomed = new ArrayList<Channel>(tv.subList(0, 2));
        int before = tv.size();
        int removed = store.delete(doomed);
        eq("deleted count", 2, removed);
        eq("count after delete", before - 2, tv.size());
        check("contiguous after delete", contiguous(tv), "gap after delete");

        Channel ren = tv.get(5);
        String arabic = "قناة الاختبار";
        check("rename accepted", store.rename(ren, arabic), "rename refused");
        byte[] want = DvbText.encode(arabic);
        check("name bytes are 0x15 + utf8", Arrays.equals(want, ren.rawName), "bytes " + hex(ren.rawName));
        eq("name prefix byte", 0x15, ren.rawName[0] & 0xff);
        eq("renamed flag", 1, ren.renamed);
        check("decoded back", arabic.equals(DvbText.decode(ren.rawName)), "got " + DvbText.decode(ren.rawName));

        Channel favc = tv.get(6);
        int favBefore = favc.fav;
        check("favourite added", store.addFavorite(favc, 3), "refused");
        eq("favourite bit", favBefore | 8, favc.fav);
        check("favourite twice refused", !store.addFavorite(favc, 3), "second add accepted");

        check("store reports dirty", store.isDirty(), "not dirty before save");
        store.flush(db);
        check("store clean after flush", !store.isDirty(), "still dirty");
        db.close();

        JdbcChannelDb db2 = new JdbcChannelDb(work.getAbsolutePath());
        ChannelStore store2 = new ChannelStore();
        store2.load(db2);
        eq("count persisted", exp.get("total") - 2, store2.size());
        eq("tv persisted", exp.get("tv") - 2, store2.count(ChannelStore.TV));
        check("renamed name persisted", arabic.equals(findById(store2, ren.id).name), "got " + findById(store2, ren.id).name);
        eq("renamed flag persisted", 1, findById(store2, ren.id).renamed);
        eq("favourite persisted", favBefore | 8, findById(store2, favc.id).fav);
        check("deleted rows gone", findById(store2, doomed.get(0).id) == null, "deleted row still there");
        check("tv contiguous after reopen", contiguous(store2.all(ChannelStore.TV)), "gap");
        check("radio untouched", store2.count(ChannelStore.RADIO) == exp.get("radio"), "radio count changed");
        boolean untouchedNames = true;
        for (Channel c : store2.all(ChannelStore.RADIO)) if (c.rawName == null || c.rawName.length == 0) untouchedNames = false;
        check("every radio name still present", untouchedNames, "a radio name was lost");
        db2.close();

        Channel a1 = store2.all(ChannelStore.TV).get(0);
        Channel a2 = store2.all(ChannelStore.TV).get(1);
        Channel a3 = store2.all(ChannelStore.TV).get(2);
        Channel stR1 = store2.all(ChannelStore.RADIO).get(0);
        Channel stR2 = store2.all(ChannelStore.RADIO).get(1);
        List<Channel> stagedGroup = new ArrayList<Channel>();
        stagedGroup.add(a1);
        stagedGroup.add(stR1);
        stagedGroup.add(a2);
        stagedGroup.add(stR2);
        stagedGroup.add(a3);
        MoveResult cr = store2.commitStaged(stagedGroup, 10);
        eq("staged commit ok", MoveResult.OK, cr.status);
        eq("staged count reported", 5, cr.count);
        List<Channel> tv2 = store2.all(ChannelStore.TV);
        List<Channel> radio2 = store2.all(ChannelStore.RADIO);
        // the typed number is the number printed on the row he is reading, so the group
        // lands right in front of that row and the row keeps its own number
        check("staged TV group sits right in front of row 10",
                tv2.get(6) == a1 && tv2.get(7) == a2 && tv2.get(8) == a3,
                "got " + tv2.get(6).name + " / " + tv2.get(7).name + " / " + tv2.get(8).name);
        check("row 10 kept its number", tv2.get(9).idx == 9, "row 10 moved to " + (tv2.get(9).idx + 1));
        check("staged radio group sits right in front of row 10",
                radio2.get(7) == stR1 && radio2.get(8) == stR2,
                "got " + radio2.get(7).name + " / " + radio2.get(8).name);
        check("tv contiguous after staged commit", contiguous(tv2), "gap");
        check("radio contiguous after staged commit", contiguous(radio2), "gap");
        eq("staged commit of nothing", MoveResult.NO_SELECTION, store2.commitStaged(new ArrayList<Channel>(), 5).status);

        JdbcChannelDb db2b = new JdbcChannelDb(work.getAbsolutePath());
        store2.flush(db2b);
        db2b.close();
        JdbcChannelDb db3 = new JdbcChannelDb(work.getAbsolutePath());
        ChannelStore store3 = new ChannelStore();
        store3.load(db3);
        check("staged order persisted", store3.all(ChannelStore.TV).get(6).id == a1.id
                && store3.all(ChannelStore.TV).get(7).id == a2.id
                && store3.all(ChannelStore.TV).get(8).id == a3.id, "order not persisted");

        // the move box has always promised a number or a channel name
        List<Channel> byName = new ArrayList<Channel>();
        Channel n1 = store2.all(ChannelStore.TV).get(30);
        byName.add(n1);
        Channel anchorChan = store2.all(ChannelStore.TV).get(3);
        MoveResult nr = store2.commitStagedBefore(byName, anchorChan.name.substring(0, 3));
        eq("staged commit by name ok", MoveResult.OK, nr.status);
        check("staged group sits right before the named channel",
                store2.all(ChannelStore.TV).indexOf(n1) == store2.all(ChannelStore.TV).indexOf(anchorChan) - 1,
                "not before the named channel");
        eq("staged commit by unknown name", MoveResult.NAME_NOT_FOUND,
                store2.commitStagedBefore(byName, "zzzz-not-a-channel").status);
        eq("staged commit by empty name", MoveResult.BAD_INPUT,
                store2.commitStagedBefore(byName, "   ").status);
        eq("staged commit by name of nothing", MoveResult.NO_SELECTION,
                store2.commitStagedBefore(new ArrayList<Channel>(), "x").status);

        // the number he types is the number printed on the row he is reading
        JdbcChannelDb db4 = new JdbcChannelDb(work.getAbsolutePath());
        ChannelStore store4 = new ChannelStore();
        store4.load(db4);
        db4.close();
        List<Channel> tvA = store4.all(ChannelStore.TV);
        Channel target = tvA.get(20);
        String targetName = target.name;
        List<Channel> three = new ArrayList<Channel>();
        three.add(tvA.get(2));
        three.add(tvA.get(3));
        three.add(tvA.get(4));
        eq("display number of the row he reads", 21, target.idx + 1);
        MoveResult dr = store4.commitStaged(three, 21);
        eq("display-number commit ok", MoveResult.OK, dr.status);
        int landed = store4.all(ChannelStore.TV).indexOf(three.get(0));
        int targetNow = store4.all(ChannelStore.TV).indexOf(target);
        check("group sits right in front of the row he named", landed == targetNow - 3,
                "landed " + landed + ", target at " + targetNow);
        check("that row kept its number", targetName.equals(store4.all(ChannelStore.TV).get(20).name),
                "row 21 is now " + store4.all(ChannelStore.TV).get(20).name);
        eq("landing number announced", landed + 1, dr.position);
        check("tv contiguous after reload", contiguous(store3.all(ChannelStore.TV)), "gap");
        db3.close();

        byte[] ngz = read(new File("/downloads/SYS_260813.ngz"));
        byte[] tarOriginal = Ngz.gunzip(ngz);
        byte[] dbInside = Ngz.extractDb(ngz);
        check("service.db extracted", dbInside.length > 1000000 && dbInside[0] == 'S', "size " + dbInside.length);
        byte[] tarSame = Ngz.gunzip(Ngz.repack(ngz, dbInside));
        check("repack without changes is byte identical", Arrays.equals(tarOriginal, tarSame),
                "original " + tarOriginal.length + " rebuilt " + tarSame.length);
        byte[] dbChanged = read(work);
        byte[] ngz2 = Ngz.repack(ngz, dbChanged);
        byte[] dbBack = Ngz.extractDb(ngz2);
        check("repacked archive holds the edited database", Arrays.equals(dbChanged, dbBack), "database inside differs");
        File ngzFile = new File("/tmp/test-out.ngz");
        write(ngzFile, ngz2);
        check("archive written", ngzFile.length() > 100000, "size " + ngzFile.length());

        eq("arabic digits", 0, Fmt.n(7721).equals("٧٧٢١") ? 0 : 1);
        eq("parse arabic digits", 42, Fmt.parse("٤٢"));
        eq("parse western digits", 42, Fmt.parse(" 42 "));
        eq("parse rejects names", -1, Fmt.parse("ON Sport"));
        byte[] latin = new byte[]{0x05, 'C', 'a', 'f', (byte) 0xE9};
        check("latin1 name falls back", "Café".equals(DvbText.decode(latin)), "got " + DvbText.decode(latin));
        check("utf8 round trip", "أون سبورت".equals(DvbText.decode(DvbText.encode("أون سبورت"))), "round trip failed");
        eq("byte length counts prefix", "أ".getBytes(UTF8).length + 1, DvbText.byteLength("أ"));

        System.out.println();

        // ---------------------------------------------------------- Hello Box 8
        File hb = new File("/downloads/file-e126b169.bin");
        if (hb.exists()) {
            byte[] hbFile = read(hb);
            check("hello box file recognised", Hb8.looksLike(hbFile), "detection failed");
            byte[] hbRaw = Hb8.decode(hbFile);
            Hb8.Doc hbDoc = Hb8.Doc.parse(hbRaw);
            check("hello box parse then serialize gives the original bytes",
                    Arrays.equals(hbRaw, hbDoc.serialize()), "bytes differ");

            Hb8Db hbDb = new Hb8Db(Hb8.Doc.parse(hbRaw));
            ChannelStore hbStore = new ChannelStore();
            hbStore.load(hbDb);
            eq("hello box satellites", 103, hbStore.satellites().size());
            eq("hello box channels", 1464, hbStore.size());
            eq("hello box tv", 879, hbStore.count(ChannelStore.TV));
            eq("hello box radio", 585, hbStore.count(ChannelStore.RADIO));
            int enc = 0;
            for (Channel c : hbStore.all(ChannelStore.TV)) if (c.cas == 1) enc++;
            for (Channel c : hbStore.all(ChannelStore.RADIO)) if (c.cas == 1) enc++;
            eq("hello box encrypted", 62, enc);
            check("hello box first channel name", "Hawa Dijlah Radio".equals(hbStore.all(ChannelStore.RADIO).get(0).name),
                    "got " + hbStore.all(ChannelStore.RADIO).get(0).name);

            Hb8.Doc noop = Hb8.Doc.parse(hbRaw);
            Hb8Db noopDb = new Hb8Db(noop);
            ChannelStore noopStore = new ChannelStore();
            noopStore.load(noopDb);
            noopStore.flush(noopDb);
            check("hello box save without changes keeps every byte",
                    Arrays.equals(hbRaw, noop.serialize()), "bytes differ after a save");

            Hb8.Doc editDoc = Hb8.Doc.parse(hbRaw);
            Hb8Db editDb = new Hb8Db(editDoc);
            ChannelStore edit = new ChannelStore();
            edit.load(editDb);
            java.util.List<Channel> hbTv = edit.all(ChannelStore.TV);
            String newName = "قناة الاختبار";
            edit.rename(hbTv.get(3), newName);
            Channel toDelete = hbTv.get(9);
            java.util.List<Channel> del = new ArrayList<Channel>();
            del.add(toDelete);
            eq("hello box delete", 1, edit.delete(del));
            edit.flush(editDb);
            byte[] edited = editDoc.serialize();
            ChannelStore after = new ChannelStore();
            after.load(new Hb8Db(Hb8.Doc.parse(edited)));
            eq("hello box channel count after delete", 1463, after.size());
            check("hello box rename survived", newName.equals(after.all(ChannelStore.TV).get(3).name),
                    "got " + after.all(ChannelStore.TV).get(3).name);
            boolean gone = true;
            for (Channel c : after.all(ChannelStore.TV)) if (c.name.equals(toDelete.name)) gone = false;
            check("hello box deleted channel is gone", gone, "still there");

            // a move that stays inside the channel's own satellite is what the file can hold
            Hb8.Doc moveDoc = Hb8.Doc.parse(hbRaw);
            Hb8Db moveDb = new Hb8Db(moveDoc);
            ChannelStore mv = new ChannelStore();
            mv.load(moveDb);
            java.util.List<Channel> mtv = mv.all(ChannelStore.TV);
            int pairAt = -1;
            for (int i = 0; i + 1 < mtv.size(); i++) {
                if (mtv.get(i).satId == mtv.get(i + 1).satId) { pairAt = i; break; }
            }
            check("hello box has two neighbours on one satellite", pairAt >= 0, "none found");
            if (pairAt >= 0) {
                Channel mvFirst = mtv.get(pairAt);
                Channel mvSecond = mtv.get(pairAt + 1);
                java.util.List<Channel> one = new ArrayList<Channel>();
                one.add(mvFirst);
                eq("hello box move inside a satellite ok", MoveResult.OK, mv.moveToPosition(mtv, one, pairAt + 2).status);
                check("hello box order in memory swapped",
                        mtv.get(pairAt).name.equals(mvSecond.name) && mtv.get(pairAt + 1).name.equals(mvFirst.name),
                        "not swapped in memory");
                mv.flush(moveDb);
                ChannelStore mAfter = new ChannelStore();
                mAfter.load(new Hb8Db(Hb8.Doc.parse(moveDoc.serialize())));
                java.util.List<Channel> atv2 = mAfter.all(ChannelStore.TV);
                check("hello box move inside a satellite survives a save",
                        atv2.get(pairAt).name.equals(mvSecond.name) && atv2.get(pairAt + 1).name.equals(mvFirst.name),
                        "saved order " + atv2.get(pairAt).name + "," + atv2.get(pairAt + 1).name);
            }
            // a move to a position held by another satellite keeps the channel in its own satellite
            Hb8.Doc farDoc = Hb8.Doc.parse(hbRaw);
            Hb8Db farDb = new Hb8Db(farDoc);
            ChannelStore far = new ChannelStore();
            far.load(farDb);
            java.util.List<Channel> ftv = far.all(ChannelStore.TV);
            Channel farMover = ftv.get(ftv.size() - 1);
            String farName = farMover.name;
            int farSat = farMover.satId;
            java.util.List<Channel> farOne = new ArrayList<Channel>();
            farOne.add(farMover);
            far.moveToPosition(ftv, farOne, 2);
            far.flush(farDb);
            ChannelStore farAfter = new ChannelStore();
            farAfter.load(new Hb8Db(Hb8.Doc.parse(farDoc.serialize())));
            Channel reloaded = null;
            for (Channel c : farAfter.all(ChannelStore.TV)) if (c.name.equals(farName)) reloaded = c;
            check("hello box channel keeps its satellite after a long move", reloaded != null && reloaded.satId == farSat,
                    "satellite changed");
            eq("hello box no channel lost by a long move", 1464, farAfter.size());

            byte[] hbZipped = Hb8.encode(edited);
            check("hello box recompressed stream decodes back to the same records",
                    Arrays.equals(edited, Hb8.decode(hbZipped)), "round trip through the compressor failed");
            check("hello box compressed header keeps the size", hbZipped.length > 13
                    && (hbZipped[0] & 0xFF) == 0x5d, "header changed");
        }

        // ------------------------------------------- Magic Lantern T21 Pro Max (XML)
        File mlFile = new File("/downloads/file-e9cce82f-62bcf6e4.bin");
        if (mlFile.exists()) {
            byte[] ml = read(mlFile);
            check("magic lantern file recognised", XmlBoxDb.looksLike(ml), "detection failed");
            XmlBoxDb mdb = XmlBoxDb.parse(ml);
            eq("magic lantern satellites", 31, mdb.loadSatellites().size());
            eq("magic lantern favourite groups", 30, mdb.loadFavoriteNames().size());
            eq("magic lantern transponders", 566, mdb.loadTransponders().size());
            List<Channel> mlc = mdb.loadChannels();
            eq("magic lantern channels", 4172, mlc.size());
            int mlEnc = 0, mlHd = 0, mlNoTp = 0;
            for (Channel c : mlc) {
                if (c.cas == 1) mlEnc++;
                if (c.hd == 1) mlHd++;
                if (c.tpId == 0) mlNoTp++;
            }
            eq("magic lantern encrypted", 2218, mlEnc);
            eq("magic lantern hd", 1385, mlHd);
            eq("magic lantern channels without a transponder", 0, mlNoTp);
            mdb.save(mlc, new ArrayList<Long>());
            check("magic lantern save without changes keeps every byte",
                    Arrays.equals(ml, mdb.toBytes()), "bytes differ");

            XmlBoxDb m2 = XmlBoxDb.parse(ml);
            ChannelStore mst = new ChannelStore();
            mst.load(m2);
            List<Channel> mtv = mst.all(ChannelStore.TV);
            Map<String, Integer> nameCount = new java.util.HashMap<String, Integer>();
            for (Channel c : mtv) {
                Integer n = nameCount.get(c.name);
                nameCount.put(c.name, n == null ? 1 : n + 1);
            }
            int pick = -1;
            for (int i = 0; i < mtv.size(); i++) {
                if (nameCount.get(mtv.get(i).name) == 1) { pick = i; break; }
            }
            check("magic lantern has a uniquely named channel", pick >= 0, "none");
            Channel mlDelete = mtv.get(pick);
            String mlNext = mtv.get(pick + 1).name;
            List<Channel> mlDel = new ArrayList<Channel>();
            mlDel.add(mlDelete);
            eq("magic lantern delete", 1, mst.delete(mlDel));
            mst.flush(m2);
            XmlBoxDb m3 = XmlBoxDb.parse(m2.toBytes());
            ChannelStore m3st = new ChannelStore();
            m3st.load(m3);
            eq("magic lantern count after delete", 4171, m3st.size());
            int seen = 0;
            for (Channel c : m3st.all(ChannelStore.TV)) if (mlDelete.name.equals(c.name)) seen++;
            check("magic lantern deleted channel gone", seen == 0, "still there " + seen + " times");
            check("magic lantern delete keeps the other numbers", mlNext.equals(m3st.all(ChannelStore.TV).get(pick).name),
                    "got " + m3st.all(ChannelStore.TV).get(pick).name);

            XmlBoxDb m4 = XmlBoxDb.parse(ml);
            ChannelStore m4st = new ChannelStore();
            m4st.load(m4);
            List<Channel> m4tv = m4st.all(ChannelStore.TV);
            Channel mlRename = m4tv.get(3);
            Channel mlMove = m4tv.get(100);
            String mlName = "قناة تجربة";
            check("magic lantern rename", m4st.rename(mlRename, mlName), "rename refused");
            List<Channel> mlOne = new ArrayList<Channel>();
            mlOne.add(mlMove);
            eq("magic lantern move ok", MoveResult.OK, m4st.moveToPosition(m4tv, mlOne, 3).status);
            m4st.flush(m4);
            XmlBoxDb m5 = XmlBoxDb.parse(m4.toBytes());
            ChannelStore m5st = new ChannelStore();
            m5st.load(m5);
            List<Channel> m5tv = m5st.all(ChannelStore.TV);
            boolean mlRenamed = false;
            for (Channel c : m5tv) if (mlName.equals(c.name)) mlRenamed = true;
            check("magic lantern rename survived", mlRenamed, "new name not found");
            check("magic lantern moved channel is third", mlMove.name.equals(m5tv.get(2).name),
                    "got " + m5tv.get(2).name);
            eq("magic lantern count after rename and move", 4172, m5st.size());
            String mlBefore = new String(ml, "UTF-8");
            String mlAfter = new String(m4.toBytes(), "UTF-8");
            int e1 = mlBefore.indexOf("<channel ");
            int e2 = mlAfter.indexOf("<channel ");
            check("magic lantern leaves untouched elements byte for byte",
                    mlBefore.substring(e1, mlBefore.indexOf("/>", e1)).equals(mlAfter.substring(e2, mlAfter.indexOf("/>", e2))),
                    "an untouched element changed");
        }

        // ------------------------------- Hero V3 / StarNet 4000 Twin Plus / 5000 (SQLite)
        File heroFile = new File("/downloads/file-bc67a24e.bin");
        if (heroFile.exists()) {
            byte[] hero = read(heroFile);
            check("hero file recognised", SqlBoxDb.looksLike(hero), "detection failed");
            File heroWork = new File("/tmp/ce-hero-test.db");
            java.nio.file.Files.write(heroWork.toPath(), hero);
            SqlBoxDb hdb = new SqlBoxDb(new JdbcSql(heroWork.getAbsolutePath()));
            eq("hero satellites", 97, hdb.loadSatellites().size());
            eq("hero transponders", 2682, hdb.loadTransponders().size());
            eq("hero favourite groups", 32, hdb.loadFavoriteNames().size());
            List<Channel> hc = hdb.loadChannels();
            eq("hero channels", 3216, hc.size());
            ChannelStore hstore = new ChannelStore();
            hstore.load(hdb);
            eq("hero tv", 2208, hstore.count(ChannelStore.TV));
            eq("hero radio", 1008, hstore.count(ChannelStore.RADIO));
            int hEnc = 0, hHd = 0, hFav = 0;
            for (Channel c : hc) {
                if (c.cas == 1) hEnc++;
                if (c.hd == 1) hHd++;
                if (c.fav != 0) hFav++;
            }
            eq("hero encrypted", 256, hEnc);
            eq("hero hd", 169, hHd);
            eq("hero favourites", 395, hFav);
            hstore.flush(hdb);
            hdb.close();
            check("hero save without changes keeps every byte", Arrays.equals(hero, read(heroWork)), "bytes differ");

            java.nio.file.Files.write(heroWork.toPath(), hero);
            SqlBoxDb h2 = new SqlBoxDb(new JdbcSql(heroWork.getAbsolutePath()));
            ChannelStore hs = new ChannelStore();
            hs.load(h2);
            List<Channel> htv = hs.all(ChannelStore.TV);
            Channel hRen = htv.get(3), hDel = htv.get(7), hMove = htv.get(50), hFavCh = htv.get(4);
            String hName = "قناة تجربة";
            hs.rename(hRen, hName);
            List<Channel> hDelList = new ArrayList<Channel>();
            hDelList.add(hDel);
            eq("hero delete", 1, hs.delete(hDelList));
            List<Channel> hOne = new ArrayList<Channel>();
            hOne.add(hMove);
            eq("hero move ok", MoveResult.OK, hs.moveToPosition(htv, hOne, 2).status);
            check("hero favourite", hs.addFavorite(hFavCh, 0), "favourite refused");
            hs.flush(h2);
            h2.close();

            SqlBoxDb h3 = new SqlBoxDb(new JdbcSql(heroWork.getAbsolutePath()));
            ChannelStore h3s = new ChannelStore();
            h3s.load(h3);
            List<Channel> h3tv = h3s.all(ChannelStore.TV);
            eq("hero count after delete", 3215, h3s.size());
            boolean hRenamed = false, hGone = true;
            for (Channel c : h3tv) {
                if (hName.equals(c.name)) hRenamed = true;
                if (c.id == hDel.id) hGone = false;
            }
            check("hero rename survived", hRenamed, "not found");
            check("hero deleted channel gone", hGone, "still there");
            check("hero moved channel is second", hMove.name.equals(h3tv.get(1).name), "got " + h3tv.get(1).name);
            boolean hFavOk = false;
            for (Channel c : h3tv) if (c.id == hFavCh.id && (c.fav & 1) != 0) hFavOk = true;
            check("hero favourite survived", hFavOk, "bit not set");
            h3.close();

            JdbcSql q = new JdbcSql(heroWork.getAbsolutePath());
            String audioLeft = q.query("select count(*) from audio_table where prog_id=?", String.valueOf(hDel.id)).get(0)[0];
            check("hero deleted channel has no audio rows", "0".equals(audioLeft), "left " + audioLeft);
            String mapLeft = q.query("select count(*) from sat_program_mapping_table where program_id=?", String.valueOf(hDel.id)).get(0)[0];
            check("hero deleted channel has no mapping row", "0".equals(mapLeft), "left " + mapLeft);
            String dupes = q.query("select count(*) from (select tv_type, disp_order, count(*) n from program_table"
                    + " group by 1,2 having n>1)").get(0)[0];
            check("hero no duplicate order values", "0".equals(dupes), "dupes " + dupes);
            q.close();
        }

        // ---------------------------------- Hello Box 8 real user list (favourites set)
        File hbReal = new File("/downloads/file-e8d1db02.bin");
        if (hbReal.exists()) {
            byte[] real = read(hbReal);
            check("hello box real file recognised", Hb8.looksLike(real), "detection failed");
            byte[] realRaw = Hb8.decode(real);
            eq("hello box real file decodes to its full size", 191570, realRaw.length);
            Hb8.Doc realDoc = Hb8.Doc.parse(realRaw);
            eq("hello box real file records", 890, realDoc.recs.size());
            Hb8Db realDb = new Hb8Db(Hb8.Doc.parse(realRaw));
            ChannelStore realStore = new ChannelStore();
            realStore.load(realDb);
            eq("hello box real satellites", 1, realStore.satellites().size());
            eq("hello box real channels", 797, realStore.size());
            eq("hello box real tv", 600, realStore.count(ChannelStore.TV));
            eq("hello box real radio", 197, realStore.count(ChannelStore.RADIO));
            int withFav = 0, maxBit = -1;
            for (int t = 0; t < 2; t++) {
                for (Channel c : realStore.all(t)) {
                    if (c.fav != 0) withFav++;
                    for (int b = 0; b < 32; b++) if ((c.fav & (1 << b)) != 0 && b > maxBit) maxBit = b;
                }
            }
            eq("hello box real favourites", 687, withFav);
            eq("hello box favourite groups used", 15, maxBit);

            Hb8.Doc realNoop = Hb8.Doc.parse(realRaw);
            Hb8Db realNoopDb = new Hb8Db(realNoop);
            ChannelStore realNoopStore = new ChannelStore();
            realNoopStore.load(realNoopDb);
            realNoopStore.flush(realNoopDb);
            check("hello box real save without changes keeps every byte",
                    Arrays.equals(realRaw, realNoop.serialize()), "bytes differ");

            Hb8.Doc realEdit = Hb8.Doc.parse(realRaw);
            Hb8Db realEditDb = new Hb8Db(realEdit);
            ChannelStore realEditStore = new ChannelStore();
            realEditStore.load(realEditDb);
            List<Channel> realTv = realEditStore.all(ChannelStore.TV);
            Channel realMove = realTv.get(100);
            String realMoveName = realMove.name;
            Channel realFav = realTv.get(5);
            int realFavBefore = realFav.fav;
            List<Channel> realOne = new ArrayList<Channel>();
            realOne.add(realMove);
            eq("hello box real move ok", MoveResult.OK, realEditStore.moveToPosition(realTv, realOne, 3).status);
            check("hello box real favourite", realEditStore.addFavorite(realFav, 2), "favourite refused");
            realEditStore.flush(realEditDb);
            byte[] realOut = realEdit.serialize();

            Hb8.Doc realBack = Hb8.Doc.parse(realOut);
            ChannelStore realBackStore = new ChannelStore();
            realBackStore.load(new Hb8Db(realBack));
            List<Channel> realBackTv = realBackStore.all(ChannelStore.TV);
            check("hello box real moved channel is third", realMoveName.equals(realBackTv.get(2).name),
                    "got " + realBackTv.get(2).name);
            Channel favBack = null;
            for (Channel c : realBackTv) if (c.name.equals(realFav.name)) favBack = c;
            check("hello box real favourite bit set", favBack != null && favBack.fav == (realFavBefore | 4),
                    "fav " + (favBack == null ? "channel missing" : String.valueOf(favBack.fav)));
            int[] realPos = new int[2];
            int logicBad = 0;
            for (Hb8.Rec rr : realBack.recs) {
                if (rr.isSatellite() || rr.isTransponder()) continue;
                int t = Hb8Db.isRadio(Integer.parseInt(rr.get(Hb8.CH_S_TYPE).trim())) ? 1 : 0;
                realPos[t]++;
                if (!String.valueOf(realPos[t]).equals(rr.get(Hb8.CH_LOGIC).trim())) logicBad++;
            }
            eq("hello box channel numbers follow the new order", 0, logicBad);
            byte[] realZipped = Hb8.encode(realOut);
            check("hello box real recompressed stream decodes back",
                    Arrays.equals(realOut, Hb8.decode(realZipped)), "round trip failed");
        }

        // ------------------------------------------------- favourite group order and names
        File nsvc = new File("/downloads/SVC_261116_ar2.nsvc");
        if (nsvc.exists()) {
            File nwork = new File("/tmp/ce-fav-nsvc.nsvc");
            java.nio.file.Files.write(nwork.toPath(), read(nsvc));
            JdbcChannelDb ndb = new JdbcChannelDb(nwork.getAbsolutePath());
            List<String> names = ndb.loadFavoriteNames();
            eq("icon favourite groups", 21, names.size());
            List<Channel> nch = ndb.loadChannels();
            String firstName = names.get(0), secondName = names.get(1);
            int[] order = new int[names.size()];
            for (int i = 0; i < order.length; i++) order[i] = i;
            order[0] = 1;
            order[1] = 0;
            List<String> wanted = new ArrayList<String>(names);
            wanted.set(0, secondName);
            wanted.set(1, firstName);
            ndb.setFavouriteGroups(order, wanted);
            ndb.save(nch, new ArrayList<Long>());
            ndb.close();
            JdbcChannelDb ndb2 = new JdbcChannelDb(nwork.getAbsolutePath());
            List<String> after = ndb2.loadFavoriteNames();
            check("icon favourite group order changed", secondName.equals(after.get(0)) && firstName.equals(after.get(1)),
                    "got " + after.get(0) + " / " + after.get(1));
            ndb2.close();
        }

        File hero2 = new File("/downloads/file-bc67a24e.bin");
        if (hero2.exists()) {
            File hwork = new File("/tmp/ce-fav-hero.db");
            java.nio.file.Files.write(hwork.toPath(), read(hero2));
            SqlBoxDb hdb2 = new SqlBoxDb(new JdbcSql(hwork.getAbsolutePath()));
            List<String> hnames = hdb2.loadFavoriteNames();
            List<Channel> hchs = hdb2.loadChannels();
            eq("hero favourite groups", 32, hnames.size());
            String h0 = hnames.get(0), h1 = hnames.get(1);
            int[] horder = new int[hnames.size()];
            for (int i = 0; i < horder.length; i++) horder[i] = i;
            horder[0] = 1;
            horder[1] = 0;
            List<String> hwanted = new ArrayList<String>(hnames);
            hwanted.set(0, h1);
            hwanted.set(1, h0);
            hdb2.setFavouriteGroups(horder, hwanted);
            hdb2.save(hchs, new ArrayList<Long>());
            hdb2.close();
            SqlBoxDb hdb3 = new SqlBoxDb(new JdbcSql(hwork.getAbsolutePath()));
            List<String> hafter = hdb3.loadFavoriteNames();
            check("hero favourite group order changed", h1.equals(hafter.get(0)) && h0.equals(hafter.get(1)),
                    "got " + hafter.get(0) + " / " + hafter.get(1));
            Channel bit0 = null;
            for (Channel c : hdb3.loadChannels()) if ((c.fav & 1) != 0) { bit0 = c; break; }
            check("hero group members follow their group", bit0 != null, "no channel left in the first group");
            hdb3.close();
        }

        File ml2 = new File("/downloads/file-e9cce82f-62bcf6e4.bin");
        if (ml2.exists()) {
            byte[] mlb = read(ml2);
            XmlBoxDb xdb = XmlBoxDb.parse(mlb);
            List<String> gnames = xdb.loadFavoriteNames();
            eq("magic lantern favourite groups", 30, gnames.size());
            List<Channel> gch = xdb.loadChannels();
            int[] gorder = new int[gnames.size()];
            for (int i = 0; i < gorder.length; i++) gorder[i] = i;
            gorder[0] = 1;
            gorder[1] = 0;
            List<String> gwanted = new ArrayList<String>(gnames);
            gwanted.set(0, "المجموعة الثانية");
            gwanted.set(1, "المجموعة الأولى");
            xdb.setFavouriteGroups(gorder, gwanted);
            xdb.save(gch, new ArrayList<Long>());
            XmlBoxDb xdb2 = XmlBoxDb.parse(xdb.toBytes());
            List<String> gafter = xdb2.loadFavoriteNames();
            check("magic lantern favourite group names and order changed",
                    "المجموعة الثانية".equals(gafter.get(0)) && "المجموعة الأولى".equals(gafter.get(1)),
                    "got " + gafter.get(0) + " / " + gafter.get(1));
            String raw = new String(xdb.toBytes(), "UTF-8");
            check("magic lantern group numbers rewritten", raw.contains("favName=\"المجموعة الثانية\" numble=\"1\""),
                    "numbering not rewritten");
        }

        // ------------------------------- Sunplus DK "db15" (Twin/Qviart style binary list)
        File db15File = new File("/downloads/format-samples/251.bin");
        if (db15File.exists()) {
            byte[] raw = read(db15File);
            check("db15 recognised", Db15.looksLike(raw), "detection failed");
            Db15.Doc doc = Db15.parse(raw);
            check("db15 round trip is byte identical", java.util.Arrays.equals(raw, Db15.toBytes(doc)),
                    "bytes changed on an untouched save");
            eq("db15 satellites", 2, doc.sats.size());
            eq("db15 transponders", 143, doc.tps.size());
            eq("db15 channel records", 1130, doc.tv.size() + doc.radio.size());
            Db15Db ddb = new Db15Db(Db15.parse(raw));
            ChannelStore dst = new ChannelStore();
            dst.load(ddb);
            eq("db15 tv", 846, dst.count(ChannelStore.TV));
            eq("db15 radio", 284, dst.count(ChannelStore.RADIO));
            int denc = 0;
            for (Channel c : dst.all(ChannelStore.TV)) if (c.cas == 1) denc++;
            check("db15 marks scrambled services", denc > 0, "no scrambled channel found");
            check("db15 satellite named from the file", dst.satellites().size() > 0
                    && dst.satellites().get(0).name.length() > 0, "no satellite name");
            eq("db15 transponder frequency in MHz", 10815, dst.transponders().get(0).freq);

            Db15.Doc d3 = Db15.parse(raw);
            ChannelStore st3 = new ChannelStore();
            st3.load(new Db15Db(d3));
            List<Channel> tv3 = st3.all(ChannelStore.TV);
            Channel dkept = tv3.get(1);
            Channel dtarget = tv3.get(2);
            Channel dmover = tv3.get(4);
            String untouchedName = dkept.name;
            String renameTarget = dtarget.name;
            List<Channel> dsel = new ArrayList<Channel>();
            dsel.add(dmover);
            MoveResult dmv = st3.moveToPosition(tv3, dsel, 1);
            check("db15 move accepted", dmv.status == MoveResult.OK, "status " + dmv.status);
            st3.clearSelection();
            check("db15 rename accepted", st3.rename(dtarget, "قناة الاختبار"), "rename refused");
            st3.flush(new Db15Db(d3));
            byte[] dout = Db15.toBytes(d3);
            eq("db15 keeps its size after edits", raw.length, dout.length);
            Db15.Doc d4 = Db15.parse(dout);
            ChannelStore st4 = new ChannelStore();
            st4.load(new Db15Db(d4));
            List<Channel> tv4 = st4.all(ChannelStore.TV);
            check("db15 moved channel is first", dmover.name.equals(tv4.get(0).name), "got " + tv4.get(0).name);
            boolean renamedOk = false, keptOk = false, targetGone = true;
            for (Channel c : tv4) {
                if ("قناة الاختبار".equals(c.name)) renamedOk = true;
                if (untouchedName.equals(c.name)) keptOk = true;
                if (renameTarget.equals(c.name)) targetGone = false;
            }
            check("db15 renamed channel kept its name", renamedOk, "renamed channel lost");
            check("db15 old name is gone", targetGone, "the old name is still there");
            check("db15 untouched channel kept its name", keptOk, "an untouched channel changed");
            check("db15 positions stay contiguous", contiguous(tv4), "gap after move");
        }

        File db15b = new File("/downloads/format-samples/255.bin");
        if (db15b.exists()) {
            byte[] raw2 = read(db15b);
            Db15.Doc d2 = Db15.parse(raw2);
            check("db15 second file round trip is byte identical", java.util.Arrays.equals(raw2, Db15.toBytes(d2)),
                    "bytes changed");
            eq("db15 second file satellites", 35, d2.sats.size());
            eq("db15 second file channels", 3938, d2.tv.size() + d2.radio.size());
        }

        // ------------------------------- Enigma2 lamedb (plain text)
        File e2File = new File("/downloads/format-samples/lamedb");
        if (e2File.exists()) {
            byte[] e2raw = read(e2File);
            check("lamedb recognised", Enigma.looksLike(e2raw), "detection failed");
            Enigma.Doc edoc = Enigma.parse(e2raw);
            check("lamedb round trip is byte identical", java.util.Arrays.equals(e2raw, Enigma.toBytes(edoc)),
                    "bytes changed on an untouched save");
            eq("lamedb transponders", 140, edoc.tps.size());
            eq("lamedb services", 1880, edoc.services.size());
            EnigmaDb edb = new EnigmaDb(Enigma.parse(e2raw));
            ChannelStore est = new ChannelStore();
            est.load(edb);
            eq("lamedb tv", 1522, est.count(ChannelStore.TV));
            eq("lamedb radio", 358, est.count(ChannelStore.RADIO));
            int eenc = 0;
            for (Channel c : est.all(ChannelStore.TV)) if (c.cas == 1) eenc++;
            check("lamedb marks scrambled services", eenc > 0, "no scrambled service found");
            check("lamedb satellite from namespace", est.satellites().size() > 0
                    && est.satellites().get(0).name.endsWith("E") || est.satellites().get(0).name.endsWith("W"),
                    "bad satellite label");

            Enigma.Doc e3 = Enigma.parse(e2raw);
            ChannelStore st5 = new ChannelStore();
            st5.load(new EnigmaDb(e3));
            List<Channel> etv = st5.all(ChannelStore.TV);
            Channel ekeptC = etv.get(1);
            Channel etargetC = etv.get(2);
            String ekept = ekeptC.name;
            String erenameTarget = etargetC.name;
            Channel emover = etv.get(5);
            List<Channel> esel = new ArrayList<Channel>();
            esel.add(emover);
            MoveResult emv = st5.moveToPosition(etv, esel, 1);
            check("lamedb move accepted", emv.status == MoveResult.OK, "status " + emv.status);
            st5.clearSelection();
            check("lamedb rename accepted", st5.rename(etargetC, "قناة تجريبية"), "rename refused");
            st5.flush(new EnigmaDb(e3));
            byte[] eout = Enigma.toBytes(e3);
            Enigma.Doc e4 = Enigma.parse(eout);
            ChannelStore st6 = new ChannelStore();
            st6.load(new EnigmaDb(e4));
            List<Channel> etv2 = st6.all(ChannelStore.TV);
            check("lamedb moved service is first", emover.name.equals(etv2.get(0).name), "got " + etv2.get(0).name);
            int eRenamed = 0, eOldBefore = 0, eOldAfter = 0, eKept = 0;
            for (Channel c : etv2) {
                if ("قناة تجريبية".equals(c.name)) eRenamed++;
                if (erenameTarget.equals(c.name)) eOldAfter++;
                if (ekept.equals(c.name)) eKept++;
            }
            for (Channel c : etv) if (erenameTarget.equals(c.name)) eOldBefore++;
            check("lamedb renamed service kept its name", eRenamed == 1, "found " + eRenamed);
            check("lamedb kept the file's own duplicate names", eOldAfter <= eOldBefore,
                    "before " + eOldBefore + " after " + eOldAfter);
            check("lamedb untouched service kept its name", eKept > 0, "an untouched service changed");
            check("lamedb keeps every service", edoc.services.size() == e4.services.size(),
                    "service count changed");
        }

        // ------------------------------- Twin DB (SQLite)
        File twinFile = new File("/downloads/format-samples/313.bin");
        if (twinFile.exists()) {
            byte[] twin = read(twinFile);
            check("twin db recognised", TwinDb.looksLike(twin), "detection failed");
            File twinWork = new File("/tmp/ce-twin-test.db");
            java.nio.file.Files.write(twinWork.toPath(), twin);
            TwinDb tdb = new TwinDb(new JdbcSql(twinWork.getAbsolutePath()));
            eq("twin db satellites", 45, tdb.loadSatellites().size());
            eq("twin db transponders", 1052, tdb.loadTransponders().size());
            eq("twin db favourite groups", 12, tdb.loadFavoriteNames().size());
            List<Channel> tch = tdb.loadChannels();
            eq("twin db channels", 4615, tch.size());
            ChannelStore tstore = new ChannelStore();
            tstore.load(new TwinDb(new JdbcSql(twinWork.getAbsolutePath())));
            eq("twin db tv", 4535, tstore.count(ChannelStore.TV));
            eq("twin db radio", 80, tstore.count(ChannelStore.RADIO));
            List<Channel> ttv = tstore.all(ChannelStore.TV);
            Channel tkeptC = ttv.get(1);
            Channel ttargetC = ttv.get(2);
            String tkept = tkeptC.name;
            String trenameTarget = ttargetC.name;
            Channel tmover = ttv.get(6);
            List<Channel> tsel = new ArrayList<Channel>();
            tsel.add(tmover);
            MoveResult tmv = tstore.moveToPosition(ttv, tsel, 1);
            check("twin db move accepted", tmv.status == MoveResult.OK, "status " + tmv.status);
            tstore.clearSelection();
            check("twin db rename accepted", tstore.rename(ttargetC, "قناة الاختبار"), "rename refused");
            tstore.flush(new TwinDb(new JdbcSql(twinWork.getAbsolutePath())));
            ChannelStore tafter = new ChannelStore();
            tafter.load(new TwinDb(new JdbcSql(twinWork.getAbsolutePath())));
            List<Channel> ttv2 = tafter.all(ChannelStore.TV);
            check("twin db moved channel is first", tmover.name.equals(ttv2.get(0).name), "got " + ttv2.get(0).name);
            boolean tRenamed = false, tKept = false, tGone = true;
            for (Channel c : ttv2) {
                if ("قناة الاختبار".equals(c.name)) tRenamed = true;
                if (tkept.equals(c.name)) tKept = true;
                if (trenameTarget.equals(c.name)) tGone = false;
            }
            check("twin db renamed channel kept its name", tRenamed, "renamed channel lost");
            check("twin db old name is gone", tGone, "the old name is still there");
            check("twin db untouched channel kept its name", tKept, "an untouched channel changed");
            eq("twin db keeps every channel", 4615, tafter.size());
            check("twin db numbers stay contiguous", contiguous(ttv2), "gap after move");
        }

        TpTests.run();

        SatTests.run();

        ArabizeTests.run();
        FeatureTests.run();
        NameSearchTests.run();
        TpEditTests.run();

        LockSkipTests.run();

        System.out.println("RESULT pass=" + pass + " fail=" + fail);
        if (fail > 0) System.exit(1);
    }

    static Channel findById(ChannelStore s, long id) {
        for (Channel c : s.all(ChannelStore.TV)) if (c.id == id) return c;
        for (Channel c : s.all(ChannelStore.RADIO)) if (c.id == id) return c;
        return null;
    }

    static int duplicateCount(List<Channel> list) {
        java.util.Set<Integer> seen = new java.util.HashSet<Integer>();
        int dup = 0;
        for (Channel c : list) if (!seen.add(Integer.valueOf(c.idx))) dup++;
        return dup;
    }

    static boolean contiguous(List<Channel> list) {
        for (int i = 0; i < list.size(); i++) if (list.get(i).idx != i) return false;
        return true;
    }

    static String hex(byte[] b) {
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < Math.min(b.length, 20); i++) s.append(String.format("%02x", b[i]));
        return s.toString();
    }

    static byte[] read(File f) throws Exception {
        FileInputStream in = new FileInputStream(f);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[65536];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        in.close();
        return out.toByteArray();
    }

    static void write(File f, byte[] data) throws Exception {
        FileOutputStream out = new FileOutputStream(f);
        out.write(data);
        out.close();
    }
}
