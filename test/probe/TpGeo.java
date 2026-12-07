import com.programstec.channeleditor.core.*;
import com.programstec.channeleditor.test.JdbcChannelDb;
import java.io.*;
import java.nio.charset.Charset;
import java.util.*;

public class TpGeo {
    static String read(String p) throws Exception {
        File f = new File(p); byte[] d = new byte[(int) f.length()];
        InputStream in = new FileInputStream(f); int off = 0, n;
        while (off < d.length && (n = in.read(d, off, d.length - off)) > 0) off += n;
        in.close(); return new String(d, Charset.forName("UTF-8"));
    }
    public static void main(String[] a) throws Exception {
        ArabicDict dict = ArabicDict.parse(read("res/raw/arabic_dict.txt"));
        ArabicWords words = ArabicWords.parse(read("res/raw/arabic_words.txt"));
        JdbcChannelDb db = new JdbcChannelDb("/downloads/SVC_261116_ar2 (1).nsvc");
        ChannelStore s = new ChannelStore(); s.load(db);
        List<Channel> every = new ArrayList<Channel>();
        every.addAll(s.all(ChannelStore.TV)); every.addAll(s.all(ChannelStore.RADIO));
        for (Channel c : every) {
            String n = c.name == null ? "" : c.name.toUpperCase();
            if (!n.contains("GEO") && !n.contains("NAT")) continue;
            Arabize.Proposal p = Arabize.one(c, dict, words, Arabize.Method.WORDS, s.nameField);
            System.out.println("  " + c.name + "  ->  " + p.arabic + "  (" + p.source + (p.shortened ? ", short" : "") + ")");
        }
        db.close();
    }
}
