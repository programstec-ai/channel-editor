import com.programstec.channeleditor.core.*;
import com.programstec.channeleditor.test.JdbcChannelDb;
import java.io.File;
import java.nio.file.*;
import java.util.*;

/** Duplicate names counted inside one satellite only, per list type. */
public class DupSatProbe {
    public static void main(String[] a) throws Exception {
        File src = new File(a.length > 0 ? a[0] : "/downloads/SVC_261116_ar2.nsvc");
        File work = new File("/tmp/dupsat_" + src.getName());
        Files.copy(Paths.get(src.getAbsolutePath()), Paths.get(work.getAbsolutePath()),
                StandardCopyOption.REPLACE_EXISTING);
        ChannelStore store = new ChannelStore();
        store.load(new JdbcChannelDb(work.getAbsolutePath()));
        int[] types = {ChannelStore.TV, ChannelStore.RADIO};
        String[] names = {"TV", "RADIO"};
        for (int t = 0; t < 2; t++) {
            List<Channel> all = store.all(types[t]);
            Map<String, List<Channel>> by = new LinkedHashMap<String, List<Channel>>();
            for (Channel c : all) {
                if (c.name == null) continue;
                String k = c.satId + "|" + c.name.trim().toLowerCase(Locale.ROOT);
                List<Channel> g = by.get(k);
                if (g == null) { g = new ArrayList<Channel>(); by.put(k, g); }
                g.add(c);
            }
            int groups = 0, covered = 0;
            for (List<Channel> g : by.values()) if (g.size() > 1) { groups++; covered += g.size(); }
            System.out.println(names[t] + " channels=" + all.size()
                    + " groupsWithinOneSatellite=" + groups + " channelsShowingItem=" + covered);
        }
    }
}
