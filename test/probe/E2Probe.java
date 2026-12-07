import com.programstec.channeleditor.core.*;
import java.nio.file.*;
import java.util.*;

public class E2Probe {
    public static void main(String[] a) throws Exception {
        byte[] raw = Files.readAllBytes(Paths.get("/downloads/format-samples/lamedb"));
        Enigma.Doc d = Enigma.parse(raw);
        ChannelStore st = new ChannelStore();
        st.load(new EnigmaDb(d));
        List<Channel> tv = st.all(ChannelStore.TV);
        System.out.println("tv " + tv.size() + " first names: " + tv.get(0).name + " | " + tv.get(1).name + " | " + tv.get(2).name);
        Channel target = tv.get(2);
        String old = target.name;
        System.out.println("renaming [" + old + "] id=" + target.id + " idx=" + target.idx);
        st.rename(target, "قناة تجريبية");
        st.flush(new EnigmaDb(d));
        byte[] out = Enigma.toBytes(d);
        Enigma.Doc d2 = Enigma.parse(out);
        int oldCount = 0, newCount = 0;
        for (Enigma.Svc s : d2.services) {
            if (old.equals(s.name)) oldCount++;
            if ("قناة تجريبية".equals(s.name)) newCount++;
        }
        System.out.println("after: old=" + oldCount + " new=" + newCount + " services=" + d2.services.size());
        for (int i = 0; i < 4; i++) System.out.println("  svc " + i + " [" + d2.services.get(i).name + "] key " + d2.services.get(i).lines.get(0));
    }
}
