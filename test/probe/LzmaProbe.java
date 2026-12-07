import com.programstec.channeleditor.core.Lzma;
import java.io.*;
import java.nio.file.*;

public class LzmaProbe {
    public static void main(String[] a) throws Exception {
        if (a[0].equals("decode")) {
            Lzma.DEBUG = a.length > 3 && a[3].equals("debug");
            byte[] in = Files.readAllBytes(Paths.get(a[1]));
            byte[] out = Lzma.decodeAlone(in);
            Files.write(Paths.get(a[2]), out);
            System.out.println("decoded " + in.length + " -> " + out.length);
        } else if (a[0].equals("encode")) {
            byte[] in = Files.readAllBytes(Paths.get(a[1]));
            byte[] out = Lzma.encodeAlone(in);
            Files.write(Paths.get(a[2]), out);
            System.out.println("encoded " + in.length + " -> " + out.length);
        } else if (a[0].equals("decodeN")) {
            int n = Integer.parseInt(a[3]);
            Lzma.DEBUG = a.length > 4 && a[4].equals("debug");
            byte[] in = Files.readAllBytes(Paths.get(a[1]));
            byte[] out = Lzma.decodePrefix(in, n);
            Files.write(Paths.get(a[2]), out);
            System.out.println("decoded prefix " + out.length);
        }
    }
}
