import com.programstec.channeleditor.core.*;
import com.programstec.channeleditor.test.JdbcChannelDb;
import java.io.File;
import java.nio.file.*;
import java.util.*;

/** Within one satellite: the first duplicate name groups, with the row each member takes there. */
public class DupSatList {
    public static void main(String[] a) throws Exception {
        File src = new File(a.length > 0 ? a[0] : "/downloads/SVC_261116_ar2.nsvc");
        File work = new File("/tmp/dupsatlist_" + src.getName());
        Files.copy(Paths.get(src.getAbsolutePath()), Paths.get(work.getAbsolutePath()),
                StandardCopyOption.REPLACE_EXISTING);
        ChannelStore store = new ChannelStore();
        store.load(new JdbcChannelDb(work.getAbsolutePath()));
        String want = a.length > 1 ? a[1] : "Nile";
        for (Satellite s : store.satellites()) {
            if (s.name == null || !s.name.contains(want)) continue;
            List<Channel> mine = new ArrayList<Channel>();
            for (Channel c : store.all(ChannelStore.TV)) if (c.satId == s.id) mine.add(c);
            Map<String, List<Integer>> by = new LinkedHashMap<String, List<Integer>>();
            for (int i = 0; i < mine.size(); i++) {
                Channel c = mine.get(i);
                if (c.name == null) continue;
                String k = c.name.trim().toLowerCase(Locale.ROOT);
                List<Integer> g = by.get(k);
                if (g == null) { g = new ArrayList<Integer>(); by.put(k, g); }
                g.add(i + 1);
            }
            System.out.println("sat " + s.id + " " + s.name + " TV=" + mine.size());
            int shown = 0;
            for (Map.Entry<String, List<Integer>> e : by.entrySet()) {
                if (e.getValue().size() < 2) continue;
                System.out.println("  rows " + e.getValue() + "  " + mine.get(e.getValue().get(0) - 1).name);
                if (++shown >= 6) break;
            }
            break;
        }
    }
}
