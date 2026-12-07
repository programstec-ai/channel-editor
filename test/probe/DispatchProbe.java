import com.programstec.channeleditor.core.*;

import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;

/** Which readers claim a file: the new CHL test must not take any file the others own. */
public class DispatchProbe {
    public static void main(String[] a) throws Exception {
        System.out.printf("%-28s %-8s %-8s %-8s %-8s %-8s %-8s%n",
                "file", "CHL", "XML", "SQLBOX", "TWIN", "DB15", "ENIGMA");
        for (String path : a) {
            byte[] d = read(path);
            System.out.printf("%-28s %-8s %-8s %-8s %-8s %-8s %-8s%n",
                    new File(path).getName(), ChlDoc.looksLike(d), XmlBoxDb.looksLike(d),
                    SqlBoxDb.looksLike(d), TwinDb.looksLike(d), Db15.looksLike(d), Enigma.looksLike(d));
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
