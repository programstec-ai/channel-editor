import com.programstec.channeleditor.core.*;
import com.programstec.channeleditor.test.JdbcChannelDb;

import java.io.File;
import java.nio.file.*;
import java.util.*;

/**
 * Reads a channel file with the app's own reader and prints the name groups the
 * long-press «استبدال قناتين» depends on: duplicateGroups() per list, and how many
 * channels would therefore show the item.
 */
public class DupProbe {

    public static void main(String[] a) throws Exception {
        File src = new File(a.length > 0 ? a[0] : "/downloads/SVC_261116_ar2.nsvc");
        File work = new File("/tmp/dupprobe_" + src.getName());
        Files.copy(Paths.get(src.getAbsolutePath()), Paths.get(work.getAbsolutePath()),
                StandardCopyOption.REPLACE_EXISTING);
        JdbcChannelDb db = new JdbcChannelDb(work.getAbsolutePath());
        ChannelStore store = new ChannelStore();
        store.load(db);

        int[] types = {ChannelStore.TV, ChannelStore.RADIO};
        String[] names = {"TV", "RADIO"};
        for (int t = 0; t < types.length; t++) {
            int type = types[t];
            List<Channel> all = store.all(type);
            List<List<Channel>> groups = store.duplicateGroups(type);
            // how many channels the menu rule covers: another channel in the same list with the same name
            int covered = 0;
            for (Channel c : all) {
                if (c.name == null) continue;
                String k = c.name.trim().toLowerCase(Locale.ROOT);
                if (k.length() == 0) continue;
                for (Channel o : all) {
                    if (o == c || o.name == null) continue;
                    if (o.name.trim().toLowerCase(Locale.ROOT).equals(k)) { covered++; break; }
                }
            }
            System.out.println("=== " + names[t] + " channels=" + all.size()
                    + " duplicateGroups=" + groups.size() + " channelsShowingItem=" + covered);
            int shown = 0;
            for (List<Channel> g : groups) {
                StringBuilder sb = new StringBuilder("  group " + g.size() + " : ");
                for (Channel c : g) {
                    sb.append("[").append(c.idx + 1).append(" ").append(c.name).append("] ");
                }
                System.out.println(sb.toString());
                if (++shown >= 15) { System.out.println("  ..."); break; }
            }
        }
    }
}
