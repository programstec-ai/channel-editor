import com.programstec.channeleditor.core.*;
import com.programstec.channeleditor.test.JdbcChannelDb;
import java.util.*;

/** Every channel of a file as: frequency MHz, SID, name. */
public class SidDump {
    public static void main(String[] a) throws Exception {
        JdbcChannelDb db = new JdbcChannelDb(a[0]);
        ChannelStore s = new ChannelStore();
        s.load(db);
        Map<Integer, Transponder> tps = new HashMap<Integer, Transponder>();
        for (Transponder t : s.transponders()) tps.put(t.id, t);
        List<Channel> every = new ArrayList<Channel>();
        every.addAll(s.all(ChannelStore.TV));
        every.addAll(s.all(ChannelStore.RADIO));
        for (Channel c : every) {
            Transponder t = tps.get(c.tpId);
            int freq = t == null ? 0 : t.freq;
            System.out.println(freq + "\t" + c.sid + "\t" + c.name);
        }
        db.close();
    }
}
