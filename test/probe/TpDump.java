import com.programstec.channeleditor.core.tp.*;
import java.io.*;
import java.nio.file.*;

public class TpDump {
    public static void main(String[] a) throws Exception {
        byte[] data = Files.readAllBytes(Paths.get(a[0]));
        TpList list = SiteTpSource.parsePage(data, 0, "x");
        for (TpEntry e : list.entries) System.out.println(e.freqMHz + " " + e.polar + " " + e.srKsym);
    }
}
