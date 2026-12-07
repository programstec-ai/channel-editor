package com.programstec.channeleditor.test;

import com.programstec.channeleditor.core.NameSearch;

/** Searching channels by name, where Arabic writes the same name in more than one way. */
public class NameSearchTests {

    static void check(String what, boolean ok, String detail) {
        if (ok) { CoreTests.pass++; System.out.println("PASS  " + what); }
        else { CoreTests.fail++; System.out.println("FAIL  " + what + "  -> " + detail); }
    }

    public static void run() {
        check("empty query keeps every channel", NameSearch.matches("قناة", ""), "empty query refused");
        check("null query keeps every channel", NameSearch.matches("قناة", null), "null query refused");
        check("plain name found", NameSearch.matches("الجزيرة", "الجزير"), "not found");
        check("query longer than the name", !NameSearch.matches("الجزيرة", "الجزيرة الرياضية"), "matched too much");
        check("case is ignored", NameSearch.matches("MBC 2", "mbc"), "case mattered");
        check("latin substring found", NameSearch.matches("AL Oula HD", "oula"), "not found");
        check("hamza alef matches bare alef", NameSearch.matches("أبو ظبي", "ابو"), "hamza blocked the match");
        check("bare alef matches hamza alef", NameSearch.matches("ابو ظبي", "أبو"), "hamza blocked the match");
        check("harakat are ignored", NameSearch.matches("قُرآن", "قرآن"), "haraka blocked the match");
        check("tatweel is ignored", NameSearch.matches("قنــاة", "قناة"), "tatweel blocked the match");
        check("taa marbuta matches haa", NameSearch.matches("قناة", "قناه"), "taa marbuta blocked the match");
        check("alef maqsura matches yaa", NameSearch.matches("مصطفى", "مصطفي"), "alef maqsura blocked the match");
        check("fold keeps the length of a plain name", NameSearch.fold("MBC 2").length() == 5, "fold changed a plain name");
        check("fold drops tatweel only", NameSearch.fold("اــا").length() == 2, "fold kept tatweel");
        check("nothing matches a missing name", !NameSearch.matches("قناة", "ناشيونال"), "matched wrongly");
    }
}
