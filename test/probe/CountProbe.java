import com.programstec.channeleditor.core.*;
import com.programstec.channeleditor.test.JdbcChannelDb;
import java.io.*;
import java.util.List;

public class CountProbe {
    public static void main(String[] a) throws Exception {
        File work = new File("/tmp/count.nsvc");
        FileInputStream in = new FileInputStream(a[0]);
        FileOutputStream out = new FileOutputStream(work);
        byte[] buf = new byte[65536]; int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        in.close(); out.close();
        JdbcChannelDb db = new JdbcChannelDb(work.getAbsolutePath());
        ChannelStore store = new ChannelStore();
        store.load(db);
        System.out.println("total channels = " + store.size());
        for (Satellite s : store.satellitesInOrder()) {
            ViewMode tv = new ViewMode();
            tv.mode = ViewMode.SAT_TV; tv.satId = s.id; tv.satScope = s.id;
            int tvc = store.view(tv).size();
            System.out.println("  sat " + s.id + " " + s.name + " : tv=" + tvc);
        }
        ViewMode all = new ViewMode();
        all.mode = ViewMode.TV_ALL;
        System.out.println("TV_ALL = " + store.view(all).size());
        db.close();
    }
}
