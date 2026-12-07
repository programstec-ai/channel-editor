import com.programstec.channeleditor.core.*;
import com.programstec.channeleditor.test.JdbcChannelDb;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.List;

/** What each Arabization layer says, on the names he complains about and on his own file. */
public class TpArab {

    static String read(File f) throws Exception {
        byte[] data = new byte[(int) f.length()];
        InputStream in = new FileInputStream(f);
        int off = 0;
        while (off < data.length) {
            int n = in.read(data, off, data.length - off);
            if (n <= 0) break;
            off += n;
        }
        in.close();
        return new String(data, Charset.forName("UTF-8"));
    }

    public static void main(String[] a) throws Exception {
        ArabicDict dict = ArabicDict.parse(read(new File("/home/sandbox/proj/ce/res/raw/arabic_dict.txt")));
        System.out.println("dictionary entries: " + dict.size());

        String[] cands = {"AL SAEED", "ALSAEED", "AL SAID", "SAEED", "SAEED TV", "EL SAEED",
                "AL SA3EED", "ALSAEED TV", "SAID TV", "AL-SAID", "AL SAEED TV",
                "ALSAIED", "ELSAEED", "ALSAEED ALMASRY", "SAEED ALSAID"};
        for (String n : cands) {
            ArabicDict.Entry e = dict.lookup(n);
            Channel c = new Channel();
            c.name = n;
            Arabize.Proposal p = Arabize.one(c, dict, NameField.icon());
            System.out.println(pad(n, 16) + " dict=" + pad(e == null ? "-" : e.arabic, 20)
                    + " rule=" + pad(Translit.toArabic(n), 24)
                    + " final=" + p.arabic + "  [" + p.source + ", " + p.bytes + " bytes]");
        }

        JdbcChannelDb db = new JdbcChannelDb("/downloads/SVC_261116_ar2 (1).nsvc");
        ChannelStore s = new ChannelStore();
        s.load(db);
        int latin = 0, dic = 0, rule = 0, none = 0, already = 0;
        List<String> samples = new ArrayList<String>();
        int seen = 0;
        for (Channel c : s.all(ChannelStore.TV)) {
            if (c.name == null || c.name.trim().length() == 0) continue;
            Arabize.Proposal p = Arabize.one(c, dict, NameField.icon());
            if (p.source == Arabize.Source.ALREADY_ARABIC) { already++; continue; }
            latin++;
            if (p.source == Arabize.Source.DICTIONARY) dic++;
            else if (p.source == Arabize.Source.RULES) {
                rule++;
                seen++;
                if (seen % 40 == 0 && samples.size() < 30) samples.add(c.name + " -> " + p.arabic);
            } else none++;
        }
        System.out.println();
        System.out.println("TV names latin=" + latin + " dictionary=" + dic + " rules=" + rule
                + " untranslated=" + none + " alreadyArabic=" + already);
        for (String line : samples) System.out.println("  " + line);
        db.close();
    }

    static String pad(String s, int n) {
        StringBuilder b = new StringBuilder(s == null ? "" : s);
        while (b.length() < n) b.append(' ');
        return b.toString();
    }
}
