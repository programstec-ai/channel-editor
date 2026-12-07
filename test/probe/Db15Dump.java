import com.programstec.channeleditor.core.*;

import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.util.List;

/** Dumps the channel names of a db15 file: position, type, sid, name. */
public class Db15Dump {
    public static void main(String[] a) throws Exception {
        for (String path : a) {
            File f = new File(path);
            byte[] d = new byte[(int) f.length()];
            DataInputStream in = new DataInputStream(new FileInputStream(f));
            in.readFully(d);
            in.close();
            System.out.println("==== " + path + " " + d.length + " db15=" + Db15.looksLike(d));
            if (!Db15.looksLike(d)) continue;
            Db15Db db = new Db15Db(Db15.parse(d));
            List<Channel> chans = db.loadChannels();
            System.out.println("sats=" + db.loadSatellites().size() + " tps=" + db.loadTransponders().size()
                    + " chans=" + chans.size());
            for (Channel c : chans) {
                System.out.println((c.type == ChannelStore.TV ? "TV" : "RD") + "\t" + c.idx + "\t"
                        + c.sid + "\t" + Pad.strip(c.name));
            }
        }
    }
}
