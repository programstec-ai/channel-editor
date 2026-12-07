package com.programstec.channeleditor.core;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * «نسخة احتياطية للبرنامج»: ملف واحد بامتداد cebak يجمع الإعدادات والملفات المحفوظة،
 * ويُسترد منه في أول تشغيل بعد إعادة التثبيت.
 */
public final class Backup {

    public static final String EXT = ".cebak";
    public static final String TYPE_ALL = "all";
    public static final String TYPE_FILES = "files";
    public static final String TYPE_SETTINGS = "settings";

    private static final String MARKER = "channeleditor-backup-1";
    private static final String INFO = "info.txt";
    private static final String SETTINGS = "settings.txt";
    private static final String FILES = "files/";
    private static final String PREFS_NAME = "channel_editor";

    private Backup() {
    }

    /** The chosen file is not one of our backups. */
    public static class NotBackup extends Exception {
    }

    /** What a restore brought back. */
    public static class Result {
        public final String type;
        public final int files;

        Result(String type, int files) {
            this.type = type;
            this.files = files;
        }
    }

    /** ChannelEditor-backup-all-2026-12-06-0845.cebak */
    public static String fileName(String type) {
        String stamp = new SimpleDateFormat("yyyy-MM-dd-HHmm", Locale.US).format(new Date());
        return "ChannelEditor-backup-" + type + "-" + stamp + EXT;
    }

    /** Writes the backup to the stream and returns how many stored files went into it. */
    public static int write(Context c, OutputStream out, String type) throws Exception {
        ZipOutputStream zip = new ZipOutputStream(out);
        zip.setLevel(6);
        int count = 0;
        try {
            put(zip, INFO, (MARKER + "\ntype=" + type
                    + "\ncreated=" + System.currentTimeMillis() + "\n").getBytes("UTF-8"));
            if (!TYPE_FILES.equals(type)) put(zip, SETTINGS, settingsText(c).getBytes("UTF-8"));
            for (File f : TYPE_SETTINGS.equals(type) ? new java.util.ArrayList<File>() : FileStore.list(c)) {
                InputStream in = new FileInputStream(f);
                try {
                    zip.putNextEntry(new ZipEntry(FILES + f.getName()));
                    byte[] buf = new byte[64 * 1024];
                    int n;
                    while ((n = in.read(buf)) > 0) zip.write(buf, 0, n);
                    zip.closeEntry();
                } finally {
                    try { in.close(); } catch (Exception ignored) { }
                }
                count++;
            }
        } finally {
            try { zip.finish(); } catch (Exception ignored) { }
        }
        return count;
    }

    /**
     * Reads a backup back into the app. Throws NotBackup for any other file.
     * replace=true clears the stored copies first, which is what the settings button
     * promises in its warning; the first-launch prompt passes false because nothing is there.
     */
    public static Result restore(Context c, InputStream in, boolean replace) throws Exception {
        File tmp = new File(c.getCacheDir(), "restore");
        deleteTree(tmp);
        if (!tmp.isDirectory() && !tmp.mkdirs()) throw new Exception("no room");
        ZipInputStream zip = new ZipInputStream(in);
        try {
            ZipEntry e;
            byte[] buf = new byte[64 * 1024];
            String base = tmp.getCanonicalPath() + File.separator;
            while ((e = zip.getNextEntry()) != null) {
                String name = e.getName();
                if (name.indexOf("..") >= 0) continue;
                File dest = new File(tmp, name);
                if (!dest.getCanonicalPath().startsWith(base)) continue;
                if (e.isDirectory()) { dest.mkdirs(); continue; }
                File parent = dest.getParentFile();
                if (parent != null) parent.mkdirs();
                OutputStream o = new FileOutputStream(dest);
                try {
                    int n;
                    while ((n = zip.read(buf)) > 0) o.write(buf, 0, n);
                } finally {
                    try { o.close(); } catch (Exception ignored) { }
                }
                zip.closeEntry();
            }
        } finally {
            try { zip.close(); } catch (Exception ignored) { }
        }
        File info = new File(tmp, INFO);
        String infoText = info.isFile() ? readText(info) : "";
        if (infoText.indexOf(MARKER) < 0) {
            deleteTree(tmp);
            throw new NotBackup();
        }
        String type = TYPE_FILES;
        if (infoText.indexOf("type=" + TYPE_ALL) >= 0) type = TYPE_ALL;
        else if (infoText.indexOf("type=" + TYPE_SETTINGS) >= 0) type = TYPE_SETTINGS;
        if (!TYPE_FILES.equals(type)) {
            File s = new File(tmp, SETTINGS);
            if (s.isFile()) applySettings(c, readText(s));
        }
        if (replace) clearStored(c);
        int count = 0;
        File fdir = new File(tmp, "files");
        File[] fs = fdir.listFiles();
        if (fs != null) {
            for (File f : fs) {
                if (!f.isFile()) continue;
                copy(f, new File(FileStore.dir(c), FileStore.safeName(f.getName())));
                count++;
            }
        }
        deleteTree(tmp);
        return new Result(type, count);
    }

    /** True when the app has never been used on this install: no copies, nothing asked yet. */
    public static boolean freshInstall(Context c) {
        if (!FileStore.list(c).isEmpty()) return false;
        SharedPreferences p = c.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        return !p.getBoolean("restore_asked", false);
    }

    public static void markAsked(Context c) {
        c.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putBoolean("restore_asked", true).apply();
    }

    private static void clearStored(Context c) {
        File[] old = FileStore.dir(c).listFiles();
        if (old == null) return;
        for (File f : old) {
            if (f.isFile()) f.delete();
        }
    }

    private static void put(ZipOutputStream zip, String name, byte[] bytes) throws Exception {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(bytes);
        zip.closeEntry();
    }

    private static String settingsText(Context c) {
        SharedPreferences p = c.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        StringBuilder b = new StringBuilder();
        for (Map.Entry<String, ?> e : p.getAll().entrySet()) {
            Object v = e.getValue();
            String key = e.getKey();
            if (key == null || v == null) continue;
            if (v instanceof Boolean) b.append("b\t").append(key).append('\t').append(v).append('\n');
            else if (v instanceof Integer) b.append("i\t").append(key).append('\t').append(v).append('\n');
            else if (v instanceof String) {
                b.append("s\t").append(key).append('\t')
                        .append(v.toString().replace('\n', ' ')).append('\n');
            }
        }
        return b.toString();
    }

    private static void applySettings(Context c, String text) {
        SharedPreferences p = c.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        SharedPreferences.Editor ed = p.edit();
        for (String line : text.split("\n")) {
            String[] parts = line.split("\t");
            if (parts.length < 3) continue;
            String key = parts[1];
            String value = parts[2];
            if (key.length() == 0) continue;
            if ("b".equals(parts[0])) ed.putBoolean(key, "true".equals(value));
            else if ("i".equals(parts[0])) {
                try { ed.putInt(key, Integer.parseInt(value)); } catch (Exception ignored) { }
            } else if ("s".equals(parts[0])) ed.putString(key, value);
        }
        ed.apply();
    }

    private static String readText(File f) {
        try {
            InputStream in = new FileInputStream(f);
            try {
                java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
                byte[] buf = new byte[8 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                return new String(out.toByteArray(), "UTF-8");
            } finally {
                try { in.close(); } catch (Exception ignored) { }
            }
        } catch (Exception e) {
            return "";
        }
    }

    private static void copy(File from, File to) throws Exception {
        InputStream in = new FileInputStream(from);
        try {
            OutputStream out = new FileOutputStream(to);
            try {
                byte[] buf = new byte[64 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            } finally {
                try { out.close(); } catch (Exception ignored) { }
            }
        } finally {
            try { in.close(); } catch (Exception ignored) { }
        }
        to.setLastModified(System.currentTimeMillis());
    }

    private static void deleteTree(File f) {
        if (f == null || !f.exists()) return;
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) deleteTree(k);
        f.delete();
    }
}
