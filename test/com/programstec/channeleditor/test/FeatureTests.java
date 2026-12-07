package com.programstec.channeleditor.test;

import com.programstec.channeleditor.core.ArabicDict;
import com.programstec.channeleditor.core.Arabize;
import com.programstec.channeleditor.core.Channel;
import com.programstec.channeleditor.core.ChannelStore;
import com.programstec.channeleditor.core.Db15;
import com.programstec.channeleditor.core.Db15Db;
import com.programstec.channeleditor.core.Enigma;
import com.programstec.channeleditor.core.EnigmaDb;
import com.programstec.channeleditor.core.NameField;
import com.programstec.channeleditor.core.SatPos;
import com.programstec.channeleditor.core.Satellite;

import java.io.File;
import java.util.List;

/** The 2.1 additions: a name limit per file, and the position of a satellite in words. */
public class FeatureTests {

    public static void run() throws Exception {
        fields();
        positions();
        arabizePerField();
        renamePerField();
        satelliteOfChannel();
    }

    private static void fields() {
        NameField icon = NameField.icon();
        check("icon field takes 32 text bytes", icon.maxBytes == 32, "got " + icon.maxBytes);
        check("icon field is the one with a marker byte", icon.marker, "no marker");
        check("sixteen arabic letters fit the icon field", icon.fits("قناة عربية كبيرة"), "refused");
        String long20 = "قناة عربية كبيرة جدا";
        check("twenty arabic letters do not fit the icon field", !icon.fits(long20),
                "bytes " + icon.bytes(long20));
        check("icon fit brings it under 32 bytes", icon.bytes(icon.fit(long20)) <= 32,
                "got " + icon.bytes(icon.fit(long20)));

        NameField sunplus = NameField.sunplus();
        check("sunplus field takes 42 bytes", sunplus.maxBytes == 42, "got " + sunplus.maxBytes);
        check("sunplus keeps an arabic letter in one byte", sunplus.bytes("قناة") == 4,
                "got " + sunplus.bytes("قناة"));
        check("twenty arabic letters fit the sunplus field", sunplus.fits(long20), "refused");
        check("forty arabic letters fit the sunplus field",
                sunplus.fits("قناة عربية كبيرة جدا وطويلة الاسم هنا"), "refused");

        NameField enigma = NameField.enigma();
        check("enigma keeps forty arabic letters", enigma.fits("قناة عربية كبيرة جدا وطويلة الاسم هنا"),
                "refused");
        check("hello box keeps thirty arabic letters",
                NameField.helloBox().fits("قناة عربية كبيرة جدا وطويلة الاسم"), "refused");
        check("text files keep sixty arabic letters",
                NameField.text().fits("قناة عربية كبيرة جدا وطويلة الاسم هنا وهناك وفي كل مكان"),
                "refused");
        check("only the icon field carries a raw name", icon.raw("قناة") != null
                && sunplus.raw("قناة") == null, "raw name rule wrong");
    }

    private static void positions() {
        check("seven degrees west", "سبع درجات غرب".equals(SatPos.arabic(-70)),
                "got " + SatPos.arabic(-70));
        check("thirteen degrees east", "ثلاث عشرة درجة شرق".equals(SatPos.arabic(130)),
                "got " + SatPos.arabic(130));
        check("nineteen point two east",
                "تسع عشرة درجة واثنان من عشرة شرق".equals(SatPos.arabic(192)),
                "got " + SatPos.arabic(192));
        check("zero point eight east",
                "ثماني أعشار درجة شرق".equals(SatPos.arabic(8)),
                "got " + SatPos.arabic(8));
        check("a position over 180 turns into the west side",
                "سبع درجات غرب".equals(SatPos.arabic(3530)), "got " + SatPos.arabic(3530));
        check("no position says nothing",
                "".equals(SatPos.arabic(Satellite.NO_POSITION)), "got " + SatPos.arabic(Satellite.NO_POSITION));
        check("one degree is said in the singular", "درجة واحدة غرب".equals(SatPos.arabic(-10)),
                "got " + SatPos.arabic(-10));
        check("two degrees are said in the dual", "درجتان شرق".equals(SatPos.arabic(20)),
                "got " + SatPos.arabic(20));
        check("twenty degrees use the singular", "عشرون درجة شرق".equals(SatPos.arabic(200)),
                "got " + SatPos.arabic(200));
        check("numbers in words", "سبع وعشرون".equals(SatPos.words(27)), "got " + SatPos.words(27));
        check("english position", "7.0° W".equals(SatPos.numeric(-70, "E", "W")),
                "got " + SatPos.numeric(-70, "E", "W"));
    }

    private static void arabizePerField() {
        ArabicDict dict = ArabicDict.parse(
                "A very long channel name that will not fit at all|قناة طويلة جدا لا تتسع لها خانة الاسم|قناة طويلة\n"
                + "Al Jazeera|الجزيرة|\n");
        Channel c = new Channel();
        c.id = 1;
        c.name = "A very long channel name that will not fit at all";
        c.type = ChannelStore.TV;

        Arabize.Proposal icon = Arabize.one(c, dict, NameField.icon());
        check("the icon field shortens that name", icon.shortened, "not shortened");
        check("the icon proposal fits 32 bytes", icon.bytes <= 32, "bytes " + icon.bytes);

        Arabize.Proposal sunplus = Arabize.one(c, dict, NameField.sunplus());
        check("the sunplus field keeps the full arabic name", !sunplus.shortened,
                "shortened to " + sunplus.arabic);
        check("the sunplus proposal is the full name",
                "قناة طويلة جدا لا تتسع لها خانة الاسم".equals(sunplus.arabic), "got " + sunplus.arabic);

        Channel d = new Channel();
        d.id = 2;
        d.name = "Al Jazeera";
        d.type = ChannelStore.TV;
        List<Arabize.Proposal> props = Arabize.run(java.util.Arrays.asList(d), dict, NameField.sunplus());
        Arabize.apply(props, NameField.sunplus());
        check("applying to a sunplus file writes the name",
                "الجزيرة".equals(d.name), "got " + d.name);
        check("applying to a sunplus file leaves no raw name", d.rawName == null,
                "raw name written");
        check("applying to a sunplus file does not set the icon renamed flag", d.renamed == 0,
                "renamed " + d.renamed);
        check("applying marks the name dirty", d.dirtyName, "not dirty");

        Channel e = new Channel();
        e.id = 3;
        e.name = "Al Jazeera";
        e.type = ChannelStore.TV;
        Arabize.apply(Arabize.run(java.util.Arrays.asList(e), dict, NameField.icon()), NameField.icon());
        check("applying to an icon file writes the marker byte",
                e.rawName != null && e.rawName[0] == 0x15, "no marker");
        check("applying to an icon file sets the renamed flag", e.renamed == 1, "renamed " + e.renamed);
    }

    private static void renamePerField() {
        String twenty = "قناة عربية كبيرة جدا";
        ChannelStore iconStore = new ChannelStore();
        Channel c = new Channel();
        c.id = 1;
        c.type = ChannelStore.TV;
        c.name = "old";
        check("icon store refuses a twenty letter name", !iconStore.rename(c, twenty), "accepted");

        ChannelStore sunplusStore = new ChannelStore();
        sunplusStore.nameField = NameField.sunplus();
        Channel d = new Channel();
        d.id = 1;
        d.type = ChannelStore.TV;
        d.name = "old";
        check("sunplus store accepts a twenty letter name", sunplusStore.rename(d, twenty), "refused");
        check("the sunplus rename keeps the name", twenty.equals(d.name), "got " + d.name);
    }

    private static void satelliteOfChannel() throws Exception {
        File db15 = new File("/downloads/format-samples/251.bin");
        if (db15.exists()) {
            Db15.Doc doc = Db15.parse(CoreTests.read(db15));
            Db15Db db = new Db15Db(doc);
            List<Channel> chans = db.loadChannels();
            int withSat = 0;
            for (Channel c : chans) if (c.satId >= 0) withSat++;
            check("db15 channels carry their satellite", withSat > 0 && withSat == chans.size(),
                    withSat + " of " + chans.size());
            check("db15 satellites are the ones in the file", db.loadSatellites().size() > 0,
                    "no satellites");
        }

        File lamedb = new File("/downloads/format-samples/lamedb");
        if (lamedb.exists()) {
            Enigma.Doc doc = Enigma.parse(CoreTests.read(lamedb));
            EnigmaDb db = new EnigmaDb(doc);
            List<Channel> chans = db.loadChannels();
            int withSat = 0;
            for (Channel c : chans) if (c.satId >= 0) withSat++;
            check("enigma channels carry their satellite", withSat == chans.size(),
                    withSat + " of " + chans.size());
            check("enigma satellites come from the positions", db.loadSatellites().size() > 1,
                    "got " + db.loadSatellites().size());
        }
    }

    private static void check(String what, boolean ok, String detail) {
        CoreTests.check(what, ok, detail);
    }
}
