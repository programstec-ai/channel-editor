import com.programstec.channeleditor.core.*;

import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Every channel of a db15 file as: file, frequency MHz, SID, name. */
public class Db15Join {
    public static void main(String[] a) throws Exception {
        for (String path : a) {
            File f = new File(path);
            byte[] d = new byte[(int) f.length()];
            DataInputStream in = new DataInputStream(new FileInputStream(f));
            in.readFully(d);
            in.close();
            if (!Db15.looksLike(d)) { System.err.println("not db15: " + path); continue; }
            Db15Db db = new Db15Db(Db15.parse(d));
            Map<Integer, Transponder> tps = new HashMap<Integer, Transponder>();
            for (Transponder t : db.loadTransponders()) tps.put(t.id, t);
            for (Channel c : db.loadChannels()) {
                Transponder t = tps.get(c.tpId);
                System.out.println(path + "\t" + (t == null ? 0 : t.freq) + "\t" + c.sid + "\t" + c.name);
            }
        }
    }
}
