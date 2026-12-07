import com.programstec.channeleditor.core.*;

import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.DataOutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * The Sunplus encoding check: the same names read the old way and the new way,
 * a byte-identical round trip, and a renamed channel written back in the file's own encoding.
 */
public class Db15Iso {
    public static void main(String[] a) throws Exception {
        String path = a[0];
        byte[] data = read(path);
        Db15.Doc doc = Db15.parse(data);
        System.out.println("file        " + new File(path).getName() + "  " + data.length + " bytes");
        System.out.println("encoding    " + doc.charset.name());

        Db15Db db = new Db15Db(doc);
        List<Channel> chans = db.loadChannels();
        System.out.println("channels    " + chans.size());

        System.out.println("before / after, first three names:");
        for (int i = 0; i < 3 && i < doc.tv.size(); i++) {
            byte[] rec = doc.tv.get(i);
            System.out.println("   old " + Db15.name(rec));
            System.out.println("   new " + Db15.name(rec, doc.charset));
        }

        System.out.println("as the app shows them (padding stripped):");
        for (int i = 0; i < 3 && i < chans.size(); i++) {
            System.out.println("   " + chans.get(i).name);
        }

        byte[] again = Db15.toBytes(Db15.parse(data));
        System.out.println("round trip  byte-identical: " + java.util.Arrays.equals(data, again));

        // rename one channel and read it back
        Channel first = null;
        for (Channel c : chans) { if (c.type == ChannelStore.TV) { first = c; break; } }
        String wanted = "قناة الاختبار";
        first.name = wanted;
        first.dirtyName = true;
        db.save(chans, new ArrayList<Long>());
        byte[] out = Db15.toBytes(doc);
        Db15.Doc back = Db15.parse(out);
        Db15Db db2 = new Db15Db(back);
        List<Channel> chans2 = db2.loadChannels();
        String stored = "";
        for (Channel c : chans2) if (c.id == first.id) { stored = c.name; break; }
        System.out.println("rename      wrote «" + wanted + "» stored «" + stored + "»  match: " + wanted.equals(stored));

        int same = 0, diff = 0;
        for (int i = 0; i < chans.size() && i < chans2.size(); i++) {
            if (chans.get(i).id == first.id) continue;
            if (chans.get(i).name.equals(chans2.get(i).name)) same++; else diff++;
        }
        System.out.println("others      unchanged: " + same + "  changed: " + diff);

        // the untouched bytes of the file: everything except the renamed record
        int recSize = back.channelSize;
        int nameAt = 24 + back.sats.size() * 36 + back.tps.size() * 36 + 2;
        int changed = 0;
        for (int i = 0; i < data.length; i++) {
            boolean inName = false;
            for (int k = 0; k < chans.size(); k++) {
                int at = nameAt + k * recSize;
                if (i >= at && i < at + 42) { inName = true; break; }
            }
            if (!inName && data[i] != out[i]) changed++;
        }
        System.out.println("bytes       outside the edited name that differ: " + changed);

        // the other encoding: the same names written as windows-1256 must be detected as such
        for (byte[] rec : doc.tv) {
            String n = Db15.name(rec, doc.charset);
            Db15.setName(rec, n, Db15.ARABIC);
        }
        for (byte[] rec : doc.radio) {
            String n = Db15.name(rec, doc.charset);
            Db15.setName(rec, n, Db15.ARABIC);
        }
        Db15.Doc cp = Db15.parse(Db15.toBytes(doc));
        System.out.println("control     a windows-1256 copy of the same file reads as: " + cp.charset.name());
        for (int i = 0; i < 2 && i < cp.tv.size(); i++) {
            System.out.println("   cp1256  " + Db15.name(cp.tv.get(i), cp.charset));
        }
    }

    private static byte[] read(String path) throws Exception {
        File f = new File(path);
        byte[] d = new byte[(int) f.length()];
        DataInputStream in = new DataInputStream(new FileInputStream(f));
        in.readFully(d);
        in.close();
        return d;
    }
}
