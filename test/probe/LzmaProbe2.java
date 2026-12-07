import com.programstec.channeleditor.core.Lzma;
import java.nio.file.*;
public class LzmaProbe2 {
    public static void main(String[] a) throws Exception {
        byte[] in = Files.readAllBytes(Paths.get(a[0]));
        int n = Integer.parseInt(a[1]);
        byte[] out = Lzma.decodeStream(in, 13, n, 3, 0, 2, 1<<14);
        Files.write(Paths.get(a[2]), out);
        System.out.println("decoded " + out.length);
    }
}
