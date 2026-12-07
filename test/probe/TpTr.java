import com.programstec.channeleditor.core.*;
import com.programstec.channeleditor.test.JdbcChannelDb;
import java.io.*;
import java.nio.charset.Charset;
import java.util.*;

/** Turkish / accented channel names: what the file holds, what decode makes of it, what Arabize writes. */
public class TpTr {
    static String read(String p) throws Exception {
        File f = new File(p); byte[] d = new byte[(int) f.length()];
        InputStream in = new FileInputStream(f); int off = 0, n;
        while (off < d.length && (n = in.read(d, off, d.length - off)) > 0) off += n;
        in.close(); return new String(d, Charset.forName("UTF-8"));
    }
    static boolean tr(String s) {
        String marks = "\u00E7\u00C7\u015F\u015E\u011F\u011E\u0131\u0130\u00F6\u00D6\u00FC\u00DC\u00D0\u00DD\u00DE\u00F0\u00FD\u00FE\u00E9\u00E8\u00E0\u00F1\u00E2\u00F4\u00E4\u00EB\u00EF\u00F4\u00C9";
        for (int i = 0; i < s.length(); i++) if (marks.indexOf(s.charAt(i)) >= 0) return true;
        return false;
    }
    public static void main(String[] a) throws Exception {
        ArabicDict dict = ArabicDict.parse(read("res/raw/arabic_dict.txt"));
        ArabicWords words = ArabicWords.parse(read("res/raw/arabic_words.txt"));
        JdbcChannelDb db = new JdbcChannelDb("/downloads/SVC_261116_ar2 (1).nsvc");
        ChannelStore s = new ChannelStore(); s.load(db);
        List<Channel> every = new ArrayList<Channel>();
        every.addAll(s.all(ChannelStore.TV)); every.addAll(s.all(ChannelStore.RADIO));
        Set<String> seen = new TreeSet<String>();
        int rows = 0;
        for (Channel c : every) {
            if (c.name == null || !tr(c.name)) continue;
            rows++;
            if (!seen.add(c.name)) continue;
            Arabize.Proposal p = Arabize.one(c, dict, words, Arabize.Method.WORDS, s.nameField);
            System.out.println(c.name + "\t" + p.arabic + "\t" + p.source + (p.shortened ? " short" : ""));
        }
        System.err.println("rows=" + rows + " unique=" + seen.size());
        db.close();
    }
}
