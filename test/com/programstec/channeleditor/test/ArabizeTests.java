package com.programstec.channeleditor.test;

import com.programstec.channeleditor.core.ArabicDict;
import com.programstec.channeleditor.core.Arabize;
import com.programstec.channeleditor.core.Channel;
import com.programstec.channeleditor.core.DvbText;
import com.programstec.channeleditor.core.Translit;

import java.util.ArrayList;
import java.util.List;

/** Checks for the Arabize feature and the receiver's 32-byte name field. */
public final class ArabizeTests {

    private static Channel channel(String name) {
        Channel c = new Channel();
        c.name = name;
        c.rawName = DvbText.encode(name);
        return c;
    }

    private static String dictText() {
        return "# latin|arabic|short\n"
             + "MBC 2|إم بي سي ٢|\n"
             + "Al Jazeera|الجزيرة|\n"
             + "A very long channel name that will not fit at all|قناة طويلة جدا لا تتسع لها خانة الاسم|قناة طويلة\n";
    }

    public static void run() {
        ArabicDict dict = ArabicDict.parse(dictText());

        CoreTests.check("dictionary loads its entries", dict.size() == 3, "size " + dict.size());
        CoreTests.check("dictionary ignores case and spacing",
                dict.lookup("mbc-2") != null && dict.lookup("MBC2") != null,
                "lookup is not folding case and punctuation");

        CoreTests.check("initialism is spelled out", "إم بي سي ٢".equals(Translit.toArabic("MBC 2")),
                "got " + Translit.toArabic("MBC 2"));
        CoreTests.check("digits become arabic-indic", "١٢٣".equals(Translit.toArabic("123")),
                "got " + Translit.toArabic("123"));
        CoreTests.check("quality suffix stays latin", Translit.toArabic("MBC 2 HD").endsWith("HD"),
                "got " + Translit.toArabic("MBC 2 HD"));
        CoreTests.check("empty name gives empty result", "".equals(Translit.toArabic("")),
                "got " + Translit.toArabic(""));

        Channel a = channel("MBC 2");
        Arabize.Proposal pa = Arabize.one(a, dict);
        CoreTests.check("dictionary wins over the rules", pa.source == Arabize.Source.DICTIONARY,
                "source " + pa.source);
        CoreTests.check("dictionary result is the arabic name", "إم بي سي ٢".equals(pa.arabic),
                "got " + pa.arabic);
        CoreTests.check("dictionary result fits the field", pa.bytes <= DvbText.MAX_NAME_BYTES,
                "bytes " + pa.bytes);

        Channel b = channel("Some Unknown Channel 7");
        Arabize.Proposal pb = Arabize.one(b, dict);
        CoreTests.check("unknown name falls to the rules", pb.source == Arabize.Source.RULES,
                "source " + pb.source);
        CoreTests.check("rule result is arabic", Arabize.hasArabic(pb.arabic), "got " + pb.arabic);
        CoreTests.check("rule result fits the field", pb.bytes <= DvbText.MAX_NAME_BYTES,
                "bytes " + pb.bytes);

        Channel c = channel("قناة عربية");
        Arabize.Proposal pc = Arabize.one(c, dict);
        CoreTests.check("a name already in arabic is left alone",
                pc.source == Arabize.Source.ALREADY_ARABIC && "قناة عربية".equals(pc.arabic),
                "source " + pc.source);

        Channel d = channel("A very long channel name that will not fit at all");
        Arabize.Proposal pd = Arabize.one(d, dict);
        CoreTests.check("a long name is shortened to fit", pd.bytes <= DvbText.MAX_NAME_BYTES,
                "bytes " + pd.bytes);
        CoreTests.check("the short form is used when there is one", pd.shortened,
                "not marked shortened");
        CoreTests.check("shortening is announced", pd.shortened && pd.arabic.length() > 0,
                "nothing left after shortening");

        Channel e = channel("HD extra long latin name that cannot fit into the field at all");
        Arabize.Proposal pe = Arabize.one(e, dict);
        CoreTests.check("a rule result is shortened too", pe.bytes <= DvbText.MAX_NAME_BYTES,
                "bytes " + pe.bytes);

        List<Arabize.Proposal> props = new ArrayList<Arabize.Proposal>();
        props.add(pa);
        props.add(pc);
        int applied = Arabize.apply(props);
        CoreTests.check("only changed names are written", applied == 1, "applied " + applied);
        CoreTests.check("the written name carries the utf-8 marker",
                a.rawName[0] == DvbText.PREFIX_UTF8, "marker " + (a.rawName[0] & 0xff));
        CoreTests.check("the written name reads back", "إم بي سي ٢".equals(DvbText.decode(a.rawName)),
                "got " + DvbText.decode(a.rawName));
        CoreTests.check("a rename is marked as renamed", a.renamed == 1 && a.dirtyName,
                "flags not set");

        CoreTests.check("a latin name gets the latin marker",
                DvbText.encode("MBC").length > 0 && DvbText.encode("MBC")[0] == DvbText.PREFIX_LATIN,
                "marker " + (DvbText.encode("MBC")[0] & 0xff));
        CoreTests.check("an arabic name gets the utf-8 marker",
                DvbText.encode("قناة")[0] == DvbText.PREFIX_UTF8, "wrong marker");

        String s32 = "";
        while (DvbText.byteLength(s32) - 1 < DvbText.MAX_NAME_BYTES) s32 += "a";
        CoreTests.check("a name at the 32-byte limit fits", DvbText.fits(s32), "bytes " + s32.length());
        CoreTests.check("one character more does not fit", !DvbText.fits(s32 + "a"),
                "bytes " + (s32.length() + 1));
        CoreTests.check("fitting cuts to the limit", DvbText.fits(DvbText.fit(s32 + "aaa")),
                "bytes " + DvbText.byteLength(DvbText.fit(s32 + "aaa")));
        CoreTests.check("fitting keeps whole words", !DvbText.fit("one two three four five six seven eight")
                .endsWith(" "), "trailing space left");

        String ar = "قناة تجريبية للاختبار";
        CoreTests.check("arabic round trips through the field",
                ar.equals(DvbText.decode(DvbText.encode(ar))), "got " + DvbText.decode(DvbText.encode(ar)));
        CoreTests.check("arabic costs two bytes a letter",
                DvbText.byteLength("قناة") == 1 + 8, "bytes " + DvbText.byteLength("قناة"));
        CoreTests.check("dated name keeps the base and the extension",
                "sabri_2026-12-03.nsvc".equals(com.programstec.channeleditor.core.SaveName.dated("sabri.nsvc", "2026-12-03")),
                "got " + com.programstec.channeleditor.core.SaveName.dated("sabri.nsvc", "2026-12-03"));
        CoreTests.check("dated name keeps .ngz exactly",
                "SYS_2026-12-03.ngz".equals(com.programstec.channeleditor.core.SaveName.dated("SYS.ngz", "2026-12-03")),
                "got " + com.programstec.channeleditor.core.SaveName.dated("SYS.ngz", "2026-12-03"));
        CoreTests.check("a taken name gets a counter",
                "sabri_2026-12-03_2.nsvc".equals(com.programstec.channeleditor.core.SaveName.dated("sabri.nsvc", "2026-12-03", 2)),
                "got " + com.programstec.channeleditor.core.SaveName.dated("sabri.nsvc", "2026-12-03", 2));
        CoreTests.check("the date is latin digits",
                com.programstec.channeleditor.core.SaveName.today().matches("\\d{4}-\\d{2}-\\d{2}"),
                "got " + com.programstec.channeleditor.core.SaveName.today());
        CoreTests.check("an arabic name over 16 letters does not fit", !DvbText.fits("قناة تجريبية طويلة جدا"),
                "bytes " + DvbText.byteLength("قناة تجريبية طويلة جدا"));
    }

    private ArabizeTests() {}
}
