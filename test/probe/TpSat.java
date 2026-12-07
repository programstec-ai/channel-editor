import com.programstec.channeleditor.core.*;
import com.programstec.channeleditor.test.JdbcChannelDb;
import java.util.*;

/** Satellites in his file with their channel counts, TV and radio. */
public class TpSat {
    public static void main(String[] a) throws Exception {
        JdbcChannelDb db = new JdbcChannelDb("/downloads/SVC_261116_ar2 (1).nsvc");
        ChannelStore s = new ChannelStore(); s.load(db);
        int tv = s.all(ChannelStore.TV).size(), radio = s.all(ChannelStore.RADIO).size();
        System.out.println("TOTAL TV=" + tv + " RADIO=" + radio + " SUM=" + (tv + radio));
        for (Satellite sat : s.satellites()) {
            int t = 0, r = 0;
            for (Channel c : s.all(ChannelStore.TV)) if (c.satId == sat.id) t++;
            for (Channel c : s.all(ChannelStore.RADIO)) if (c.satId == sat.id) r++;
            System.out.println("SAT\t" + sat.name + "\tpos=" + sat.posTenths + "\ttv=" + t + "\tradio=" + r + "\ttps=" + s.transpondersOf(sat.id).size());
        }
        db.close();
    }
}
