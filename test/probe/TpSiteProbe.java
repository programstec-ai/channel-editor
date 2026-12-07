import com.programstec.channeleditor.core.tp.*;
import java.io.*;
import java.nio.file.*;

public class TpSiteProbe {
    public static void main(String[] a) throws Exception {
        for (int i = 0; i < a.length; i += 3) {
            String file = a[i], pos = a[i+1], name = a[i+2];
            byte[] data = Files.readAllBytes(Paths.get(file));
            int tenths = parsePos(pos);
            TpList list = SiteTpSource.parsePage(data, tenths, name);
            int n = list == null ? -1 : list.entries.size();
            System.out.println(file + "  bytes=" + data.length + "  chars=" + new String(data, TpXml.UTF8).length()
                    + "  entries=" + n);
            if (list != null && !list.entries.isEmpty()) {
                for (int k = 0; k < Math.min(3, list.entries.size()); k++) {
                    TpEntry e = list.entries.get(k);
                    System.out.println("    " + e.freqMHz + " " + e.polar + " " + e.srKsym);
                }
            }
        }
        // our own list
        byte[] xml = Files.readAllBytes(Paths.get("/tmp/tplist.xml"));
        TpList own = TpXml.parse(xml, 0);
        int count = 0;
        for (TpEntry e : own.entries) count++;
        System.out.println("own list: bytes=" + xml.length + " entries=" + count);
        int nilesat = 0;
        for (TpEntry e : own.entries) if (e.posTenths == -70) nilesat++;
        System.out.println("own list Nilesat 7W entries=" + nilesat);
    }

    static int parsePos(String p) {
        boolean west = p.endsWith("W");
        String t = p.substring(0, p.length() - 1);
        int tenths = (int) Math.round(Double.parseDouble(t) * 10);
        return west ? -tenths : tenths;
    }
}
