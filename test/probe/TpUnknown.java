import com.programstec.channeleditor.core.*;
import com.programstec.channeleditor.test.JdbcChannelDb;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Which words still fall through to the letter rules, most frequent first. */
public class TpUnknown {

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
        JdbcChannelDb db = new JdbcChannelDb("/downloads/SVC_261116_ar2 (1).nsvc");
        ChannelStore s = new ChannelStore();
        s.load(db);
        List<Channel> every = new ArrayList<Channel>();
        every.addAll(s.all(ChannelStore.TV));
        every.addAll(s.all(ChannelStore.RADIO));
        List<Arabize.Proposal> props = Arabize.run(every, dict, words, Arabize.Method.WORDS, s.nameField);
        Map<String, Integer> freq = new HashMap<String, Integer>();
        int ruleNames = 0;
        for (int i = 0; i < every.size(); i++) {
            if (props.get(i).source != Arabize.Source.RULES) continue;
            ruleNames++;
            String nm = every.get(i).name;
            if (nm == null) continue;
            for (String w : nm.split("[^A-Za-z0-9]+")) {
                if (w.length() == 0) continue;
                String up = w.toUpperCase();
                Integer c = freq.get(up);
                freq.put(up, Integer.valueOf(c == null ? 1 : c.intValue() + 1));
            }
        }
        List<Map.Entry<String, Integer>> list =
                new ArrayList<Map.Entry<String, Integer>>(freq.entrySet());
        Collections.sort(list, new Comparator<Map.Entry<String, Integer>>() {
            public int compare(Map.Entry<String, Integer> x, Map.Entry<String, Integer> y) {
                return y.getValue().compareTo(x.getValue());
            }
        });
        System.out.println("names still on rules: " + ruleNames);
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < Math.min(1200, list.size()); i++) {
            b.append(list.get(i).getKey()).append('(').append(list.get(i).getValue()).append(") ");
        }
        System.out.println(b.toString());
        db.close();
    }
}
