package com.programstec.channeleditor.android;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;

import com.programstec.channeleditor.core.ChannelDb;
import com.programstec.channeleditor.core.ChlDb;
import com.programstec.channeleditor.core.ChlDoc;
import com.programstec.channeleditor.core.ChlWriter;
import com.programstec.channeleditor.core.Db15;
import com.programstec.channeleditor.core.Db15Db;
import com.programstec.channeleditor.core.Enigma;
import com.programstec.channeleditor.core.EnigmaDb;
import com.programstec.channeleditor.core.Hb8;
import com.programstec.channeleditor.core.Hb8Db;
import com.programstec.channeleditor.core.Ngz;
import com.programstec.channeleditor.core.SqlBoxDb;
import com.programstec.channeleditor.core.TwinDb;
import com.programstec.channeleditor.core.XmlBoxDb;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.Charset;

/** One open file: a .nsvc database or a .ngz archive, plus its untouched backup. */
public class FileSession {
    public static final int KIND_NSVC = 1;
    public static final int KIND_NGZ = 2;
    public static final int KIND_HB8 = 3;
    public static final int KIND_XML = 4;
    public static final int KIND_SQLBOX = 5;
    public static final int KIND_ENIGMA = 6;
    public static final int KIND_DB15 = 7;
    public static final int KIND_TWINDB = 8;
    /** A Bego channel file: JSON records, written back record by record. */
    public static final int KIND_CHL = 9;

    private static final Charset ASCII = Charset.forName("US-ASCII");

    public final Uri uri;
    public final String displayName;
    public final int kind;
    public final File dbFile;
    private final File backupFile;
    private byte[] originalGz;
    private Hb8.Doc hb8doc;
    private Hb8Db hb8db;
    private XmlBoxDb xmlDb;
    private Enigma.Doc e2doc;
    private EnigmaDb e2db;
    private Db15.Doc db15doc;
    private Db15Db db15db;
    private ChlDoc chlDoc;
    private ChlDb chlDb;

    /** A full flash dump of a receiver, which is never opened or written. */
    public static class FlashImageException extends IOException {
        public FlashImageException() { super("flash image"); }
    }

    private FileSession(Uri uri, String name, int kind, File dbFile, File backupFile) {
        this.uri = uri;
        this.displayName = name;
        this.kind = kind;
        this.dbFile = dbFile;
        this.backupFile = backupFile;
    }

    public static FileSession open(Context ctx, Uri uri) throws IOException {
        String name = displayName(ctx, uri);
        byte[] data = readAll(ctx.getContentResolver().openInputStream(uri));
        if (data == null || data.length < 100) throw new IOException("empty file");

        File dir = new File(ctx.getCacheDir(), "work");
        if (!dir.exists() && !dir.mkdirs()) throw new IOException("no cache dir");
        File dbFile = new File(dir, "service.db");

        int kind;
        Hb8.Doc hb8 = null;
        XmlBoxDb xml = null;
        Enigma.Doc e2 = null;
        Db15.Doc db15 = null;
        ChlDoc chl = null;
        // Tested before the flash-dump check: a CHL file is plain text, and the flash
        // check refuses any file that happens to carry one of its words.
        if (ChlDoc.looksLike(data)) {
            chl = ChlDoc.parse(data);
            kind = KIND_CHL;
        } else if (looksLikeFlash(data)) {
            throw new FlashImageException();
        } else if (isSqlite(data)) {
            writeFile(dbFile, data);
            if (TwinDb.looksLike(data)) kind = KIND_TWINDB;
            else kind = SqlBoxDb.looksLike(data) ? KIND_SQLBOX : KIND_NSVC;
        } else if (Ngz.isGzip(data)) {
            kind = KIND_NGZ;
            writeFile(dbFile, Ngz.extractDb(data));
        } else if (com.programstec.channeleditor.core.Lzma.looksLikeAlone(data)) {
            hb8 = Hb8.Doc.parse(Hb8.decode(data));
            kind = KIND_HB8;
        } else if (XmlBoxDb.looksLike(data)) {
            xml = XmlBoxDb.parse(data);
            kind = KIND_XML;
        } else if (Enigma.looksLike(data)) {
            e2 = Enigma.parse(data);
            kind = KIND_ENIGMA;
        } else if (Db15.looksLike(data)) {
            db15 = Db15.parse(data);
            kind = KIND_DB15;
        } else {
            throw new IOException("unknown file type");
        }

        File bdir = new File(ctx.getFilesDir(), "backup");
        if (!bdir.exists()) bdir.mkdirs();
        File backup = new File(bdir, safe(name));
        if (!backup.exists()) writeFile(backup, data);

        FileSession s = new FileSession(uri, name, kind, dbFile, backup);
        if (kind == KIND_NGZ) s.originalGz = data;
        if (kind == KIND_HB8) { s.hb8doc = hb8; s.hb8db = new Hb8Db(hb8); }
        if (kind == KIND_XML) s.xmlDb = xml;
        if (kind == KIND_ENIGMA) { s.e2doc = e2; s.e2db = new EnigmaDb(e2); }
        if (kind == KIND_DB15) { s.db15doc = db15; s.db15db = new Db15Db(db15); }
        if (kind == KIND_CHL) s.chlDoc = chl;
        return s;
    }

    public boolean hasBackup() { return backupFile.exists(); }

    /** True when this kind of file is only ever read: saving and restoring are refused. */
    public boolean isReadOnly() { return false; }

    /** How much room this kind of file gives a channel name. */
    public com.programstec.channeleditor.core.NameField nameField() {
        switch (kind) {
            case KIND_HB8: return com.programstec.channeleditor.core.NameField.helloBox();
            case KIND_ENIGMA: return com.programstec.channeleditor.core.NameField.enigma();
            case KIND_DB15: return com.programstec.channeleditor.core.NameField.sunplus();
            case KIND_XML:
            case KIND_SQLBOX:
            case KIND_TWINDB:
            case KIND_CHL: return com.programstec.channeleditor.core.NameField.text();
            default: return com.programstec.channeleditor.core.NameField.icon();
        }
    }

    /** The editor for this file: SQLite for the iCon kinds, the record model for Hello Box 8. */
    public ChannelDb openDb() throws IOException {
        if (kind == KIND_HB8) {
            if (hb8db == null) hb8db = new Hb8Db(hb8doc);
            return hb8db;
        }
        if (kind == KIND_XML) {
            if (xmlDb == null) throw new IOException("not open");
            return xmlDb;
        }
        if (kind == KIND_ENIGMA) {
            if (e2db == null) e2db = new EnigmaDb(e2doc);
            return e2db;
        }
        if (kind == KIND_DB15) {
            if (db15db == null) db15db = new Db15Db(db15doc);
            return db15db;
        }
        if (kind == KIND_CHL) {
            if (chlDb == null) {
                if (chlDoc == null) throw new IOException("not open");
                chlDb = new ChlDb(chlDoc);
            }
            return chlDb;
        }
        if (kind == KIND_SQLBOX) return new SqlBoxDb(new AndroidSql(dbFile));
        if (kind == KIND_TWINDB) return new TwinDb(new AndroidSql(dbFile));
        return new AndroidChannelDb(dbFile);
    }

    public void save(Context ctx) throws IOException { save(ctx, false); }

    /**
     * Writes the file. When {@code refreshBackup} is set, the copy kept for «استعادة الأصل»
     * is replaced by the state as it stands right now, before this save — so a second save
     * cannot wipe what the first one wrote.
     */
    public void save(Context ctx, boolean refreshBackup) throws IOException {
        if (kind == KIND_CHL) {
            if (chlDoc == null) throw new IOException("not open");
            byte[] bytes = ChlWriter.toBytes(chlDoc);
            if (java.util.Arrays.equals(bytes, chlDoc.data)) return;   // nothing changed: never rewrite
            writeUri(ctx, bytes);
            chlDoc = ChlDoc.parse(bytes);
            chlDb = new ChlDb(chlDoc);
            return;
        }
        if (kind == KIND_HB8) {
            if (hb8db == null) throw new IOException("not open");
            writeUri(ctx, Hb8.encode(hb8db.toRaw()));
            return;
        }
        if (kind == KIND_XML) {
            if (xmlDb == null) throw new IOException("not open");
            byte[] bytes = xmlDb.toBytes();
            writeUri(ctx, bytes);
            xmlDb = XmlBoxDb.parse(bytes);
            return;
        }
        if (kind == KIND_ENIGMA) {
            if (e2doc == null) throw new IOException("not open");
            byte[] bytes = Enigma.toBytes(e2doc);
            writeUri(ctx, bytes);
            e2doc = Enigma.parse(bytes);
            e2db = new EnigmaDb(e2doc);
            return;
        }
        if (kind == KIND_DB15) {
            if (db15doc == null) throw new IOException("not open");
            byte[] bytes = Db15.toBytes(db15doc);
            writeUri(ctx, bytes);
            db15doc = Db15.parse(bytes);
            db15db = new Db15Db(db15doc);
            return;
        }
        byte[] dbBytes = readFile(dbFile);
        byte[] before = backupFile.exists() ? readFile(backupFile) : null;
        if (before != null && java.util.Arrays.equals(before, dbBytes)) return; // nothing changed: never rewrite
        if (refreshBackup) writeFile(backupFile, dbBytes);
        if (kind == KIND_NSVC || kind == KIND_SQLBOX || kind == KIND_TWINDB) {
            writeUri(ctx, dbBytes);
        } else {
            byte[] ngz = Ngz.repack(originalGz, dbBytes);
            writeUri(ctx, ngz);
            originalGz = ngz;
        }
    }

    public void restore(Context ctx) throws IOException {
        if (kind == KIND_CHL) {
            if (!backupFile.exists()) throw new IOException("no backup");
            byte[] bytes = readFile(backupFile);
            writeUri(ctx, bytes);
            chlDoc = ChlDoc.parse(bytes);
            chlDb = new ChlDb(chlDoc);
            return;
        }
        if (!backupFile.exists()) throw new IOException("no backup");
        byte[] data = readFile(backupFile);
        writeUri(ctx, data);
        if (kind == KIND_HB8) {
            hb8doc = Hb8.Doc.parse(Hb8.decode(data));
            hb8db = new Hb8Db(hb8doc);
            return;
        }
        if (kind == KIND_XML) {
            xmlDb = XmlBoxDb.parse(data);
            return;
        }
        if (kind == KIND_ENIGMA) {
            e2doc = Enigma.parse(data);
            e2db = new EnigmaDb(e2doc);
            return;
        }
        if (kind == KIND_DB15) {
            db15doc = Db15.parse(data);
            db15db = new Db15Db(db15doc);
            return;
        }
        if (kind == KIND_NSVC || kind == KIND_SQLBOX || kind == KIND_TWINDB) {
            writeFile(dbFile, data);
        } else {
            originalGz = data;
            writeFile(dbFile, Ngz.extractDb(data));
        }
    }

    /** True when the picked document already holds something. */
    public static boolean existsNonEmpty(Context ctx, Uri uri) {
        Cursor c = null;
        try {
            c = ctx.getContentResolver().query(uri, null, null, null, null);
            if (c != null && c.moveToFirst()) {
                int i = c.getColumnIndex(OpenableColumns.SIZE);
                if (i >= 0 && !c.isNull(i)) return c.getLong(i) > 0;
            }
        } catch (Exception ignored) {
        } finally {
            if (c != null) c.close();
        }
        return false;
    }

    /**
     * Writes a full copy of what is being edited into another document and makes
     * that document the one this session edits from now on.
     */
    /** Number of channel rows in a SQLite database, or -1 when it cannot be read. */
    private static int countServices(File db) {
        android.database.sqlite.SQLiteDatabase d = null;
        android.database.Cursor c = null;
        try {
            d = android.database.sqlite.SQLiteDatabase.openDatabase(db.getAbsolutePath(), null,
                    android.database.sqlite.SQLiteDatabase.OPEN_READONLY);
            c = d.rawQuery("select count(*) from _svcInfo", null);
            return c.moveToFirst() ? c.getInt(0) : -1;
        } catch (Throwable t) {
            return -1;
        } finally {
            if (c != null) c.close();
            if (d != null) d.close();
        }
    }

    private static int countServicesFromBytes(File dir, byte[] db) {
        File tmp = null;
        try {
            tmp = File.createTempFile("verify", ".db", dir);
            java.io.FileOutputStream o = new java.io.FileOutputStream(tmp);
            o.write(db);
            o.close();
            return countServices(tmp);
        } catch (Throwable t) {
            return -1;
        } finally {
            if (tmp != null) tmp.delete();
        }
    }

    public FileSession saveAs(Context ctx, Uri newUri, String newName) throws IOException {
        byte[] data;
        if (kind == KIND_XML) {
            if (xmlDb == null) throw new IOException("not open");
            data = xmlDb.toBytes();
        } else if (kind == KIND_HB8) {
            if (hb8db == null) throw new IOException("not open");
            data = Hb8.encode(hb8db.toRaw());
        } else if (kind == KIND_ENIGMA) {
            if (e2doc == null) throw new IOException("not open");
            data = Enigma.toBytes(e2doc);
        } else if (kind == KIND_DB15) {
            if (db15doc == null) throw new IOException("not open");
            data = Db15.toBytes(db15doc);
        } else if (kind == KIND_CHL) {
            if (chlDoc == null) throw new IOException("not open");
            data = ChlWriter.toBytes(chlDoc);
        } else {
            byte[] dbBytes = readFile(dbFile);
            data = kind == KIND_NSVC || kind == KIND_SQLBOX || kind == KIND_TWINDB
                    ? dbBytes : Ngz.repack(originalGz, dbBytes);
        }
        // Check the copy before it is written: right container, same number of channels.
        if (kind == KIND_NSVC || kind == KIND_SQLBOX || kind == KIND_TWINDB) {
            if (!isSqlite(data)) throw new IOException("verify header");
            int rowsNew = countServicesFromBytes(ctx.getCacheDir(), data);
            int rowsOld = countServices(dbFile);
            if (rowsNew < 0 || rowsNew != rowsOld) throw new IOException("verify rows");
        } else if (kind == KIND_CHL) {
            ChlDoc check;
            try {
                check = ChlDoc.parse(data);
            } catch (Throwable t) {
                throw new IOException("verify chl");
            }
            if (check.chans.size() != chlDoc.chans.size()) throw new IOException("verify channels");
        } else if (kind == KIND_NGZ) {
            if (!Ngz.isGzip(data)) throw new IOException("verify gzip");
            int rowsNew = countServicesFromBytes(ctx.getCacheDir(), Ngz.extractDb(data));
            if (rowsNew < 0 || rowsNew != countServices(dbFile)) throw new IOException("verify rows");
        }
        writeUriTo(ctx, newUri, data);

        // Read the copy back and compare it byte for byte, then reopen it so the editor
        // goes on working with exactly what is on disk.
        byte[] back = readAll(ctx.getContentResolver().openInputStream(newUri));
        if (back == null || !java.util.Arrays.equals(back, data)) throw new IOException("verify copy");
        return open(ctx, newUri);
    }

    private void writeUri(Context ctx, byte[] bytes) throws IOException {
        writeUriTo(ctx, uri, bytes);
    }

    private static void writeUriTo(Context ctx, Uri target, byte[] bytes) throws IOException {
        OutputStream os;
        try {
            os = ctx.getContentResolver().openOutputStream(target, "rwt");
        } catch (Exception first) {
            os = ctx.getContentResolver().openOutputStream(target, "wt");
        }
        if (os == null) throw new IOException("cannot open for writing");
        try {
            os.write(bytes);
            os.flush();
        } finally {
            os.close();
        }
    }

    /** Full flash dumps of a receiver are not channel lists and are never opened. */
    private static boolean looksLikeFlash(byte[] d) {
        if (d.length == 4 * 1024 * 1024 || d.length == 16 * 1024 * 1024) return true;
        if (d.length >= 4 && (d[0] & 0xFF) == 0xAA && d[1] == 0x55 && (d[2] & 0xFF) == 0xAA && d[3] == 0x55) return true;
        return hasText(d, "u-boot") || hasText(d, "U-Boot") || hasText(d, "bootloader");
    }

    private static boolean hasText(byte[] data, String needle) {
        byte[] n = needle.getBytes(ASCII);
        outer:
        for (int i = 0; i + n.length <= data.length; i++) {
            for (int j = 0; j < n.length; j++) if (data[i + j] != n[j]) continue outer;
            return true;
        }
        return false;
    }

    private static boolean isSqlite(byte[] data) {
        if (data.length < 16) return false;
        String head = new String(data, 0, 15, ASCII);
        return "SQLite format 3".equals(head);
    }

    public static String displayName(Context ctx, Uri uri) {
        String name = null;
        Cursor c = null;
        try {
            c = ctx.getContentResolver().query(uri, null, null, null, null);
            if (c != null && c.moveToFirst()) {
                int i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (i >= 0) name = c.getString(i);
            }
        } catch (Exception ignored) {
        } finally {
            if (c != null) c.close();
        }
        if (name == null) {
            String p = uri.getLastPathSegment();
            name = p == null ? "channels.nsvc" : p;
        }
        return name;
    }

    private static String safe(String name) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < name.length(); i++) {
            char ch = name.charAt(i);
            if (Character.isLetterOrDigit(ch) || ch == '.' || ch == '-' || ch == '_') b.append(ch);
            else b.append('_');
        }
        String s = b.toString();
        if (s.length() > 80) s = s.substring(s.length() - 80);
        return s;
    }

    static byte[] readAll(InputStream in) throws IOException {
        if (in == null) throw new IOException("no stream");
        ByteArrayOutputStream out = new ByteArrayOutputStream(1 << 20);
        byte[] buf = new byte[65536];
        int n;
        try {
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        } finally {
            in.close();
        }
        return out.toByteArray();
    }

    static byte[] readFile(File f) throws IOException {
        InputStream in = new java.io.FileInputStream(f);
        return readAll(in);
    }

    static void writeFile(File f, byte[] data) throws IOException {
        FileOutputStream os = new FileOutputStream(f);
        try {
            os.write(data);
        } finally {
            os.close();
        }
    }
}
