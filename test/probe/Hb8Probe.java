import com.programstec.channeleditor.core.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;

public class Hb8Probe {
    public static void main(String[] a) throws Exception {
        byte[] file = Files.readAllBytes(Paths.get(a[0]));
        System.out.println("looks like hb8: " + Hb8.looksLike(file));
        byte[] raw = Hb8.decode(file);
        Hb8.Doc doc = Hb8.Doc.parse(raw);
        byte[] again = doc.serialize();
        System.out.println("raw " + raw.length + " reserialized " + again.length + " identical " + Arrays.equals(raw, again));
        Hb8Db db = new Hb8Db(doc);
        List<Satellite> sats = db.loadSatellites();
        List<Transponder> tps = db.loadTransponders();
        List<Channel> chs = db.loadChannels();
        int tv = 0, radio = 0, enc = 0, fav = 0;
        for (Channel c : chs) { if (c.type == 0) tv++; else radio++; if (c.cas == 1) enc++; if (c.fav != 0) fav++; }
        System.out.println("sats " + sats.size() + " tps " + tps.size() + " chs " + chs.size() + " tv " + tv + " radio " + radio + " enc " + enc + " fav " + fav);
        System.out.println("first sat " + sats.get(0).name + " first ch " + chs.get(0).name + " idx " + chs.get(0).idx + " tp " + chs.get(0).tpId);
        // round trip with no change through the db
        ChannelStore store = new ChannelStore();
        store.load(db);
        db.save(new ArrayList<Channel>(), new ArrayList<Long>());   // no-op save
        byte[] afterNoop = doc.serialize();
        System.out.println("no-op save identical " + Arrays.equals(raw, afterNoop));
        // a real edit: rename one, delete one, move one
        ChannelStore s2 = new ChannelStore();
        Hb8.Doc doc2 = Hb8.Doc.parse(raw);
        Hb8Db db2 = new Hb8Db(doc2);
        s2.load(db2);
        List<Channel> tvl = s2.all(ChannelStore.TV);
        s2.rename(tvl.get(5), "قناة تجريبية");
        List<Channel> one = new ArrayList<Channel>();
        one.add(tvl.get(7));
        s2.delete(one);
        List<Channel> mv = new ArrayList<Channel>();
        mv.add(tvl.get(20));
        MoveResult mr = s2.moveToPosition(tvl, mv, 2);
        s2.flush(db2);
        byte[] edited = doc2.serialize();
        Hb8.Doc check = Hb8.Doc.parse(edited);
        Hb8Db db3 = new Hb8Db(check);
        ChannelStore s3 = new ChannelStore();
        s3.load(db3);
        List<Channel> after = s3.all(ChannelStore.TV);
        System.out.println("edited re-parses: records " + check.recs.size() + " channels " + s3.size());
        System.out.println("renamed survived: " + after.get(5).name);
        System.out.println("count " + tvl.size() + " -> " + after.size() + " move " + mr.status);
        byte[] recompressed = Hb8.encode(edited);
        System.out.println("recompressed " + recompressed.length + " decodes back " + Arrays.equals(Hb8.decode(recompressed), edited));
    }
}
