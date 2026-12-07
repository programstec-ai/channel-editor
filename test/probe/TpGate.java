import com.programstec.channeleditor.core.*;
import com.programstec.channeleditor.test.JdbcChannelDb;
import java.util.*;

/** What the 4.4 satellite gate lists for his file, in the order it lists it. */
public class TpGate {
    static ChannelStore store;
    static int tvIn(int id) { int n=0; for (Channel c: store.all(ChannelStore.TV)) if (c.satId==id) n++; return n; }
    static int radioIn(int id) { int n=0; for (Channel c: store.all(ChannelStore.RADIO)) if (c.satId==id) n++; return n; }
    static int channelsIn(int id) { return tvIn(id)+radioIn(id); }
    static String pos(Satellite s) {
        if (s == null || !s.hasPosition()) return "";
        return SatPos.arabic(s.posTenths);
    }
    public static void main(String[] a) throws Exception {
        JdbcChannelDb db = new JdbcChannelDb("/downloads/SVC_261116_ar2 (1).nsvc");
        store = new ChannelStore(); store.load(db);
        final List<Satellite> sats = new ArrayList<Satellite>();
        for (Satellite s : store.satellites()) if (channelsIn(s.id) > 0) sats.add(s);
        Collections.sort(sats, new Comparator<Satellite>() {
            public int compare(Satellite a, Satellite b) {
                int na = channelsIn(a.id), nb = channelsIn(b.id);
                if (na != nb) return nb - na;
                return a.sortNum - b.sortNum;
            }
        });
        System.out.println("gate shown: " + (sats.size() > 1) + ", rows: " + sats.size());
        System.out.println("hint: هذا الملف فيه " + Fmt.n(sats.size()) + " قمرًا. اختر القمر الذي تعمل عليه، ثم اضغط تأكيد.");
        int preset = sats.size();
        for (int i = 0; i < sats.size(); i++) {
            Satellite s = sats.get(i);
            int tv = tvIn(s.id), radio = radioIn(s.id);
            String p = pos(s);
            String row = p.length() == 0
                ? (radio == 0 ? s.name + "، " + Fmt.n(tv) + " قناة"
                              : s.name + "، " + Fmt.n(tv) + " قناة، " + Fmt.n(radio) + " راديو")
                : (radio == 0 ? s.name + "، " + p + "، " + Fmt.n(tv) + " قناة"
                              : s.name + "، " + p + "، " + Fmt.n(tv) + " قناة، " + Fmt.n(radio) + " راديو");
            boolean nile = s.posTenths == -70 || (s.name != null && s.name.contains("نايل"));
            if (nile && preset == sats.size()) preset = i;
            if (i < 6 || s.name.contains("AsiaSat") || s.name.contains("Hotbird")) System.out.println("row " + (i+1) + ": " + row);
        }
        System.out.println("last row: كل الأقمار، عدد القنوات: " + Fmt.n(store.size()));
        System.out.println("preselected: row " + (preset + 1) + " = " + (preset < sats.size() ? sats.get(preset).name : "كل الأقمار"));
        db.close();
    }
}
