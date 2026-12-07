import com.programstec.channeleditor.core.*;

import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;

/** Counts, per db15 file, how many channel names carry kashida padding. */
public class Db15Pad {
    public static void main(String[] a) throws Exception {
        for (String path : a) {
            File f = new File(path);
            byte[] d = new byte[(int) f.length()];
            DataInputStream in = new DataInputStream(new FileInputStream(f));
            in.readFully(d);
            in.close();
            if (!Db15.looksLike(d)) continue;
            Db15.Doc doc = Db15.parse(d);
            int n = 0, padded = 0;
            for (byte[] rec : doc.tv) { n++; if (Db15.name(rec, doc.charset).indexOf('\u0640') >= 0) padded++; }
            for (byte[] rec : doc.radio) { n++; if (Db15.name(rec, doc.charset).indexOf('\u0640') >= 0) padded++; }
            System.out.println(path + "\t" + doc.charset.name() + "\t" + n + "\t" + padded);
        }
    }
}
