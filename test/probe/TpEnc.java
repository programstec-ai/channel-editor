import com.programstec.channeleditor.core.*;
import java.nio.charset.Charset;

/** What a handful of raw name byte strings look like under each legacy table. */
public class TpEnc {
    static void show(String hex) {
        String[] h = hex.trim().split("\\s+");
        byte[] b = new byte[h.length];
        for (int i = 0; i < h.length; i++) b[i] = (byte) Integer.parseInt(h[i], 16);
        System.out.println("raw    " + hex.trim());
        System.out.println("latin1 " + new String(b, Charset.forName("ISO-8859-1")));
        System.out.println("8859-9 " + new String(b, Charset.forName("ISO-8859-9")));
        System.out.println("8859-6 " + new String(b, Charset.forName("ISO-8859-6")));
        System.out.println("8859-7 " + new String(b, Charset.forName("ISO-8859-7")));
        System.out.println("decode " + DvbText.decode(b));
        System.out.println();
    }
    public static void main(String[] a) {
        show("CF CB D5 CC D0 C9 C1 CA CF D3 20 53 4C 20 50 61 73 73");
        show("CA F1 DE F4 E7 20 CD DD E1 20 D4 E7 EB E5 FC F1 E1 F3 E7");
        show("DE D6 CD DD CE C5 20 CB C5 D9 CD");
        show("C5 CB CF D4 DE D2");
    }
}
