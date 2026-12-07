import com.programstec.channeleditor.core.*;
import com.programstec.channeleditor.test.JdbcSql;
import java.io.*;
import java.util.*;

public class FavProbe {
    public static void main(String[] a) throws Exception {
        byte[] raw = read(new File(a[0]));
        File copy = new File("/tmp/favprobe.bin");
        write(copy, raw);
        TwinDb db = new TwinDb(new JdbcSql(copy.getAbsolutePath()));
        List<Channel> chans = db.loadChannels();
        // put three channels into group 1
        List<Long> ids = new ArrayList<Long>();
        for (Channel c : chans) { if (ids.size() >= 3) break; if (c.type == ChannelStore.TV) { c.fav |= 1; c.dirtyFav = true; ids.add(c.id); } }
        db.save(chans, new ArrayList<Long>());
        TwinDb back = new TwinDb(new JdbcSql(copy.getAbsolutePath()));
        List<Channel> again = back.loadChannels();
        int inGroup = 0;
        for (Channel c : again) if ((c.fav & 1) != 0) inGroup++;
        System.out.println(inGroup == 3 ? "PASS  favourites written" : "FAIL  favourites " + inGroup);
        List<Long> order = back.loadFavouriteOrder(0);
        System.out.println(order.size() == 3 ? "PASS  order read back " + order : "FAIL  order " + order);
        Collections.reverse(order);
        back.setFavouriteOrder(0, order);
        TwinDb third = new TwinDb(new JdbcSql(copy.getAbsolutePath()));
        List<Long> after = third.loadFavouriteOrder(0);
        System.out.println(after.equals(order) ? "PASS  new order kept " + after : "FAIL  order after " + after + " wanted " + order);
    }
    static byte[] read(File f) throws Exception { FileInputStream in=new FileInputStream(f); ByteArrayOutputStream o=new ByteArrayOutputStream(); byte[] b=new byte[65536]; int n; while((n=in.read(b))>0)o.write(b,0,n); in.close(); return o.toByteArray(); }
    static void write(File f, byte[] d) throws Exception { FileOutputStream o=new FileOutputStream(f); o.write(d); o.close(); }
}
