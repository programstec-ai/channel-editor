import com.programstec.channeleditor.core.*;

import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.util.List;

/** Hex of the first channel name fields, to see how the bytes are laid out. */
public class Db15Hex {
    public static void main(String[] a) throws Exception {
        File f = new File(a[0]);
        byte[] d = new byte[(int) f.length()];
        DataInputStream in = new DataInputStream(new FileInputStream(f));
        in.readFully(d);
        in.close();
        Db15.Doc doc = Db15.parse(d);
        System.out.println("charset " + doc.charset.name());
        Db15Db db = new Db15Db(doc);
        List<Channel> chans = db.loadChannels();
        int n = Integer.parseInt(a.length > 1 ? a[1] : "6");
        for (int i = 0; i < n && i < chans.size(); i++) {
            Channel c = chans.get(i);
            StringBuilder sb = new StringBuilder();
            for (byte b : c.rawName) sb.append(String.format("%02x ", b));
            System.out.println("[" + c.name + "]  " + sb);
        }
    }
}
