import com.programstec.channeleditor.core.*;

import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.util.List;

/** Opens a db15 file, reports its layout, and proves it writes back unchanged. */
public class Db15Check {
    public static void main(String[] a) throws Exception {
        for (String path : a) {
            File f = new File(path);
            byte[] d = new byte[(int) f.length()];
            DataInputStream in = new DataInputStream(new FileInputStream(f));
            in.readFully(d);
            in.close();
            System.out.println("== " + path);
            Db15.Doc doc;
            try {
                doc = Db15.parse(d);
            } catch (Exception e) {
                System.out.println("   FAILED: " + e.getMessage());
                continue;
            }
            byte[] back = Db15.toBytes(doc);
            boolean same = back.length == d.length;
            int diff = 0;
            if (same) for (int i = 0; i < d.length; i++) if (d[i] != back[i]) diff++;
            Db15Db db = new Db15Db(doc);
            List<Channel> chans = db.loadChannels();
            List<Transponder> tps = db.loadTransponders();
            System.out.println("   satellite record " + doc.satSize + " bytes, transponder record " + doc.tpSize + " bytes, channel record " + doc.channelSize
                    + " bytes, encoding " + doc.charset.name());
            System.out.println("   satellites " + db.loadSatellites().size() + ", transponders " + tps.size()
                    + ", channels " + chans.size());
            for (int i = 0; i < 3 && i < tps.size(); i++) {
                System.out.println("   tp " + tps.get(i).freq + " / " + tps.get(i).symbolRate);
            }
            for (int i = 0; i < 3 && i < chans.size(); i++) {
                System.out.println("   name " + chans.get(i).name);
            }
            System.out.println("   written back identical: " + (same && diff == 0) + (same ? " (" + diff + " bytes differ)" : ""));
            // rename the first channel and read it back
            if (!chans.isEmpty()) {
                Channel c = chans.get(0);
                byte[] rec = null;
                for (byte[] r : doc.tv) if (Db15.name(r, doc.charset).equals(c.name) && Db15.serviceId(r) == c.sid) { rec = r; break; }
                if (rec == null && !doc.tv.isEmpty()) rec = doc.tv.get(0);
                String test = "قناة الاختبار";
                boolean set = Db15.setName(rec, test, doc.charset);
                byte[] again = Db15.toBytes(doc);
                Db15.Doc re = Db15.parse(again);
                Db15Db db2 = new Db15Db(re);
                List<Channel> c2 = db2.loadChannels();
                System.out.println("   rename stored: " + set + ", reads back as " + c2.get(0).name
                        + ", channels after rename " + c2.size());
            }
        }
    }
}
