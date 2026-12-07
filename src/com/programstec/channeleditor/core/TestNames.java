package com.programstec.channeleditor.core;

import java.util.Locale;

/**
 * The words that make a channel a test channel. This list is the one place to
 * change when the owner settles the words he wants; nothing else in the editor
 * depends on which words are in it.
 */
public final class TestNames {
    /** Words matched whole against a channel name, in Latin and Arabic. */
    public static final String[] WORDS = {
            "test", "tests", "testing", "tst", "demo", "promo", "preview", "trial",
            "sample", "dummy", "temp", "tmp",
            "\u062a\u062c\u0631\u064a\u0628", "\u062a\u062c\u0631\u064a\u0628\u064a",
            "\u062a\u062c\u0631\u064a\u0628\u064a\u0629", "\u0627\u062e\u062a\u0628\u0627\u0631",
            "\u0645\u0624\u0642\u062a"
    };

    private TestNames() {}

    public static boolean isTest(String name) {
        if (name == null) return false;
        String lower = name.toLowerCase(Locale.US).trim();
        if (lower.length() == 0) return false;
        String[] parts = lower.split("[^\\p{L}\\p{N}]+");
        for (String part : parts) {
            if (part.length() == 0) continue;
            for (String w : WORDS) {
                if (part.equals(w)) return true;
            }
        }
        return false;
    }
}
