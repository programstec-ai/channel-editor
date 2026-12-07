import com.programstec.channeleditor.core.*;
import com.programstec.channeleditor.test.JdbcChannelDb;
import com.programstec.channeleditor.test.JdbcSql;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.Charset;
import java.util.List;

/** One edit round trip through every format the editor opens, on a real file. */
public class FormatProbe {
    static int pass = 0, fail = 0;
    static final String ARABIC = "قناة عربية";
    static final Charset UTF8 = Charset.forName("UTF-8");

    static void check(String what, boolean ok, String detail) {
        if (ok) { pass++; System.out.println("  PASS  " + what); }
        else { fail++; System.out.println("  FAIL  " + what + "  -> " + detail); }
    }

    public static void main(String[] a) throws Exception {
        for (int i = 0; i < a.length; i++) {
            String kind = a[i];
            String path = a[++i];
            System.out.println("== " + kind + "  " + path);
            try {
                if ("nsvc".equals(kind)) sqlite(path, NameField.icon(), 0);
                else if ("ngz".equals(kind)) ngz(path);
                else if ("sqlbox".equals(kind)) sqlite(path, NameField.text(), 1);
                else if ("twindb".equals(kind)) sqlite(path, NameField.text(), 2);
                else if ("db15".equals(kind)) db15(path);
                else if ("enigma".equals(kind)) enigma(path);
                else if ("hb8".equals(kind)) hb8(path);
                else if ("xml".equals(kind)) xml(path);
                else System.out.println("  unknown kind");
            } catch (Throwable t) {
                fail++;
                System.out.println("  FAIL  " + kind + " threw " + t);
            }
        }
        System.out.println("RESULT pass=" + pass + " fail=" + fail);
    }

    // ------------------------------------------------------------ helpers

    static Channel firstNamed(List<Channel> list) {
        for (Channel c : list) if (c.type == ChannelStore.TV && c.name != null && c.name.trim().length() > 0) return c;
        return list.isEmpty() ? null : list.get(0);
    }

    static List<Channel> every(ChannelStore store) {
        List<Channel> all = new java.util.ArrayList<Channel>();
        all.addAll(store.all(ChannelStore.TV));
        all.addAll(store.all(ChannelStore.RADIO));
        return all;
    }

    static Channel byId(List<Channel> list, long id) {
        for (Channel c : list) if (c.id == id) return c;
        return null;
    }

    static void editAndCheck(String label, ChannelStore store, ChannelDb db, Channel target) {
        String before = target.name;
        boolean renamed = store.rename(target, ARABIC);
        check(label + ": rename accepted", renamed, "refused");
        store.flush(db);
        check(label + ": name written into the model", ARABIC.equals(target.name), "got " + target.name);
        System.out.println("    (" + before + " -> " + target.name + ")");
    }

    // ------------------------------------------------------------ formats

    static void sqlite(String path, NameField field, int flavour) throws Exception {
        File copy = new File("/tmp/probe-" + flavour + ".bin");
        write(copy, read(new File(path)));
        ChannelStore store = new ChannelStore();
        store.nameField = field;
        ChannelDb db;
        if (flavour == 0) db = new JdbcChannelDb(copy.getAbsolutePath());
        else if (flavour == 1) db = new SqlBoxDb(new JdbcSql(copy.getAbsolutePath()));
        else db = new TwinDb(new JdbcSql(copy.getAbsolutePath()));
        store.load(db);
        int n = store.size();
        Channel target = firstNamed(store.all(ChannelStore.TV));
        long id = target.id;
        editAndCheck(path, store, db, target);
        db.save(every(store), new java.util.ArrayList<Long>());
        db.close();

        ChannelDb back = flavour == 0 ? new JdbcChannelDb(copy.getAbsolutePath())
                : flavour == 1 ? new SqlBoxDb(new JdbcSql(copy.getAbsolutePath()))
                : new TwinDb(new JdbcSql(copy.getAbsolutePath()));
        List<Channel> reloaded = back.loadChannels();
        check(path + ": channel count kept", reloaded.size() == n, reloaded.size() + " of " + n);
        Channel again = byId(reloaded, id);
        check(path + ": arabic name survives a reload",
                again != null && ARABIC.equals(again.name), again == null ? "channel gone" : "got " + again.name);
        back.close();
    }

    static void ngz(String path) throws Exception {
        byte[] gz = read(new File(path));
        File db = new File("/tmp/probe-ngz-service.db");
        write(db, Ngz.extractDb(gz));
        ChannelStore store = new ChannelStore();
        store.nameField = NameField.icon();
        JdbcChannelDb cdb = new JdbcChannelDb(db.getAbsolutePath());
        store.load(cdb);
        int n = store.size();
        Channel target = firstNamed(store.all(ChannelStore.TV));
        long id = target.id;
        editAndCheck(path, store, cdb, target);
        cdb.save(every(store), new java.util.ArrayList<Long>());
        cdb.close();
        byte[] dbBytes = read(db);
        byte[] regz = Ngz.repack(gz, dbBytes);
        check(path + ": still gzip", Ngz.isGzip(regz), "not gzip");
        File db2 = new File("/tmp/probe-ngz-service2.db");
        write(db2, Ngz.extractDb(regz));
        JdbcChannelDb back = new JdbcChannelDb(db2.getAbsolutePath());
        List<Channel> reloaded = back.loadChannels();
        check(path + ": channel count kept", reloaded.size() == n, reloaded.size() + " of " + n);
        Channel again = byId(reloaded, id);
        check(path + ": arabic name survives a reload",
                again != null && ARABIC.equals(again.name), again == null ? "channel gone" : "got " + again.name);
        back.close();
    }

    static void db15(String path) throws Exception {
        byte[] raw = read(new File(path));
        Db15.Doc doc = Db15.parse(raw);
        Db15Db db = new Db15Db(doc);
        ChannelStore store = new ChannelStore();
        store.nameField = NameField.sunplus();
        store.load(db);
        int n = store.size();
        Channel target = firstNamed(store.all(ChannelStore.TV));
        long id = target.id;
        editAndCheck(path, store, db, target);
        db.save(every(store), new java.util.ArrayList<Long>());
        byte[] out = Db15.toBytes(doc);
        check(path + ": file size unchanged", out.length == raw.length, out.length + " of " + raw.length);
        Db15.Doc back = Db15.parse(out);
        Db15Db backDb = new Db15Db(back);
        List<Channel> reloaded = backDb.loadChannels();
        check(path + ": channel count kept", reloaded.size() == n, reloaded.size() + " of " + n);
        Channel again = byId(reloaded, id);
        check(path + ": arabic name survives a reload",
                again != null && ARABIC.equals(again.name), again == null ? "channel gone" : "got " + again.name);
        // an arabic name longer than the icon field takes, which the icon rule would have refused
        String longName = "قناة عربية طويلة الاسم جدا";
        Channel live = byId(every(store), id);
        boolean longOk = store.rename(live, longName);
        check(path + ": a 26 letter arabic name is accepted", longOk, "refused");
        db.save(every(store), new java.util.ArrayList<Long>());
        Db15Db third = new Db15Db(Db15.parse(Db15.toBytes(doc)));
        Channel after = byId(third.loadChannels(), id);
        check(path + ": the long arabic name survives a reload",
                after != null && longName.equals(after.name), after == null ? "gone" : "got " + after.name);
    }

    static void enigma(String path) throws Exception {
        byte[] raw = read(new File(path));
        Enigma.Doc doc = Enigma.parse(raw);
        EnigmaDb db = new EnigmaDb(doc);
        ChannelStore store = new ChannelStore();
        store.nameField = NameField.enigma();
        store.load(db);
        int n = store.size();
        Channel target = firstNamed(store.all(ChannelStore.TV));
        long id = target.id;
        editAndCheck(path, store, db, target);
        db.save(every(store), new java.util.ArrayList<Long>());
        byte[] out = Enigma.toBytes(doc);
        Enigma.Doc back = Enigma.parse(out);
        List<Channel> reloaded = new EnigmaDb(back).loadChannels();
        check(path + ": channel count kept", reloaded.size() == n, reloaded.size() + " of " + n);
        Channel again = byId(reloaded, id);
        check(path + ": arabic name survives a reload",
                again != null && ARABIC.equals(again.name), again == null ? "channel gone" : "got " + again.name);
        String longName = "قناة عربية طويلة الاسم جدا";
        Channel live = byId(every(store), id);
        check(path + ": a 26 letter arabic name is accepted", store.rename(live, longName), "refused");
        db.save(every(store), new java.util.ArrayList<Long>());
        Channel after = byId(new EnigmaDb(Enigma.parse(Enigma.toBytes(doc))).loadChannels(), id);
        check(path + ": the long arabic name survives a reload",
                after != null && longName.equals(after.name), after == null ? "gone" : "got " + after.name);
    }

    static void hb8(String path) throws Exception {
        byte[] raw = read(new File(path));
        Hb8.Doc doc = Hb8.Doc.parse(Hb8.decode(raw));
        Hb8Db db = new Hb8Db(doc);
        ChannelStore store = new ChannelStore();
        store.nameField = NameField.helloBox();
        store.load(db);
        int n = store.size();
        Channel target = firstNamed(store.all(ChannelStore.TV));
        long id = target.id;
        editAndCheck(path, store, db, target);
        db.save(every(store), new java.util.ArrayList<Long>());
        byte[] packed = Hb8.encode(doc.serialize());
        Hb8.Doc back = Hb8.Doc.parse(Hb8.decode(packed));
        List<Channel> reloaded = new Hb8Db(back).loadChannels();
        check(path + ": channel count kept", reloaded.size() == n, reloaded.size() + " of " + n);
        Channel again = byId(reloaded, id);
        check(path + ": arabic name survives a reload",
                again != null && ARABIC.equals(again.name), again == null ? "channel gone" : "got " + again.name);
    }

    static void xml(String path) throws Exception {
        byte[] raw = read(new File(path));
        XmlBoxDb db = XmlBoxDb.parse(raw);
        ChannelStore store = new ChannelStore();
        store.nameField = NameField.text();
        store.load(db);
        int n = store.size();
        Channel target = firstNamed(store.all(ChannelStore.TV));
        long id = target.id;
        editAndCheck(path, store, db, target);
        db.save(every(store), new java.util.ArrayList<Long>());
        byte[] out = db.toBytes();
        XmlBoxDb back = XmlBoxDb.parse(out);
        List<Channel> reloaded = back.loadChannels();
        check(path + ": channel count kept", reloaded.size() == n, reloaded.size() + " of " + n);
        Channel again = byId(reloaded, id);
        check(path + ": arabic name survives a reload",
                again != null && ARABIC.equals(again.name), again == null ? "channel gone" : "got " + again.name);
    }

    static byte[] read(File f) throws Exception {
        FileInputStream in = new FileInputStream(f);
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[65536];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        in.close();
        return out.toByteArray();
    }

    static void write(File f, byte[] data) throws Exception {
        FileOutputStream out = new FileOutputStream(f);
        out.write(data);
        out.close();
    }
}
