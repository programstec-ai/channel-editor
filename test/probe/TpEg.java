import com.programstec.channeleditor.core.*;
import com.programstec.channeleditor.test.JdbcChannelDb;
import java.io.*;
import java.nio.charset.Charset;
import java.util.*;
import java.util.regex.Pattern;

/** Egyptian regional and local names in his file, and what Arabize makes of them now. */
public class TpEg {
    static String read(String p) throws Exception {
        File f = new File(p); byte[] d = new byte[(int) f.length()];
        InputStream in = new FileInputStream(f); int off = 0, n;
        while (off < d.length && (n = in.read(d, off, d.length - off)) > 0) off += n;
        in.close(); return new String(d, Charset.forName("UTF-8"));
    }
    static final Pattern EG = Pattern.compile(
        ".*(CAIRO|QAHERA|DELTA|SAEED|SAID|SAAID|EGYPT|MASR|MISR|ALEX|GIZA|NILE|UPPER|LOK|LUXOR|ASWAN|TANTA|MANSOURA|SUEZ|ISMAIL|SHARQ|MENOUF|FAYOUM|BENI|MINYA|QENA|SOHAG|DAMANHUR|BANHA|ZAGAZIG|MAHALLA|KAFR|SHUBRA|HELWAN|MATRUH|SINAI|OCTOBER|FED|SAHEL|BALAD|QANATER|ITAY|SAMNOUD|DOKKI|ZAMALEK|AIN SHAMS).*");
    public static void main(String[] a) throws Exception {
        ArabicDict dict = ArabicDict.parse(read("res/raw/arabic_dict.txt"));
        ArabicWords words = ArabicWords.parse(read("res/raw/arabic_words.txt"));
        JdbcChannelDb db = new JdbcChannelDb("/downloads/SVC_261116_ar2 (1).nsvc");
        ChannelStore s = new ChannelStore(); s.load(db);
        List<Channel> every = new ArrayList<Channel>();
        every.addAll(s.all(ChannelStore.TV)); every.addAll(s.all(ChannelStore.RADIO));
        Map<String,Integer> un = new TreeMap<String,Integer>();
        for (Channel c : every) {
            if (c.name == null) continue;
            String u = c.name.toUpperCase();
            if (!EG.matcher(u).matches()) continue;
            Arabize.Proposal p = Arabize.one(c, dict, words, Arabize.Method.WORDS, s.nameField);
            System.out.println(c.name + "\t" + p.arabic + "\t" + p.source + (p.shortened ? " short" : "") + "\t" + p.bytes);
        }
        System.out.println("--- untranslated names in the whole file ---");
        for (Channel c : every) {
            if (c.name == null) continue;
            Arabize.Proposal p = Arabize.one(c, dict, words, Arabize.Method.WORDS, s.nameField);
            if (p.source == Arabize.Source.UNTRANSLATED) {
                Integer n = un.get(c.name); un.put(c.name, n == null ? 1 : n + 1);
            }
        }
        for (Map.Entry<String,Integer> e : un.entrySet()) System.out.println("UN\t" + e.getValue() + "\t" + e.getKey());
        db.close();
    }
}
