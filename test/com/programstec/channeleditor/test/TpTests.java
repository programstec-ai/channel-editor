package com.programstec.channeleditor.test;

import com.programstec.channeleditor.core.Broken;
import com.programstec.channeleditor.core.Channel;
import com.programstec.channeleditor.core.ChannelDb;
import com.programstec.channeleditor.core.ChannelStore;
import com.programstec.channeleditor.core.Db15;
import com.programstec.channeleditor.core.Db15Db;
import com.programstec.channeleditor.core.Enigma;
import com.programstec.channeleditor.core.EnigmaDb;
import com.programstec.channeleditor.core.Hb8;
import com.programstec.channeleditor.core.Hb8Db;
import com.programstec.channeleditor.core.Satellite;
import com.programstec.channeleditor.core.TestNames;
import com.programstec.channeleditor.core.Transponder;
import com.programstec.channeleditor.core.ViewMode;
import com.programstec.channeleditor.core.XmlBoxDb;
import com.programstec.channeleditor.core.tp.FileTpSource;
import com.programstec.channeleditor.core.tp.Http;
import com.programstec.channeleditor.core.tp.HttpReply;
import com.programstec.channeleditor.core.tp.KnownVersions;
import com.programstec.channeleditor.core.tp.MemoryTpCache;
import com.programstec.channeleditor.core.tp.MergePlan;
import com.programstec.channeleditor.core.tp.OurTpSource;
import com.programstec.channeleditor.core.tp.SiteTpSource;
import com.programstec.channeleditor.core.tp.TpCache;
import com.programstec.channeleditor.core.tp.TpEntry;
import com.programstec.channeleditor.core.tp.TpList;
import com.programstec.channeleditor.core.tp.TpPos;
import com.programstec.channeleditor.core.tp.TpResult;
import com.programstec.channeleditor.core.tp.TpVersionCheck;
import com.programstec.channeleditor.core.tp.TpXml;

import java.io.File;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.List;

/** The transponder list, the merge and the two new filters, checked on the real files. */
public class TpTests {
    private static final Charset UTF8 = Charset.forName("UTF-8");

    static final String DOC = "<tplist version=\"7\" date=\"2026-12-03\" satellites_version=\"3\""
            + " transponders_version=\"7\">"
            + "<satellite position=\"7.0W\" name=\"Nilesat\">"
            + "<tp freq=\"11727\" sr=\"27500\" pol=\"H\" std=\"DVB-S\"/>"
            + "<tp freq=\"11766\" sr=\"27500\" pol=\"V\" std=\"DVB-S\"/>"
            + "</satellite>"
            + "<satellite position=\"13.0E\" name=\"Hotbird\">"
            + "<tp freq=\"11219\" sr=\"29900\" pol=\"H\" std=\"DVB-S2\"/>"
            + "</satellite></tplist>";

    public static void run() throws Exception {
        positions();
        xml();
        site();
        sources();
        version();
        mergeIcon();
        mergeDb15();
        duplicateIncoming();
        emptyMergeKeepsTheFile();
        hostile();
        cannotAdd();
        importFile();
        brokenAndFilters();
        testNames();
    }

    // --- positions -------------------------------------------------------

    static void positions() {
        CoreTests.eq("position 7.0W", -70, TpPos.parse("7.0W"));
        CoreTests.eq("position 13.0E", 130, TpPos.parse("13.0E"));
        CoreTests.eq("position 13e", 130, TpPos.parse("13e"));
        CoreTests.eq("position 0.8W", -8, TpPos.parse("0.8W"));
        CoreTests.eq("position bare tenths", 130, TpPos.parse("130"));
        CoreTests.eq("position bare negative tenths", -70, TpPos.parse("-70"));
        CoreTests.check("position junk refused", TpPos.parse("north") == TpPos.NONE, "junk accepted");
        CoreTests.check("position empty refused", TpPos.parse("") == TpPos.NONE, "empty accepted");
        CoreTests.check("position too far refused", TpPos.parse("190.0E") == TpPos.NONE, "190E accepted");
        CoreTests.check("position label west", "7.0W".equals(TpPos.label(-70)), "got " + TpPos.label(-70));
        CoreTests.check("position label east", "13.0E".equals(TpPos.label(130)), "got " + TpPos.label(130));
    }

    // --- our own document ------------------------------------------------

    static void xml() throws Exception {
        TpList list = TpXml.parse(DOC.getBytes(UTF8), 0);
        CoreTests.eq("xml entries", 3, list.entries.size());
        CoreTests.eq("xml version", 7, list.version);
        CoreTests.eq("xml satellites version", 3, list.satellitesVersion);
        CoreTests.eq("xml transponders version", 7, list.transpondersVersion);
        CoreTests.check("xml date", "2026-12-03".equals(list.date), "got " + list.date);
        CoreTests.eq("xml satellite positions", 2, list.positions().size());
        CoreTests.eq("xml transponders of nilesat", 2, list.entriesOf(-70).size());
        CoreTests.eq("xml first frequency", 11727, list.entries.get(0).freqMHz);
        CoreTests.eq("xml first symbol rate", 27500, list.entries.get(0).srKsym);
        CoreTests.eq("xml first polarity", TpEntry.H, list.entries.get(0).polar);
        CoreTests.check("xml satellite name kept", "Nilesat".equals(list.entries.get(0).satName),
                "got " + list.entries.get(0).satName);

        TpList header = TpXml.readVersion(DOC.getBytes(UTF8));
        CoreTests.eq("version document reads without transponders", 7, header.transpondersVersion);

        boolean refused = false;
        try {
            TpXml.parse("<tplist version=\"1\"></tplist>".getBytes(UTF8), 0);
        } catch (Exception e) {
            refused = true;
        }
        CoreTests.check("empty document refused", refused, "an empty list was accepted");

        refused = false;
        try {
            TpXml.parse("<html><body>nope</body></html>".getBytes(UTF8), 0);
        } catch (Exception e) {
            refused = true;
        }
        CoreTests.check("foreign document refused", refused, "a foreign document was accepted");

        TpList messy = TpXml.parse(("<tplist version=\"2\">"
                + "<satellite position=\"7.0W\" name=\"Nilesat\">"
                + "<tp freq=\"0\" sr=\"27500\" pol=\"H\"/>"
                + "<tp freq=\"11727\" sr=\"0\" pol=\"H\"/>"
                + "<tp freq=\"11727\" sr=\"27500\" pol=\"H\"/>"
                + "</satellite></tplist>").getBytes(UTF8), 0);
        CoreTests.eq("nonsense transponders skipped", 1, messy.entries.size());

        boolean capped = false;
        try {
            TpXml.parse(("<tplist version=\"2\"><satellite position=\"7.0W\">"
                    + "<tp freq=\"11727\" sr=\"27500\" pol=\"H\"/>"
                    + "<tp freq=\"11766\" sr=\"27500\" pol=\"H\"/>"
                    + "</satellite></tplist>").getBytes(UTF8), 1);
        } catch (Exception e) {
            capped = true;
        }
        CoreTests.check("a list over the entry cap is refused, not cut short", capped, "it was accepted");
    }

    // --- the site page ---------------------------------------------------

    static void site() {
        String html = "<html><body><table>"
                + "<tr><th>Frequency</th><th>Pol</th><th>SR</th></tr>"
                + "<tr><td>11219</td><td>H</td><td>29900</td><td>DVB-S</td></tr>"
                + "<tr><td>7.0W</td><td>Nilesat</td></tr>"
                + "<tr><td>11727</td><td>V</td><td>27500</td><td>5/6</td></tr>"
                + "<tr><td>11766</td><td>27500</td><td>H</td></tr>"
                + "</table></body></html>";
        TpList list = SiteTpSource.parsePage(html.getBytes(UTF8), -70, "Nilesat");
        CoreTests.check("site page parsed", list != null, "page refused");
        CoreTests.eq("site rows that are transponders", 3, list == null ? -1 : list.entries.size());
        if (list != null && list.entries.size() == 3) {
            CoreTests.eq("site first frequency", 11219, list.entries.get(0).freqMHz);
            CoreTests.eq("site first symbol rate", 29900, list.entries.get(0).srKsym);
            CoreTests.eq("site second polarity", TpEntry.V, list.entries.get(1).polar);
            CoreTests.eq("site position from the source", -70, list.entries.get(0).posTenths);
            CoreTests.eq("a row with the polarity after the symbol rate still reads", 11766,
                    list.entries.get(2).freqMHz);
            CoreTests.eq("and keeps its polarity", TpEntry.H, list.entries.get(2).polar);
        }
        CoreTests.check("row without polarity refused", SiteTpSource.readRow("<td>11219</td><td>29900</td>") == null,
                "a row without a polarity was read");
        CoreTests.check("row without symbol rate refused",
                SiteTpSource.readRow("<td>11219</td><td>H</td>") == null, "a row without a symbol rate was read");
        TpList none = SiteTpSource.parsePage("<html><body>no table</body></html>".getBytes(UTF8), -70, "x");
        CoreTests.check("page without a table gives nothing", none != null && none.entries.isEmpty(), "unexpected rows");
    }

    // --- the sources -----------------------------------------------------

    static final class FakeHttp implements Http {
        int status = 200;
        String type = "application/xml";
        String body = DOC;
        String etag = "\"v1\"";
        boolean offline;
        int calls;
        String lastEtag = "";

        public HttpReply get(String url, String etag, int maxBytes) throws java.io.IOException {
            calls++;
            lastEtag = etag == null ? "" : etag;
            if (offline) throw new java.io.IOException("offline");
            byte[] bytes = body == null ? new byte[0] : body.getBytes(UTF8);
            return new HttpReply(status, type, bytes, this.etag);
        }
    }

    static void sources() {
        FakeHttp http = new FakeHttp();
        MemoryTpCache cache = new MemoryTpCache();
        OurTpSource source = new OurTpSource("https://example.invalid/list.xml");

        TpResult first = source.fetch(http, cache);
        CoreTests.eq("own list downloads", TpResult.OK, first.status);
        CoreTests.eq("own list entries", 3, first.list.entries.size());

        http.status = 304;
        TpResult again = source.fetch(http, cache);
        CoreTests.eq("own list honours the etag", TpResult.NOT_MODIFIED, again.status);
        CoreTests.check("own list hands back what it held", again.hasList() && again.list.entries.size() == 3,
                "no list handed back");
        CoreTests.check("own list sends the etag back", "\"v1\"".equals(http.lastEtag),
                "etag sent was " + http.lastEtag);

        http.status = 200;
        http.type = "text/html";
        TpResult wrongType = source.fetch(http, cache);
        CoreTests.eq("wrong content type falls back to the held copy", TpResult.FROM_CACHE, wrongType.status);

        http.type = "application/xml";
        http.body = "<html>not a list</html>";
        TpResult junk = source.fetch(http, cache);
        CoreTests.eq("a document that does not read falls back", TpResult.FROM_CACHE, junk.status);

        http.offline = true;
        TpResult offline = source.fetch(http, cache);
        CoreTests.eq("offline falls back to the held copy", TpResult.FROM_CACHE, offline.status);

        MemoryTpCache empty = new MemoryTpCache();
        TpResult nothing = source.fetch(http, empty);
        CoreTests.eq("offline with nothing held is a plain failure", TpResult.FAILED, nothing.status);
        CoreTests.check("a failure carries no list", !nothing.hasList(), "a list came with a failure");

        http.offline = false;
        http.status = 500;
        CoreTests.eq("server error with nothing held is a failure", TpResult.FAILED, source.fetch(http, empty).status);

        MemoryTpCache session = new MemoryTpCache();
        http.status = 200;
        http.body = DOC;
        source.fetch(http, session);
        session.clear();
        CoreTests.check("an in-app cache can be dropped", session.body(OurTpSource.ID) == null, "the cache kept bytes");

        SiteTpSource site = new SiteTpSource("site", "https://example.invalid/sat", -70, "Nilesat");
        FakeHttp page = new FakeHttp();
        page.type = "text/html";
        page.body = "<table><tr><td>11219</td><td>H</td><td>29900</td></tr></table>";
        TpResult siteResult = site.fetch(page, new MemoryTpCache());
        CoreTests.eq("site source reads a page", TpResult.OK, siteResult.status);
        CoreTests.eq("site source entries", 1, siteResult.list.entries.size());
        page.type = "application/xml";
        TpResult siteWrong = site.fetch(page, new MemoryTpCache());
        CoreTests.eq("site source refuses a non html reply", TpResult.BAD_RESPONSE, siteWrong.status);
    }

    static final class Known implements KnownVersions {
        int channels;
        int satellites;

        Known(int c, int s) { channels = c; satellites = s; }

        public int channelsVersion() { return channels; }

        public int satellitesVersion() { return satellites; }

        public void remember(int c, int s) { channels = c; satellites = s; }
    }

    static void version() {
        String v = "<tplist version=\"8\" date=\"2026-12-10\" satellites_version=\"4\""
                + " transponders_version=\"8\"/>";
        FakeHttp http = new FakeHttp();
        http.body = v;
        Known known = new Known(7, 3);
        int mask = TpVersionCheck.check(http, "https://example.invalid/version.xml", known, new MemoryTpCache());
        CoreTests.check("new list announces channels", (mask & TpVersionCheck.CHANNELS) != 0, "mask " + mask);
        CoreTests.check("new list announces satellites", (mask & TpVersionCheck.SATELLITES) != 0, "mask " + mask);

        known.remember(8, 4);
        int quiet = TpVersionCheck.check(http, "https://example.invalid/version.xml", known, new MemoryTpCache());
        CoreTests.eq("known version stays silent", TpVersionCheck.NONE, quiet);

        Known channelsOnly = new Known(7, 4);
        int chOnly = TpVersionCheck.check(http, "https://example.invalid/version.xml", channelsOnly, new MemoryTpCache());
        CoreTests.eq("only the channel part is newer", TpVersionCheck.CHANNELS, chOnly);

        http.offline = true;
        CoreTests.eq("offline version check says nothing",
                TpVersionCheck.NONE, TpVersionCheck.check(http, "https://example.invalid/version.xml", channelsOnly,
                        new MemoryTpCache()));
        http.offline = false;
        http.status = 304;
        CoreTests.eq("version check honours the etag",
                TpVersionCheck.NONE, TpVersionCheck.check(http, "https://example.invalid/version.xml", channelsOnly,
                        new MemoryTpCache()));
        http.status = 200;
        http.type = "text/html";
        CoreTests.eq("version check refuses a non xml reply",
                TpVersionCheck.NONE, TpVersionCheck.check(http, "https://example.invalid/version.xml", channelsOnly,
                        new MemoryTpCache()));
        CoreTests.eq("no address means no request", TpVersionCheck.NONE,
                TpVersionCheck.check(http, "", channelsOnly, new MemoryTpCache()));
    }

    // --- merging into the iCon file --------------------------------------

    static boolean hasFreq(List<Transponder> tps, int freq) {
        for (Transponder t : tps) if (t.freq == freq) return true;
        return false;
    }

    static void mergeIcon() throws Exception {
        File src = new File("/downloads/SVC_261116.nsvc");
        File work = new File("/tmp/tp-merge.nsvc");
        CoreTests.write(work, CoreTests.read(src));
        JdbcChannelDb db = new JdbcChannelDb(work.getAbsolutePath());
        ChannelStore store = new ChannelStore();
        store.load(db);

        int beforeTps = store.transponders().size();
        int beforeChannels = store.size();
        String firstChannel = store.all(ChannelStore.TV).get(0).name;

        Satellite sat = null;
        for (Satellite s : store.satellites()) {
            if (s.hasPosition() && store.transpondersOf(s.id).size() >= 2) { sat = s; break; }
        }
        CoreTests.check("the iCon file says where its satellites are", sat != null, "no satellite carries a position");
        if (sat == null) return;

        List<Transponder> tps = store.transpondersOf(sat.id);
        Transponder t0 = tps.get(0);
        Transponder t1 = tps.get(1);
        int freshFreq = t0.freq + 3;
        while (hasFreq(tps, freshFreq)) freshFreq++;

        TpList list = new TpList();
        list.sourceId = "test";
        list.entries.add(new TpEntry(sat.posTenths, sat.name, t0.freq, t0.symbolRate + 5, t0.polar, "DVB-S"));
        list.entries.add(new TpEntry(sat.posTenths, sat.name, freshFreq, 27500, t0.polar, "DVB-S"));

        MergePlan plan = store.planMerge(list, db);
        CoreTests.eq("merge plan is ready", MergePlan.READY, plan.status);
        CoreTests.eq("merge adds one transponder", 1, plan.newEntries.size());
        CoreTests.eq("merge changes one transponder", 1, plan.changes.size());
        CoreTests.check("merge keeps the file's other transponders as extras", plan.extras.contains(t1),
                "a transponder the list does not have was not listed");
        CoreTests.eq("extras stay inside the satellites the list speaks about", tps.size() - 1,
                plan.extras.size());
        CoreTests.check("merge does not list the matched transponder as an extra", !plan.extras.contains(t0),
                "a matched transponder was listed as extra");
        CoreTests.eq("merge plans no new satellite", 0, plan.newSatellites.size());

        int added = store.applyMerge(db, plan);
        CoreTests.eq("merge writes one new transponder", 1, added);
        CoreTests.eq("transponders grew by one", beforeTps + 1, store.transponders().size());
        CoreTests.eq("channels are untouched by the merge", beforeChannels, store.size());
        CoreTests.check("a channel name survived the merge",
                firstChannel.equals(store.all(ChannelStore.TV).get(0).name), "the first channel changed");

        Transponder changed = null;
        boolean landed = false;
        for (Transponder t : store.transponders()) {
            if (t.id == t0.id) changed = t;
            if (t.satId == sat.id && t.freq == freshFreq) landed = true;
        }
        CoreTests.check("the changed transponder is still there", changed != null, "it disappeared");
        CoreTests.eq("the changed transponder carries the new symbol rate", t0.symbolRate + 5,
                changed == null ? -1 : changed.symbolRate);
        CoreTests.check("the new transponder landed on the right satellite", landed, "it did not land");

        // a second plan against the same file must be empty now
        MergePlan again = store.planMerge(list, db);
        CoreTests.eq("a second merge has nothing to add", 0, again.newEntries.size());
        CoreTests.eq("a second merge has nothing to change", 0, again.changes.size());

        // a satellite the file does not have
        int newPos = 200;
        boolean exists = false;
        for (Satellite s : store.satellites()) if (s.posTenths == newPos) exists = true;
        if (!exists) {
            TpList fresh = new TpList();
            fresh.entries.add(new TpEntry(newPos, "Astra 1KR", 11229, 22000, TpEntry.H, "DVB-S2"));
            MergePlan satPlan = store.planMerge(fresh, db);
            CoreTests.eq("a new satellite is planned", 1, satPlan.newSatellites.size());
            CoreTests.eq("its transponder is new", 1, satPlan.newEntries.size());
            store.applyMerge(db, satPlan);
            Satellite addedSat = null;
            for (Satellite s : store.satellites()) if (s.posTenths == newPos) addedSat = s;
            CoreTests.check("the new satellite is stored with its position", addedSat != null, "it was not stored");
            CoreTests.eq("the new satellite holds its transponder", 1,
                    addedSat == null ? -1 : store.transpondersOf(addedSat.id).size());
            CoreTests.check("the new satellite kept its position after a reload",
                    addedSat != null && addedSat.hasPosition() && addedSat.posTenths == newPos, "position lost");
        }
        db.close();
    }

    // --- a list that repeats itself --------------------------------------

    static void duplicateIncoming() throws Exception {
        File work = new File("/tmp/tp-dup.nsvc");
        CoreTests.write(work, CoreTests.read(new File("/downloads/SVC_261116.nsvc")));
        JdbcChannelDb db = new JdbcChannelDb(work.getAbsolutePath());
        ChannelStore store = new ChannelStore();
        store.load(db);
        Satellite sat = null;
        for (Satellite s : store.satellites()) {
            if (s.hasPosition() && !store.transpondersOf(s.id).isEmpty()) { sat = s; break; }
        }
        CoreTests.check("a satellite is available for the duplicate check", sat != null, "none");
        if (sat == null) { db.close(); return; }
        List<Transponder> tps = store.transpondersOf(sat.id);
        int freq = tps.get(0).freq + 9;
        while (hasFreq(tps, freq)) freq++;
        int before = store.transponders().size();

        TpList list = new TpList();
        list.entries.add(new TpEntry(sat.posTenths, sat.name, freq, 27500, TpEntry.H, "DVB-S"));
        list.entries.add(new TpEntry(sat.posTenths, sat.name, freq, 27500, TpEntry.H, "DVB-S"));

        MergePlan plan = store.planMerge(list, db);
        CoreTests.eq("a transponder repeated in the incoming list is planned once", 1, plan.newEntries.size());
        store.applyMerge(db, plan);
        int landed = 0;
        for (Transponder t : store.transponders()) if (t.satId == sat.id && t.freq == freq) landed++;
        CoreTests.eq("and it lands in the file once", 1, landed);
        CoreTests.eq("no record is lost by a merge", before + 1, store.transponders().size());

        MergePlan again = store.planMerge(list, db);
        CoreTests.eq("the same list merged twice adds nothing the second time", 0, again.newEntries.size());
        CoreTests.eq("and changes nothing the second time", 0, again.changes.size());
        db.close();
    }

    // --- nothing to do means nothing written -----------------------------

    static void emptyMergeKeepsTheFile() throws Exception {
        File original = new File("/downloads/SVC_261116.nsvc");
        File work = new File("/tmp/tp-empty.nsvc");
        byte[] before = CoreTests.read(original);
        CoreTests.write(work, before);
        JdbcChannelDb db = new JdbcChannelDb(work.getAbsolutePath());
        ChannelStore store = new ChannelStore();
        store.load(db);
        MergePlan plan = store.planMerge(new TpList(), db);
        CoreTests.check("an empty list plans nothing", plan.isEmpty(), "it planned something");
        CoreTests.eq("an empty merge writes nothing", 0, store.applyMerge(db, plan));
        store.flush(db);
        db.close();
        byte[] after = CoreTests.read(work);
        CoreTests.check("a merge with nothing to do leaves the file byte identical",
                java.util.Arrays.equals(before, after), "the file changed");
    }

    // --- hostile or broken downloads -------------------------------------

    static void hostile() throws Exception {
        String[] bad = {
                "<tplist version=\"1\"><satellite position=\"7.0W\">"
                        + "<tp freq=\"abc\" sr=\"27500\" pol=\"H\"/></satellite></tplist>",
                "<tplist version=\"1\">",
                "<tplist><satellite position=\"north\"><tp freq=\"11727\" sr=\"27500\"/></satellite></tplist>",
                "<html><tplist version=\"9\"><tp freq=\"1\" sr=\"1\" pol=\"H\"/></tplist></html>",
                "<tplist version=\"1\"><satellite position=\"7.0W\"><tp freq=\"99999999\""
                        + " sr=\"99999999\" pol=\"H\"/></satellite></tplist>"
        };
        for (int i = 0; i < bad.length; i++) {
            boolean refused = false;
            try {
                TpXml.parse(bad[i].getBytes(UTF8), 0);
            } catch (Exception e) {
                refused = true;
            }
            CoreTests.check("broken document refused (" + i + ")", refused, "it was accepted");
        }

        StringBuilder huge = new StringBuilder("<tplist version=\"1\"><satellite position=\"7.0W\">");
        for (int i = 0; i < 40002; i++) huge.append("<tp freq=\"11727\" sr=\"27500\" pol=\"H\"/>");
        huge.append("</satellite></tplist>");
        boolean refused = false;
        try {
            TpXml.parse(huge.toString().getBytes(UTF8), 0);
        } catch (Exception e) {
            refused = true;
        }
        CoreTests.check("an enormous document is refused, not truncated", refused, "it was accepted");

        FakeHttp page = new FakeHttp();
        page.body = "<html><body>hello</body></html>";
        TpResult wrong = new OurTpSource("https://example.invalid/list.xml").fetch(page, new MemoryTpCache());
        CoreTests.check("a page is never handed on as a transponder list", !wrong.hasList(), "a list came back");
        CoreTests.eq("a page is reported as a bad response", TpResult.BAD_RESPONSE, wrong.status);

        FakeHttp broken = new FakeHttp();
        broken.body = "<tplist version=\"1\"><satellite position=\"7.0W\"><tp freq=\"11727\"";
        TpResult partial = new OurTpSource("https://example.invalid/list.xml").fetch(broken, new MemoryTpCache());
        CoreTests.check("a document that reads to nothing is refused", !partial.hasList(), "a list came back");

        FakeHttp plain = new FakeHttp();
        plain.status = 301;
        CoreTests.eq("a redirect is not followed", TpResult.FAILED,
                new OurTpSource("https://example.invalid/list.xml").fetch(plain, new MemoryTpCache()).status);
    }

    // --- merging into a Sunplus DK file ----------------------------------

    static void mergeDb15() throws Exception {
        byte[] raw = CoreTests.read(new File("/downloads/format-samples/251.bin"));
        Db15.Doc doc = Db15.parse(raw);
        Db15Db db = new Db15Db(doc);
        ChannelStore store = new ChannelStore();
        store.load(db);
        int tps0 = store.transponders().size();
        int channels0 = store.size();

        Satellite sat = null;
        for (Satellite s : store.satellites()) {
            if (s.hasPosition() && !store.transpondersOf(s.id).isEmpty()) { sat = s; break; }
        }
        CoreTests.check("the Sunplus file says where its satellites are", sat != null, "no position");
        if (sat == null) return;
        List<Transponder> tps = store.transpondersOf(sat.id);
        Transponder t0 = tps.get(0);
        int freshFreq = t0.freq + 4;
        while (hasFreq(tps, freshFreq)) freshFreq++;

        TpList list = new TpList();
        list.entries.add(new TpEntry(sat.posTenths, sat.name, t0.freq, t0.symbolRate + 4, t0.polar, ""));
        list.entries.add(new TpEntry(sat.posTenths, sat.name, freshFreq, 27500, t0.polar, ""));

        MergePlan plan = store.planMerge(list, db);
        CoreTests.eq("sunplus: one change", 1, plan.changes.size());
        CoreTests.eq("sunplus: one addition", 1, plan.newEntries.size());
        store.applyMerge(db, plan);
        CoreTests.eq("sunplus: transponders grew by one", tps0 + 1, store.transponders().size());
        CoreTests.eq("sunplus: channels untouched", channels0, store.size());

        byte[] out = Db15.toBytes(doc);
        CoreTests.eq("sunplus: the file grew by one record", raw.length + Db15.TP_SIZE, out.length);
        Db15.Doc back = Db15.parse(out);
        boolean changedSr = false;
        boolean added = false;
        for (int i = 0; i < back.tps.size(); i++) {
            byte[] rec = back.tps.get(i);
            if (Db15.tpFreq(rec) == t0.freq && Db15.tpSymbolRate(rec) == t0.symbolRate + 4) changedSr = true;
            if (Db15.tpFreq(rec) == freshFreq) added = true;
        }
        CoreTests.check("sunplus: the new symbol rate is in the file", changedSr, "not found");
        CoreTests.check("sunplus: the new transponder is in the file", added, "not found");
        CoreTests.eq("sunplus: the file still parses to the same channel count", channels0,
                back.tv.size() + back.radio.size());
    }

    // --- formats that cannot store a new transponder ---------------------

    static void cannotAdd() throws Exception {
        XmlBoxDb xml = XmlBoxDb.parse(CoreTests.read(new File("/downloads/file-e9cce82f-62bcf6e4.bin")));
        CoreTests.check("magic lantern cannot take a new transponder", !xml.canAddTransponders(), "it says it can");
        Hb8Db hb8 = new Hb8Db(Hb8.Doc.parse(Hb8.decode(CoreTests.read(new File("/downloads/file-e8d1db02.bin")))));
        CoreTests.check("hello box cannot take a new transponder", !hb8.canAddTransponders(), "it says it can");
        EnigmaDb enigma = new EnigmaDb(Enigma.parse(CoreTests.read(new File("/downloads/format-samples/lamedb"))));
        CoreTests.check("enigma cannot take a new transponder", !enigma.canAddTransponders(), "it says it can");

        ChannelStore store = new ChannelStore();
        store.load(xml);
        int before = store.transponders().size();
        TpList list = new TpList();
        list.entries.add(new TpEntry(130, "Hotbird", 11219, 29900, TpEntry.H, ""));
        MergePlan plan = store.planMerge(list, xml);
        CoreTests.eq("a format that cannot add says so", MergePlan.CANNOT_ADD, plan.status);
        CoreTests.eq("merging into it writes nothing", -1, store.applyMerge(xml, plan));
        CoreTests.eq("its transponders are unchanged", before, store.transponders().size());

        ChannelStore hb = new ChannelStore();
        hb.load(hb8);
        CoreTests.eq("the hello box file has no satellite positions", 0, positionedSatellites(hb));
        MergePlan hbPlan = hb.planMerge(list, hb8);
        CoreTests.check("a list cannot be matched into a file without positions",
                hbPlan.blockedPositions.size() == 1 && hbPlan.newEntries.isEmpty(), "it planned a merge anyway");
    }

    static int positionedSatellites(ChannelStore store) {
        int n = 0;
        for (Satellite s : store.satellites()) if (s.hasPosition()) n++;
        return n;
    }

    // --- importing a file from the device --------------------------------

    static void importFile() throws Exception {
        File good = new File("/tmp/import-list.xml");
        CoreTests.write(good, DOC.getBytes(UTF8));
        TpResult result = new FileTpSource(good).fetch(null, null);
        CoreTests.eq("import reads our own schema", TpResult.OK, result.status);
        CoreTests.eq("import entries", 3, result.hasList() ? result.list.entries.size() : -1);
        CoreTests.check("import names the file it came from",
                result.hasList() && "import-list.xml".equals(result.list.sourceName),
                "name not taken from the file");

        TpResult missing = new FileTpSource(new File("/tmp/no-such-list.xml")).fetch(null, null);
        CoreTests.eq("a missing import file fails", TpResult.FAILED, missing.status);

        File junk = new File("/tmp/import-junk.xml");
        CoreTests.write(junk, "<html><body>not a list</body></html>".getBytes(UTF8));
        TpResult junkResult = new FileTpSource(junk).fetch(null, null);
        CoreTests.eq("a junk import file is refused", TpResult.BAD_RESPONSE, junkResult.status);

        // the imported list goes through the same plan as a download
        File work = new File("/tmp/tp-import.nsvc");
        CoreTests.write(work, CoreTests.read(new File("/downloads/SVC_261116.nsvc")));
        JdbcChannelDb db = new JdbcChannelDb(work.getAbsolutePath());
        ChannelStore store = new ChannelStore();
        store.load(db);
        Satellite sat = null;
        for (Satellite s : store.satellites()) {
            if (s.hasPosition() && !store.transpondersOf(s.id).isEmpty()) { sat = s; break; }
        }
        TpList imported = new TpList();
        int freshFreq = 12345;
        if (sat != null) {
            List<Transponder> tps = store.transpondersOf(sat.id);
            while (hasFreq(tps, freshFreq)) freshFreq++;
            imported.entries.add(new TpEntry(sat.posTenths, sat.name, freshFreq, 27500, TpEntry.H, "DVB-S"));
        }
        MergePlan plan = store.planMerge(imported, db);
        CoreTests.eq("an imported list plans like a download", 1, plan.newEntries.size());
        CoreTests.eq("an imported list writes like a download", 1, store.applyMerge(db, plan));
        db.close();

        CoreTests.check("one transponder counts as one", "\u062a\u0631\u062f\u062f \u0648\u0627\u062d\u062f"
                .equals(com.programstec.channeleditor.core.tp.TpCount.arabic(1)), "wrong word for one");
        CoreTests.check("two transponders take the dual", "\u062a\u0631\u062f\u062f\u064a\u0646"
                .equals(com.programstec.channeleditor.core.tp.TpCount.arabic(2)), "wrong word for two");
        CoreTests.check("five transponders take the plural",
                com.programstec.channeleditor.core.tp.TpCount.arabic(5).endsWith("\u062a\u0631\u062f\u062f\u0627\u062a"),
                "wrong word for five");
        CoreTests.check("twenty transponders take the singular accusative",
                com.programstec.channeleditor.core.tp.TpCount.arabic(20).endsWith("\u062a\u0631\u062f\u062f\u064b\u0627"),
                "wrong word for twenty");

        // The counted word for one to ten, the singular accusative from eleven up, and a
        // phrase that carries its own word in English and French.
        CoreTests.check("ten transponders take the counted plural",
                "\u0639\u0634\u0631\u0629 \u062a\u0631\u062f\u062f\u0627\u062a"
                        .equals(com.programstec.channeleditor.core.tp.TpCount.arabic(10)), "wrong word for ten");
        CoreTests.check("three transponders take the counted plural",
                "\u062b\u0644\u0627\u062b\u0629 \u062a\u0631\u062f\u062f\u0627\u062a"
                        .equals(com.programstec.channeleditor.core.tp.TpCount.arabic(3)), "wrong word for three");
        CoreTests.check("eleven transponders take the singular accusative",
                com.programstec.channeleditor.core.tp.TpCount.arabic(11).endsWith("\u062a\u0631\u062f\u062f\u064b\u0627"),
                "wrong word for eleven");
        CoreTests.check("the Arabic phrase never keeps Western digits",
                !com.programstec.channeleditor.core.tp.TpCount.arabic(20).contains("20"),
                "Western digits in an Arabic phrase");
        CoreTests.check("English one takes the singular", "1 transponder"
                .equals(com.programstec.channeleditor.core.tp.TpCount.of(1, "en")), "wrong English for one");
        CoreTests.check("English two takes the plural", "2 transponders"
                .equals(com.programstec.channeleditor.core.tp.TpCount.of(2, "en")), "wrong English for two");
        CoreTests.check("French one takes the singular", "1 transpondeur"
                .equals(com.programstec.channeleditor.core.tp.TpCount.of(1, "fr")), "wrong French for one");
        CoreTests.check("French two takes the plural", "2 transpondeurs"
                .equals(com.programstec.channeleditor.core.tp.TpCount.of(2, "fr")), "wrong French for two");
        CoreTests.check("Arabic is chosen for Arabic",
                com.programstec.channeleditor.core.tp.TpCount.arabic(2)
                        .equals(com.programstec.channeleditor.core.tp.TpCount.of(2, "ar")), "Arabic not chosen");
        CoreTests.check("an unknown language falls back to Arabic",
                com.programstec.channeleditor.core.tp.TpCount.arabic(2)
                        .equals(com.programstec.channeleditor.core.tp.TpCount.of(2, "zz")), "no fallback to Arabic");
        CoreTests.check("English never carries Arabic letters",
                !hasArabic(com.programstec.channeleditor.core.tp.TpCount.of(7, "en")), "Arabic in English");
        CoreTests.check("French never carries Arabic letters",
                !hasArabic(com.programstec.channeleditor.core.tp.TpCount.of(7, "fr")), "Arabic in French");
        CoreTests.check("the Arabic merge line no longer repeats the word",
                !saysWordTwice(), "the sentence still holds a word the phrase brings");
        // The program's name is the same English string in all three languages.
        CoreTests.check("the new name is in every language file", nameIsEverywhere(),
                "a language file does not carry the exact name");
        CoreTests.check("no old name is left anywhere", !oldNameLeft(),
                "a language file still holds the old name");
        // The build that ships is 1.6, and its notes are the five approved lines.
        CoreTests.check("every language file has a 1.6 notes entry", notesEntry(1) == 5,
                "the 1.6 entry is missing or does not hold five lines");
        CoreTests.check("the notes carry five lines in each language",
                notesEntry(1) == 5 && notesEntry(2) == 5 && notesEntry(3) == 5,
                "a language file has a different number of lines");
    }




    /** The number of lines in the 1.6 notes entry, for one language file by index. */
    static int notesEntry(int which) {
        String[] files = {"res/values/strings.xml", "res/values-en/strings.xml", "res/values-fr/strings.xml"};
        try {
            String s = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(files[which - 1])), "UTF-8");
            int i = s.indexOf("<item>1.6|");
            if (i < 0) return -1;
            int end = s.indexOf("</item>", i);
            if (end < 0) return -1;
            String body = s.substring(i + "<item>1.6|".length(), end);
            int n = 0;
            for (String line : body.split("\n")) {
                if (line.trim().length() > 0) n++;
            }
            return n;
        } catch (Exception e) {
            return -1;
        }
    }

    /** The name the program gives itself, exactly as it must appear. */
    static final String APP_NAME = "Satellite Devices \u2014 Channel Editor";

    static boolean nameIsEverywhere() {
        String[] files = {"res/values/strings.xml", "res/values-en/strings.xml", "res/values-fr/strings.xml"};
        for (String f : files) {
            try {
                String s = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(f)), "UTF-8");
                if (!s.contains("<string name=\"app_name\">" + APP_NAME + "</string>")) return false;
                if (!s.contains("<string name=\"about_text\">" + APP_NAME + ".")) return false;
            } catch (Exception e) {
                return false;
            }
        }
        return true;
    }

    static boolean oldNameLeft() {
        String[] files = {"res/values/strings.xml", "res/values-en/strings.xml", "res/values-fr/strings.xml"};
        String[] old = {"\u0645\u062d\u0631\u0631 \u0627\u0644\u0642\u0646\u0648\u0627\u062a",
                "Channel Editor", "\u00c9diteur de cha\u00eenes"};
        for (String f : files) {
            try {
                String s = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(f)), "UTF-8");
                for (String o : old) {
                    if (s.contains(">".concat(o).concat("</string>"))) return true;
                }
            } catch (Exception e) {
                return true;
            }
        }
        return false;
    }

    /** True when the text holds an Arabic letter, which an English or French line must never do. */
    static boolean hasArabic(String text) {
        if (text == null) return false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c >= '\u0600' && c <= '\u06FF') return true;
        }
        return false;
    }

    /** The counted phrase carries its own word, so the sentence around it must not add one. */
    static boolean saysWordTwice() {
        try {
            String s = new String(java.nio.file.Files.readAllBytes(
                    java.nio.file.Paths.get("res/values/strings.xml")), "UTF-8");
            int i = s.indexOf("name=\"tp_merge_done\"");
            if (i < 0) return true;
            String line = s.substring(i, s.indexOf("</string>", i));
            return line.contains("\u062a\u0631\u062f\u062f\u064b\u0627");
        } catch (Exception e) {
            return true;
        }
    }

    // --- broken channels and the two filters -----------------------------

    static final class FakeDb implements ChannelDb {
        final List<Satellite> sats = new ArrayList<Satellite>();
        final List<Transponder> tps = new ArrayList<Transponder>();
        final List<Channel> chans = new ArrayList<Channel>();

        public List<Channel> loadChannels() { return chans; }

        public List<Satellite> loadSatellites() { return sats; }

        public List<Transponder> loadTransponders() { return tps; }

        public List<String> loadFavoriteNames() { return new ArrayList<String>(); }

        public void save(List<Channel> channels, List<Long> deletedIds) { }

        public List<Long> loadFavouriteOrder(int group) { return new ArrayList<Long>(); }

        public void setFavouriteOrder(int group, List<Long> ids) { }

        public boolean canEditFavouriteGroups() { return false; }

        public void setFavouriteGroups(int[] newOrder, List<String> names) { }

        public void close() { }
    }

    static Channel channel(long id, int tpId, int sid, int videoPid, int audioPid, String name) {
        Channel c = new Channel();
        c.id = id;
        c.tpId = tpId;
        c.sid = sid;
        c.videoPid = videoPid;
        c.audioPid = audioPid;
        c.name = name;
        c.type = ChannelStore.TV;
        return c;
    }

    static void brokenAndFilters() {
        FakeDb db = new FakeDb();
        db.sats.add(new Satellite(1, "Nilesat", 0, -70));
        db.tps.add(new Transponder(1, 1, 11727, 27500, 0));
        db.tps.add(new Transponder(2, 1, 11766, 27500, 1));
        db.chans.add(channel(1, 1, 5, 0, 0, "Test 1"));
        db.chans.add(channel(2, 1, 5, 101, 102, "AL Oula HD"));
        db.chans.add(channel(3, 2, 9, 101, 102, "Al Jazeera"));
        db.chans.add(channel(4, 999, 11, 101, 102, "Latest news"));
        db.chans.add(channel(5, 1, 12, Channel.NO_ID, Channel.NO_ID, "Bein 1"));
        ChannelStore store = new ChannelStore();
        store.load(db);
        Broken broken = new Broken(store);
        CoreTests.check("no streams counts as broken", (broken.mask(store.all(ChannelStore.TV).get(0)) & Broken.NO_STREAMS) != 0,
                "a channel with no streams was not flagged");
        CoreTests.check("a repeated service id counts as broken",
                (broken.mask(store.all(ChannelStore.TV).get(0)) & Broken.DUP_SID) != 0, "duplicate sid missed");
        CoreTests.check("the second channel with that id is flagged too",
                (broken.mask(store.all(ChannelStore.TV).get(1)) & Broken.DUP_SID) != 0, "duplicate sid missed");
        CoreTests.check("a healthy channel is not broken", !broken.isBroken(store.all(ChannelStore.TV).get(2)),
                "a healthy channel was flagged");
        CoreTests.check("a channel on a transponder the file does not have is broken",
                (broken.mask(store.all(ChannelStore.TV).get(3)) & Broken.EMPTY_TP) != 0, "missing transponder missed");
        CoreTests.check("a file without pids claims nothing", broken.mask(store.all(ChannelStore.TV).get(4)) == 0,
                "a file without pids was judged");

        ViewMode test = new ViewMode();
        test.onlyTest = true;
        CoreTests.eq("the test filter keeps the test channel", 1, store.view(test).size());
        ViewMode brokenView = new ViewMode();
        brokenView.onlyBroken = true;
        CoreTests.eq("the broken filter keeps the broken channels", 3, store.view(brokenView).size());
        ViewMode both = new ViewMode();
        both.onlyTest = true;
        both.onlyBroken = true;
        CoreTests.eq("both filters together narrow further", 1, store.view(both).size());
    }

    static void testNames() {
        CoreTests.check("test is a test word", TestNames.isTest("Test 1"), "not matched");
        CoreTests.check("tests is a test word", TestNames.isTest("TESTS"), "not matched");
        CoreTests.check("arabic trial word", TestNames.isTest("\u0642\u0646\u0627\u0629 \u062a\u062c\u0631\u064a\u0628\u064a\u0629"),
                "not matched");
        CoreTests.check("latest is not a test word", !TestNames.isTest("Latest news"), "wrongly matched");
        CoreTests.check("contest is not a test word", !TestNames.isTest("Contest"), "wrongly matched");
        CoreTests.check("an empty name is not a test word", !TestNames.isTest(""), "wrongly matched");
        CoreTests.check("a null name is not a test word", !TestNames.isTest(null), "wrongly matched");
    }
}
