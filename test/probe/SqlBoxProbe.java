import com.programstec.channeleditor.core.*;
import com.programstec.channeleditor.test.JdbcSql;
import java.io.*;
import java.util.*;

/** Opens an E-Magic / StarNet SQLite box file the way the app does and reports what it holds. */
public class SqlBoxProbe {
    static String read(String p) throws Exception {
        File f = new File(p); byte[] d = new byte[(int) f.length()];
        InputStream in = new FileInputStream(f); int off = 0, n;
        while (off < d.length && (n = in.read(d, off, d.length - off)) > 0) off += n;
        in.close(); return new String(d, "UTF-8");
    }
    public static void main(String[] a) throws Exception {
        ArabicDict dict = ArabicDict.parse(read("res/raw/arabic_dict.txt"));
        ArabicWords words = ArabicWords.parse(read("res/raw/arabic_words.txt"));
        for (String p : a) {
            File f = new File(p);
            byte[] head = new byte[(int) Math.min(f.length(), 2000000)];
            InputStream in = new FileInputStream(f); int off = 0, n;
            while (off < head.length && (n = in.read(head, off, head.length - off)) > 0) off += n;
            in.close();
            boolean twin = TwinDb.looksLike(head), sqlbox = SqlBoxDb.looksLike(head);
            System.out.println("== " + f.getName() + "  twin=" + twin + " sqlbox=" + sqlbox);
            if (!sqlbox && !twin) continue;
            ChannelDb db = twin ? new TwinDb(new JdbcSql(p)) : new SqlBoxDb(new JdbcSql(p));
            ChannelStore s = new ChannelStore(); s.load(db);
            List<Channel> tv = s.all(ChannelStore.TV), radio = s.all(ChannelStore.RADIO);
            System.out.println("   tv=" + tv.size() + " radio=" + radio.size()
                + " sats=" + s.satellites().size() + " tps=" + s.transponders().size());
            int arabic = 0, shown = 0;
            for (Channel c : tv) {
                if (c.name != null && Arabize.hasArabic(c.name)) arabic++;
                if (shown < 3 && c.name != null) {
                    Arabize.Proposal pr = Arabize.one(c, dict, words, Arabize.Method.WORDS, s.nameField);
                    System.out.println("     " + c.name + "  ->  " + pr.arabic + " [" + pr.source + "]");
                    shown++;
                }
            }
            System.out.println("   tv names already Arabic: " + arabic);
            db.close();
        }
    }
}
