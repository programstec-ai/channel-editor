import com.programstec.channeleditor.core.*;
import com.programstec.channeleditor.test.JdbcSql;
import java.io.*;
import java.util.*;

/** Writes a padded name into a copy of a box file and reads it back. */
public class PadProbe {
    public static void main(String[] a) throws Exception {
        String src = a[0], copy = a[1];
        byte[] d = new byte[(int) new File(src).length()];
        DataInputStream in = new DataInputStream(new FileInputStream(src));
        in.readFully(d); in.close();
        DataOutputStream out = new DataOutputStream(new FileOutputStream(copy));
        out.write(d); out.close();
        String padded = "\u0002الـــــتجـــريبـــي";
        SqlBoxDb db = new SqlBoxDb(new JdbcSql(copy));
        List<Channel> all = db.loadChannels();
        Channel first = null;
        for (Channel c : all) if (c.type == ChannelStore.TV) { first = c; break; }
        first.name = padded; first.dirtyName = true;
        db.save(all, new ArrayList<Long>());
        db.close();
        SqlBoxDb back = new SqlBoxDb(new JdbcSql(copy));
        for (Channel c : back.loadChannels()) {
            if (c.id == first.id) {
                System.out.println("wrote  " + padded);
                System.out.println("stored " + c.name);
                System.out.println("plain  " + "التجريبي");
                break;
            }
        }
        back.close();
    }
}
