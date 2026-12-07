package com.programstec.channeleditor.core;

/** Latin to Arabic by rule, for channel names the dictionary does not know. */
public final class Translit {

    /** Letter names, used when a token is a short capitalised group such as MBC. */
    private static final String[][] LETTER_NAMES = {
        {"A", "إيه"}, {"B", "بي"}, {"C", "سي"}, {"D", "دي"}, {"E", "إي"}, {"F", "إف"},
        {"G", "جي"}, {"H", "إتش"}, {"I", "آي"}, {"J", "جيه"}, {"K", "كيه"}, {"L", "إل"},
        {"M", "إم"}, {"N", "إن"}, {"O", "أو"}, {"P", "بي"}, {"Q", "كيو"}, {"R", "آر"},
        {"S", "إس"}, {"T", "تي"}, {"U", "يو"}, {"V", "في"}, {"W", "دبليو"}, {"X", "إكس"},
        {"Y", "واي"}, {"Z", "زد"}
    };

    /** Two letters that make one Arabic letter. */
    private static final String[][] DIGRAPHS = {
        {"kh", "خ"}, {"sh", "ش"}, {"th", "ث"}, {"ch", "تش"}, {"ph", "ف"}, {"gh", "غ"},
        {"ee", "ي"}, {"oo", "و"}, {"ou", "و"}, {"ea", "ي"}, {"ai", "اي"}
    };

    /** Suffixes that stay in Latin because that is how a receiver shows them. */
    private static final String[] KEEP_LATIN = {"HD", "FHD", "UHD", "4K", "SD", "MAX"};

    private Translit() {}

    /** The Arabic form of a Latin name, by rule. Never returns null. */
    public static String toArabic(String latin) {
        if (latin == null) return "";
        String s = latin.trim();
        if (s.length() == 0) return "";
        StringBuilder out = new StringBuilder();
        for (String token : s.split("\\s+")) {
            if (out.length() > 0) out.append(' ');
            out.append(tokenToArabic(token));
        }
        return out.toString().trim();
    }

    /**
     * Diacritics the bare rules cannot read. Turkish letters become the digraphs and
     * base letters they sound like (ç→ch, ş→sh, ğ→gh, ı→i, İ→I, ö→o, ü→u); the other
     * accented letters of European channel names fold to their base letter. Done before
     * lowercasing, because «İ» does not lower to «i» on its own.
     */
    private static String fold(String s) {
        StringBuilder sb = null;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            String r = null;
            switch (c) {
                case '\u00E7': case '\u00C7': r = "ch"; break;
                case '\u015F': case '\u015E': r = "sh"; break;
                case '\u011F': case '\u011E': r = "gh"; break;
                case '\u0131': r = "i"; break;
                case '\u0130': r = "I"; break;
                case '\u00F6': case '\u00D6': r = "o"; break;
                case '\u00FC': case '\u00DC': r = "u"; break;
                default:
                    String f = ACCENT_FOLD.length() > c ? ACCENT_FOLD.charAt(c) == 0 ? null : String.valueOf(ACCENT_FOLD.charAt(c)) : null;
                    r = f;
            }
            if (r != null) {
                if (sb == null) { sb = new StringBuilder(s.length() + 4); sb.append(s, 0, i); }
                sb.append(r);
            } else if (sb != null) {
                sb.append(c);
            }
        }
        return sb == null ? s : sb.toString();
    }

    /** Base letters for the accented Latin range, index = code point; 0 = keep as is. */
    private static final String ACCENT_FOLD = buildAccentFold();

    private static String buildAccentFold() {
        char[] f = new char[0x180];
        String cls = "AAAAAAECEEEEIIII";
        for (int i = 0; i < 16; i++) f[0xC0 + i] = cls.charAt(i); // À-Ï
        f[0xD1] = 'N'; // Ñ
        String ol = "OOOOO";
        for (int i = 0; i < 5; i++) f[0xD2 + i] = ol.charAt(i); // Ò-Ö handled above
        f[0xD8] = 'O'; // Ø
        String ul = "UUUU";
        for (int i = 0; i < 4; i++) f[0xD9 + i] = ul.charAt(i); // Ù-Ü handled above
        String als = "aaaaaa";
        for (int i = 0; i < 6; i++) f[0xE0 + i] = als.charAt(i); // à-å
        String el = "eeee";
        for (int i = 0; i < 4; i++) f[0xE8 + i] = el.charAt(i); // è-ë
        String il = "iiii";
        for (int i = 0; i < 4; i++) f[0xEC + i] = il.charAt(i); // ì-ï
        f[0xF1] = 'n'; // ñ
        String ol2 = "oooo";
        for (int i = 0; i < 4; i++) f[0xF2 + i] = ol2.charAt(i); // ò-õ
        f[0xF8] = 'o'; // ø
        String ul2 = "uuu";
        for (int i = 0; i < 3; i++) f[0xF9 + i] = ul2.charAt(i); // ù-û
        f[0xFF] = 'y'; // ÿ
        String am = "aA";
        f[0x103] = 'a'; f[0x102] = 'A'; f[0x105] = 'a'; f[0x104] = 'A';
        f[0x107] = 'c'; f[0x106] = 'C'; f[0x10D] = 'c'; f[0x10C] = 'C';
        f[0x10F] = 'd'; f[0x10E] = 'D'; f[0x11B] = 'e'; f[0x11A] = 'E';
        f[0x11F] = 'g'; f[0x11E] = 'G';
        f[0x131] = 'i'; f[0x130] = 'I';
        f[0x142] = 'l'; f[0x141] = 'L'; f[0x148] = 'n'; f[0x147] = 'N';
        f[0x151] = 'o'; f[0x150] = 'O'; f[0x159] = 'r'; f[0x158] = 'R';
        f[0x15B] = 's'; f[0x15A] = 'S'; f[0x161] = 's'; f[0x160] = 'S';
        f[0x163] = 't'; f[0x162] = 'T'; f[0x165] = 't'; f[0x164] = 'T';
        f[0x16F] = 'u'; f[0x16E] = 'U'; f[0x171] = 'u'; f[0x170] = 'U';
        f[0x17A] = 'z'; f[0x179] = 'Z'; f[0x17E] = 'z'; f[0x17D] = 'Z';
        return new String(f);
    }

    private static String tokenToArabic(String token) {
        token = fold(token);
        int a = 0, b = token.length();
        while (a < b && !Character.isLetterOrDigit(token.charAt(a))) a++;
        while (b > a && !Character.isLetterOrDigit(token.charAt(b - 1))) b--;
        if (a >= b) return token;
        String lead = token.substring(0, a);
        String core = token.substring(a, b);
        String tail = token.substring(b);

        StringBuilder sb = new StringBuilder(lead);
        for (String part : core.split("(?<=\\D)(?=\\d)|(?<=\\d)(?=\\D)")) {
            if (part.length() == 0) continue;
            char c0 = part.charAt(0);
            if (c0 >= '0' && c0 <= '9') {
                for (int i = 0; i < part.length(); i++) sb.append(digit(part.charAt(i)));
                continue;
            }
            if (isKeepLatin(part)) { sb.append(part); continue; }
            if (isInitialism(part)) { sb.append(spell(part)); continue; }
            sb.append(word(part));
        }
        sb.append(tail);
        return sb.toString();
    }

    private static boolean isKeepLatin(String part) {
        for (String k : KEEP_LATIN) if (k.equalsIgnoreCase(part)) return true;
        return false;
    }

    /** A short all-capitals group such as MBC or BBC. */
    private static boolean isInitialism(String part) {
        if (part.length() > 4) return false;
        for (int i = 0; i < part.length(); i++) {
            char c = part.charAt(i);
            if (!(c >= 'A' && c <= 'Z')) return false;
        }
        return true;
    }

    private static String spell(String part) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < part.length(); i++) {
            String up = String.valueOf(part.charAt(i));
            for (String[] pair : LETTER_NAMES) {
                if (pair[0].equals(up)) {
                    if (sb.length() > 0) sb.append(' ');
                    sb.append(pair[1]);
                    break;
                }
            }
        }
        return sb.toString();
    }

    /** A normal word: digraphs first, then letters, short vowels dropped. */
    private static String word(String part) {
        String w = part.toLowerCase();
        StringBuilder sb = new StringBuilder();
        int i = 0;
        while (i < w.length()) {
            boolean matched = false;
            if (i + 1 < w.length()) {
                String two = w.substring(i, i + 2);
                for (String[] pair : DIGRAPHS) {
                    if (pair[0].equals(two)) {
                        sb.append(pair[1]);
                        i += 2;
                        matched = true;
                        break;
                    }
                }
            }
            if (matched) continue;
            char c = w.charAt(i);
            boolean last = i == w.length() - 1;
            if (isShortVowel(c)) {
                if (i == 0) sb.append(initialVowel(c));
                else if (last) sb.append(finalVowel(c));
                i++;
                continue;
            }
            sb.append(letter(c));
            i++;
        }
        return sb.toString();
    }

    private static boolean isShortVowel(char c) {
        return c == 'a' || c == 'e' || c == 'i' || c == 'o' || c == 'u';
    }

    private static String initialVowel(char c) {
        switch (c) {
            case 'a': return "ا";
            case 'e': return "إ";
            case 'i': return "إ";
            case 'o': return "أو";
            default: return "أو";
        }
    }

    private static String finalVowel(char c) {
        switch (c) {
            case 'a': return "ا";
            case 'o': return "و";
            case 'u': return "و";
            default: return "ي";
        }
    }

    private static String letter(char c) {
        switch (c) {
            case 'b': return "ب";
            case 'c': return "ك";
            case 'd': return "د";
            case 'f': return "ف";
            case 'g': return "غ";
            case 'h': return "ه";
            case 'j': return "ج";
            case 'k': return "ك";
            case 'l': return "ل";
            case 'm': return "م";
            case 'n': return "ن";
            case 'p': return "ب";
            case 'q': return "ق";
            case 'r': return "ر";
            case 's': return "س";
            case 't': return "ت";
            case 'v': return "ف";
            case 'w': return "و";
            case 'x': return "كس";
            case 'y': return "ي";
            case 'z': return "ز";
            default: return String.valueOf(c);
        }
    }

    private static char digit(char c) {
        switch (c) {
            case '0': return '٠';
            case '1': return '١';
            case '2': return '٢';
            case '3': return '٣';
            case '4': return '٤';
            case '5': return '٥';
            case '6': return '٦';
            case '7': return '٧';
            case '8': return '٨';
            default: return '٩';
        }
    }
}
