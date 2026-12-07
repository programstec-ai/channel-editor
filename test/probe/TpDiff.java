import com.programstec.channeleditor.core.*;
import com.programstec.channeleditor.test.JdbcChannelDb;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.List;

/** What the 4.3 dictionary changed in his own file: how many names read differently, and how. */
public class TpDiff {

    static String read(String p) throws Exception {
        File f = new File(p);
        byte[] d = new byte[(int) f.length()];
        InputStream in = new FileInputStream(f);
        int off = 0, n;
        while (off < d.length && (n = in.read(d, off, d.length - off)) > 0) off += n;
        in.close();
        return new String(d, Charset.forName("UTF-8"));
    }

    public static void main(String[] a) throws Exception {
        ArabicDict oldDict = ArabicDict.parse(read("/tmp/old_dict.txt"));
        ArabicWords oldWords = ArabicWords.parse(read("/tmp/old_words.txt"));
        ArabicDict newDict = ArabicDict.parse(read("/tmp/new_dict.txt"));
        ArabicWords newWords = ArabicWords.parse(read("/tmp/new_words.txt"));
        System.out.println("phrases " + oldDict.size() + " -> " + newDict.size()
                + ", words " + oldWords.size() + " -> " + newWords.size());

        JdbcChannelDb db = new JdbcChannelDb("/downloads/SVC_261116_ar2 (1).nsvc");
        ChannelStore s = new ChannelStore();
        s.load(db);
        List<Channel> every = new ArrayList<Channel>();
        every.addAll(s.all(ChannelStore.TV));
        every.addAll(s.all(ChannelStore.RADIO));

        int same = 0, changed = 0, better = 0;
        int[] oldSrc = new int[5], newSrc = new int[5];
        List<String> samples = new ArrayList<String>();
        for (Channel c : every) {
            Arabize.Proposal o = Arabize.one(c, oldDict, oldWords, Arabize.Method.WORDS, s.nameField);
            Arabize.Proposal n = Arabize.one(c, newDict, newWords, Arabize.Method.WORDS, s.nameField);
            oldSrc[o.source.ordinal()]++;
            newSrc[n.source.ordinal()]++;
            if (o.arabic.equals(n.arabic)) { same++; continue; }
            changed++;
            if (o.source == Arabize.Source.RULES && n.source != Arabize.Source.RULES) better++;
            if (samples.size() < 40 && n.source == Arabize.Source.DICTIONARY) {
                samples.add("  [" + c.name + "]\n     old: " + o.arabic + "  (" + o.source + ")"
                        + "\n     new: " + n.arabic + "  (" + n.source + ")");
            }
        }
        System.out.println("names " + every.size() + ", text unchanged " + same + ", text changed " + changed);
        System.out.println("names that left the letter rules " + better);
        System.out.println("sources old: " + java.util.Arrays.toString(oldSrc));
        System.out.println("sources new: " + java.util.Arrays.toString(newSrc));
        System.out.println();
        for (String t : samples) System.out.println(t);
        db.close();
    }
}
