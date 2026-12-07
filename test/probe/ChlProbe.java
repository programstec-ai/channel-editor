import com.programstec.channeleditor.core.*;

import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Opens a Bego .chl file with the app's own reader and checks what it read:
 * the counts against the file's own index record, that every channel finds its
 * transponder and satellite, that every favourite entry resolves, and that no
 * name still carries tatweel.
 */
public class ChlProbe {

    public static void main(String[] a) throws Exception {
        for (String path : a) {
            System.out.println("==== " + new File(path).getName());
            byte[] data = read(path);
            System.out.println("bytes        " + data.length);
            System.out.println("looksLike    " + ChlDoc.looksLike(data));
            if (!ChlDoc.looksLike(data)) continue;
            ChlDoc doc = ChlDoc.parse(data);
            System.out.println("records      index=" + (doc.index != null ? 1 : 0)
                    + " sat=" + doc.sats.size() + " tp=" + doc.tps.size()
                    + " ch=" + doc.chans.size() + " fav=" + doc.favs.size());
            System.out.println("index says   Sat=" + doc.index.num("Sat") + " TP=" + doc.index.num("TP")
                    + " ChTV=" + doc.index.num("ChTV") + " CHRadio=" + doc.index.num("CHRadio")
                    + " FAV=" + doc.index.num("FAV"));

            ChlDb db = new ChlDb(doc);
            List<Satellite> sats = db.loadSatellites();
            List<Transponder> tps = db.loadTransponders();
            List<Channel> chans = db.loadChannels();
            List<String> favNames = db.loadFavoriteNames();

            int tv = 0, radio = 0, enc = 0, locked = 0, skipped = 0, favAny = 0;
            int noTp = 0, noSat = 0, noSid = 0, noAudio = 0, padded = 0, maxBytes = 0;
            for (Channel c : chans) {
                if (c.type == ChannelStore.TV) tv++;
                else radio++;
                if (c.cas != 0) enc++;
                if (c.lock != 0) locked++;
                if (c.skip != 0) skipped++;
                if (c.fav != 0) favAny++;
                if (c.tpId == 0) noTp++;
                if (c.satId == 0) noSat++;
                if (c.sid == Channel.NO_ID) noSid++;
                if (c.audioPid == Channel.NO_ID) noAudio++;
                if (Pad.padded(c.name)) padded++;
                int b = c.name.getBytes("UTF-8").length;
                if (b > maxBytes) maxBytes = b;
            }
            System.out.println("read         sats=" + sats.size() + " tps=" + tps.size()
                    + " chans=" + chans.size() + " TV=" + tv + " Radio=" + radio);
            System.out.println("flags        encrypted=" + enc + " locked=" + locked
                    + " skipped=" + skipped + " inAFavourite=" + favAny);
            System.out.println("broken refs  noTransponder=" + noTp + " noSatellite=" + noSat
                    + " noSid=" + noSid + " noAudio=" + noAudio);
            System.out.println("names        paddedLeft=" + padded + " longest=" + maxBytes + " bytes");

            System.out.println("satellites   " + sats.size());
            for (int i = 0; i < sats.size() && i < 6; i++) {
                Satellite s = sats.get(i);
                System.out.println("   " + s.id + " " + s.name + "  pos=" + s.posTenths
                        + (s.hasPosition() ? " (" + (s.posTenths / 10.0) + "E)" : ""));
            }

            System.out.println("favourites   " + favNames.size());
            int unresolved = 0, listed = 0;
            for (int g = 1; g <= favNames.size(); g++) {
                List<Long> order = db.loadFavouriteOrder(g);
                listed += order.size();
                Set<Long> ids = new HashSet<Long>();
                for (Channel c : chans) ids.add(c.id);
                for (Long id : order) if (!ids.contains(id)) unresolved++;
                if (g <= 4) System.out.println("   " + g + " " + favNames.get(g - 1) + " -> " + order.size() + " channels");
            }
            System.out.println("fav totals   listed=" + listed + " unresolved=" + unresolved);

            System.out.println("first chans  ");
            for (int i = 0; i < chans.size() && i < 5; i++) {
                Channel c = chans.get(i);
                System.out.println("   " + c.id + " " + (c.type == ChannelStore.TV ? "TV " : "RD ")
                        + "sat=" + c.satId + " tp=" + c.tpId + " sid=" + c.sid
                        + " v=" + c.videoPid + " a=" + c.audioPid + " | " + c.name);
            }
            System.out.println("read-only    save refuses: " + refuses(db, chans));
        }
    }

    private static String refuses(ChlDb db, List<Channel> chans) {
        try {
            db.save(chans, new ArrayList<Long>());
            return "NO - IT WROTE";
        } catch (UnsupportedOperationException e) {
            return "yes";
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
