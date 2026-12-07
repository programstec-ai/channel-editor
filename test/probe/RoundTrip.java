import com.programstec.channeleditor.core.*;
import java.io.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.sql.*;
import java.util.*;

/** Mirrors what the phone does to the name column of a real iCon file, on a copy. */
public class RoundTrip {
    static byte[] read(String p) throws IOException { return Files.readAllBytes(Paths.get(p)); }
    static void write(String p, byte[] b) throws IOException { Files.write(Paths.get(p), b); }
    static String sha(byte[] b) throws Exception {
        MessageDigest m = MessageDigest.getInstance("SHA-256");
        StringBuilder s = new StringBuilder();
        for (byte x : m.digest(b)) s.append(String.format("%02x", x));
        return s.toString();
    }
    static int fails = 0;
    static void ok(boolean c, String what) { System.out.println((c ? "OK   " : "FAIL ") + what); if (!c) fails++; }
    static Connection open(String p) throws SQLException { return DriverManager.getConnection("jdbc:sqlite:" + p); }

    public static void main(String[] a) throws Exception {
        Class.forName("org.sqlite.JDBC");
        String src = a[0], work = a[1], dictPath = a[2];
        boolean gz = src.endsWith(".ngz");
        byte[] orig = read(src);
        String origSha = sha(orig);
        ok(Arrays.equals(orig, read(work)), "the working copy starts identical to the original");

        String dbPath = gz ? work + ".db" : work;
        if (gz) { ok(Ngz.isGzip(orig), "the original is gzip"); write(dbPath, Ngz.extractDb(orig)); }

        ArabicDict dict = ArabicDict.parse(new String(read(dictPath), "UTF-8"));
        System.out.println("dictionary entries: " + dict.size());

        Connection db = open(dbPath);
        List<Channel> chans = new ArrayList<Channel>();
        int badRound = 0, over32 = 0, maxText = 0, latin = 0, arabicIn = 0;
        Statement st = db.createStatement();
        ResultSet rs = st.executeQuery("select id, svc_type, svc_idx, cast(svc_name as blob) from _svcInfo order by id");
        while (rs.next()) {
            Channel c = new Channel();
            c.id = rs.getLong(1);
            c.type = rs.getInt(2);
            c.idx = rs.getInt(3);
            c.rawName = rs.getBytes(4);
            if (c.rawName == null) c.rawName = new byte[0];
            c.name = DvbText.decode(c.rawName);
            chans.add(c);
            if (c.rawName.length > 1) {
                int t = c.rawName.length - 1;
                maxText = Math.max(maxText, t);
                if (t > 32) over32++;
                if (c.rawName[0] == DvbText.PREFIX_UTF8) arabicIn++; else latin++;
                if (!Arrays.equals(DvbText.encode(c.name), c.rawName)) {
                    if (badRound < 3) System.out.println("  round-trip differs: " + Arrays.toString(c.rawName) + " -> " + Arrays.toString(DvbText.encode(c.name)));
                    badRound++;
                }
            }
        }
        rs.close();
        int before = chans.size();
        System.out.println("rows: " + before + "  longest name field: " + maxText + " text bytes  over 32: " + over32
                + "  Arabic-marked in: " + arabicIn + "  Latin: " + latin);
        ok(over32 == 0, "the original holds no name over 32 text bytes");
        System.out.println("note: " + badRound + " original names would not re-encode to their own bytes (marker bytes other than 0x05/0x15, spaces, other charsets); the app never rewrites those.");

        List<Arabize.Proposal> props = Arabize.run(chans, dict);
        Map<String, Integer> bySource = new TreeMap<String, Integer>();
        for (Arabize.Proposal p : props) {
            String k = p.source.name();
            Integer n = bySource.get(k);
            bySource.put(k, n == null ? 1 : n + 1);
        }
        int applied = Arabize.apply(props);
        System.out.println("proposals by source: " + bySource);
        System.out.println("names written: " + applied);

        PreparedStatement up = db.prepareStatement("update _svcInfo set svc_name=?, svc_is_renamed=? where id=?");
        for (Channel c : chans) {
            if (!c.isDirty() || !c.dirtyName) continue;
            up.setString(1, new String(c.rawName, "UTF-8"));
            up.setInt(2, c.renamed);
            up.setLong(3, c.id);
            up.executeUpdate();
        }
        up.close();
        st.close();
        db.close();

        Connection chk = open(dbPath);
        Statement cs = chk.createStatement();
        ResultSet ic = cs.executeQuery("pragma integrity_check");
        ok(ic.next() && "ok".equalsIgnoreCase(ic.getString(1)), "integrity_check ok");
        ic.close();
        ResultSet cnt = cs.executeQuery("select count(*) from _svcInfo");
        int after = cnt.next() ? cnt.getInt(1) : -1;
        cnt.close();
        ok(after == before, "row count unchanged: " + after);
        ResultSet back = cs.executeQuery("select id, cast(svc_name as blob) from _svcInfo order by id");
        Map<Long, byte[]> got = new HashMap<Long, byte[]>();
        while (back.next()) got.put(back.getLong(1), back.getBytes(2));
        back.close();
        cs.close();
        chk.close();

        int mismatched = 0, over = 0, markers = 0, untouchedChanged = 0, changed = 0;
        List<String> samples = new ArrayList<String>();
        for (Channel c : chans) {
            byte[] g = got.get(c.id);
            if (g == null) g = new byte[0];
            if (!c.dirtyName) { if (!Arrays.equals(g, c.rawName)) untouchedChanged++; continue; }
            changed++;
            if (!Arrays.equals(g, c.rawName)) mismatched++;
            if (g.length > 0 && g[0] != DvbText.PREFIX_LATIN && g[0] != DvbText.PREFIX_UTF8) markers++;
            if (g.length - 1 > 32) over++;
            if (samples.size() < 4 && g.length > 0 && g[0] == DvbText.PREFIX_UTF8) samples.add(DvbText.decode(g));
        }
        ok(untouchedChanged == 0, "names the app did not touch are byte-identical (" + untouchedChanged + " changed)");
        ok(mismatched == 0, "every written name is what the app intended (" + mismatched + " of " + changed + " differ)");
        ok(over == 0, "no written name over 32 text bytes (" + over + " bad)");
        ok(markers == 0, "every marker is 0x05 or 0x15 (" + markers + " bad)");
        for (String s : samples) System.out.println("  arabic sample: " + s);

        if (gz) {
            byte[] dbBytes = read(dbPath);
            byte[] repacked = Ngz.repack(orig, dbBytes);
            ok(Ngz.isGzip(repacked), "the repacked .ngz is still gzip");
            byte[] inner = Ngz.extractDb(repacked);
            ok(inner.length == dbBytes.length && Arrays.equals(inner, dbBytes), "the repacked .ngz carries the new db");
            write(work, repacked);
        }
        ok(sha(read(src)).equals(origSha), "the original file is untouched: " + origSha.substring(0, 16) + "…");
        byte[] out = read(work);
        System.out.println("result: " + out.length + " bytes  sha256 " + sha(out));
        System.out.println(fails == 0 ? "ALL CHECKS PASSED" : (fails + " CHECKS FAILED"));
    }
}
