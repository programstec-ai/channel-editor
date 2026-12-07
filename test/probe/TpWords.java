import com.programstec.channeleditor.core.*;
import com.programstec.channeleditor.test.JdbcChannelDb;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.List;

/** How far the word dictionary carries the names of his own file, before and after. */
public class TpWords {

    static String read(File f) throws Exception {
        byte[] d = new byte[(int) f.length()];
        InputStream in = new FileInputStream(f);
        int off = 0, n;
        while (off < d.length && (n = in.read(d, off, d.length - off)) > 0) off += n;
        in.close();
        return new String(d, Charset.forName("UTF-8"));
    }

    public static void main(String[] a) throws Exception {
        ArabicDict dict = ArabicDict.parse(read(new File("/home/sandbox/proj/ce/res/raw/arabic_dict.txt")));
        ArabicWords words = ArabicWords.parse(read(new File("/home/sandbox/proj/ce/res/raw/arabic_words.txt")));
        System.out.println("names " + dict.size() + ", words " + words.size());

        JdbcChannelDb db = new JdbcChannelDb("/downloads/SVC_261116_ar2 (1).nsvc");
        ChannelStore s = new ChannelStore();
        s.load(db);
        List<Channel> every = new ArrayList<Channel>();
        every.addAll(s.all(ChannelStore.TV));
        every.addAll(s.all(ChannelStore.RADIO));

        List<Arabize.Proposal> before = Arabize.run(every, dict, null, Arabize.Method.WORDS, s.nameField);
        List<Arabize.Proposal> after = Arabize.run(every, dict, words, Arabize.Method.WORDS, s.nameField);
        List<Arabize.Proposal> dictOnly = Arabize.run(every, dict, words, Arabize.Method.DICT, s.nameField);
        List<Arabize.Proposal> rulesOnly = Arabize.run(every, dict, words, Arabize.Method.RULES, s.nameField);

        count("before (dictionary then letter rules)", before);
        count("after  (dictionary, then words, then rules)", after);
        count("method: dictionary only", dictOnly);
        count("method: rules only", rulesOnly);

        System.out.println();
        System.out.println("same? before/after on some names:");
        int shown = 0;
        for (int i = 0; i < every.size(); i++) {
            Arabize.Proposal b = before.get(i), f = after.get(i);
            if (b.arabic.equals(f.arabic)) continue;
            if (every.get(i).name == null) continue;
            System.out.println("  [" + every.get(i).name + "]");
            System.out.println("     old: " + b.arabic + "  (" + b.source + ")");
            System.out.println("     new: " + f.arabic + "  (" + f.source + ")");
            if (++shown >= 25) break;
        }

        String[] probes = {"AL SAEED", "AL JAZEERA", "AL ARABIYA", "MBC 2", "BEIN SPORTS 4",
                "SKY CINEMA ACTION", "COMEDY CENTRAL HD", "HAPPY", "NAT GEO WILD",
                "DISCOVERY SCIENCE", "ROTANA CINEMA", "DUBAI SPORTS 3", "QURAN TV",
                "AL NASSR TV", "BBC FIRST", "TRT KURDISH", "HOLY QURAN"};
        System.out.println();
        System.out.println("named probes:");
        for (String n : probes) {
            Channel c = new Channel();
            c.name = n;
            Arabize.Proposal old = Arabize.one(c, dict, null, Arabize.Method.WORDS, s.nameField);
            Arabize.Proposal now = Arabize.one(c, dict, words, Arabize.Method.WORDS, s.nameField);
            System.out.println("  " + pad(n, 20) + " old: " + pad(old.arabic, 26)
                    + " new: " + now.arabic);
        }
        db.close();
    }

    static void count(String label, List<Arabize.Proposal> props) {
        int dic = 0, wrd = 0, rule = 0, none = 0, arabic = 0, changes = 0;
        for (Arabize.Proposal p : props) {
            switch (p.source) {
                case DICTIONARY: dic++; break;
                case WORDS: wrd++; break;
                case RULES: rule++; break;
                case ALREADY_ARABIC: arabic++; break;
                default: none++; break;
            }
            if (p.changesName()) changes++;
        }
        System.out.println(pad(label, 44) + " dictionary=" + dic + " words=" + wrd + " rules=" + rule
                + " untranslated=" + none + " alreadyArabic=" + arabic + " changed=" + changes);
    }

    static String pad(String s, int n) {
        StringBuilder b = new StringBuilder(s == null ? "" : s);
        while (b.length() < n) b.append(' ');
        return b.toString();
    }
}
