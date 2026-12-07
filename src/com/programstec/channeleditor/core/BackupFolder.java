package com.programstec.channeleditor.core;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.Log;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * مكان النسخ الاحتياطية: مجلد واحد ثابت اسمه ChannelEditor داخل مجلد التنزيلات، من غير
 * منتقي ملفات في أي اتجاه. من أندرويد 10 (API 29) وفوق عن طريق MediaStore من غير أي
 * صلاحية، ومن 7 لـ9 (API 24-28) بكتابة مباشرة على المسار ومعاها صلاحية التخزين مرة واحدة.
 *
 * الملف بيبان في أي مدير ملفات، وبيفضل بعد إزالة البرنامج، والاستعادة بتقرا نفس المجلد،
 * والملف نفسه ينفتح بالضغط عليه في مدير الملفات.
 */
public final class BackupFolder {

    private static final String TAG = "BackupFolder";

    /** اسم المجلد داخل التنزيلات. */
    public static final String FOLDER = "ChannelEditor";

    /** النوع المسجّل للملف، عشان «افتح بواسطة» يتعرف عليه. */
    public static final String MIME = "application/x-channeleditor-backup";

    /** كل ملفات النسخ تبدأ بكده. */
    public static final String PREFIX = "ChannelEditor-backup-";

    /** المسار النسبي اللي بيستخدمه MediaStore. */
    public static final String RELATIVE = Environment.DIRECTORY_DOWNLOADS + "/" + FOLDER;

    /** Set by save(): true when the file went into the app folder instead of Downloads. */
    public static boolean lastSaveUsedAppFolder;

    /** Set by save(): the full path of the folder the last file actually went into. */
    public static String lastSavePath;

    private BackupFolder() {
    }

    /** نسخة واحدة موجودة في المجلد. */
    public static final class Entry {
        public final String name;
        public final long size;
        public final long modified;
        public final Uri uri;
        public final String type;

        Entry(String name, long size, long modified, Uri uri, String type) {
            this.name = name;
            this.size = size;
            this.modified = modified;
            this.uri = uri;
            this.type = type;
        }
    }

    /** True when writing to the folder still needs the storage permission (Android 7 to 9). */
    public static boolean needsPermission() {
        return Build.VERSION.SDK_INT < 29;
    }

    /**
     * The folder itself, used on Android 7 to 9 where the file is written directly. The public
     * folder under Downloads is the one he can see in a file manager; when the system refuses to
     * create it, the app's own external folder is used so a backup is never lost.
     */
    public static File dir(Context c) {
        File pub = new File(Environment.getExternalStoragePublicDirectory(
                Environment.DIRECTORY_DOWNLOADS), FOLDER);
        if (pub.isDirectory()) return pub;
        boolean made = pub.mkdirs();
        if (made || pub.isDirectory()) return pub;
        Log.e(TAG, "could not create " + pub.getAbsolutePath() + " (mkdirs=" + made + ")");
        File alt = new File(c.getExternalFilesDir(null), FOLDER);
        if (alt.isDirectory() || alt.mkdirs()) {
            Log.w(TAG, "using the app folder for backups: " + alt.getAbsolutePath());
            return alt;
        }
        Log.e(TAG, "no usable backup folder; falling back to " + pub.getAbsolutePath());
        return pub;
    }

    /** نوع النسخة من اسمها: settings أو all أو files. */
    public static String typeOf(String name) {
        if (name == null || !name.startsWith(PREFIX)) return Backup.TYPE_ALL;
        String rest = name.substring(PREFIX.length());
        if (rest.startsWith(Backup.TYPE_SETTINGS + "-")) return Backup.TYPE_SETTINGS;
        if (rest.startsWith(Backup.TYPE_FILES + "-")) return Backup.TYPE_FILES;
        return Backup.TYPE_ALL;
    }

    /** True when this name is one of our backups. */
    public static boolean isBackupName(String name) {
        return name != null && name.startsWith(PREFIX) && name.endsWith(Backup.EXT);
    }

    /**
     * Writes a backup into the folder and returns its name. Every failure is logged with its
     * cause, so a swallowed exception can never hide the reason again.
     */
    public static String save(Context c, String type) throws Exception {
        String name = Backup.fileName(type);
        if (Build.VERSION.SDK_INT >= 29) {
            File pub = new File(Environment.getExternalStoragePublicDirectory(
                    Environment.DIRECTORY_DOWNLOADS), FOLDER);
            lastSaveUsedAppFolder = false;
            ContentResolver r = c.getContentResolver();
            ContentValues v = new ContentValues();
            v.put(MediaStore.Downloads.DISPLAY_NAME, name);
            v.put(MediaStore.Downloads.MIME_TYPE, MIME);
            v.put(MediaStore.Downloads.RELATIVE_PATH, RELATIVE);
            v.put(MediaStore.Downloads.IS_PENDING, 1);
            Uri item = null;
            try {
                item = r.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
            } catch (Exception e) {
                Log.e(TAG, "insert failed for " + name, e);
            }
            if (item == null) {
                Log.e(TAG, "insert returned no row for " + name + "; using the app folder");
                return saveToAppFolder(c, name, type);
            }
            try {
                OutputStream out = r.openOutputStream(item);
                if (out == null) throw new Exception("openOutputStream returned null");
                try {
                    Backup.write(c, out, type);
                } finally {
                    try { out.close(); } catch (Exception ignored) { }
                }
                ContentValues done = new ContentValues();
                done.put(MediaStore.Downloads.IS_PENDING, 0);
                r.update(item, done, null, null);
            } catch (Exception e) {
                Log.e(TAG, "writing " + name + " failed", e);
                try { r.delete(item, null, null); } catch (Exception ignored) { }
                Log.e(TAG, "using the app folder for " + name);
                return saveToAppFolder(c, name, type);
            }
            lastSavePath = pub.getAbsolutePath();
            return name;
        }
        File folder = dir(c);
        lastSaveUsedAppFolder = !folder.equals(new File(Environment.getExternalStoragePublicDirectory(
                Environment.DIRECTORY_DOWNLOADS), FOLDER));
        lastSavePath = folder.getAbsolutePath();
        File f = new File(folder, name);
        try {
            java.io.FileOutputStream out = new java.io.FileOutputStream(f);
            try {
                Backup.write(c, out, type);
            } finally {
                try { out.close(); } catch (Exception ignored) { }
            }
        } catch (Exception e) {
            Log.e(TAG, "writing " + f.getAbsolutePath() + " failed", e);
            try { f.delete(); } catch (Exception ignored) { }
            throw e;
        }
        return name;
    }

    /** The app's own folder under program data, used when Downloads cannot be written. */
    public static File appDir(Context c) {
        File alt = new File(c.getExternalFilesDir(null), FOLDER);
        if (alt.isDirectory() || alt.mkdirs()) return alt;
        Log.e(TAG, "could not create the app folder " + alt.getAbsolutePath());
        return alt;
    }

    /** Writes the backup into the app folder and remembers its full path. */
    private static String saveToAppFolder(Context c, String name, String type) throws Exception {
        File alt = appDir(c);
        File f = new File(alt, name);
        try {
            java.io.FileOutputStream out = new java.io.FileOutputStream(f);
            try {
                Backup.write(c, out, type);
            } finally {
                try { out.close(); } catch (Exception ignored) { }
            }
        } catch (Exception e) {
            Log.e(TAG, "writing " + f.getAbsolutePath() + " failed", e);
            try { f.delete(); } catch (Exception ignored) { }
            throw e;
        }
        lastSaveUsedAppFolder = true;
        lastSavePath = alt.getAbsolutePath();
        return name;
    }

    /** The backups in the folder, newest first. An unreadable folder gives an empty list. */
    public static List<Entry> list(Context c) {
        List<Entry> out = new ArrayList<Entry>();
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                ContentResolver r = c.getContentResolver();
                String[] cols = {
                        MediaStore.Downloads._ID,
                        MediaStore.Downloads.DISPLAY_NAME,
                        MediaStore.Downloads.SIZE,
                        MediaStore.Downloads.DATE_MODIFIED};
                Cursor cur = r.query(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cols,
                        MediaStore.Downloads.RELATIVE_PATH + " LIKE ? AND "
                                + MediaStore.Downloads.DISPLAY_NAME + " LIKE ?",
                        new String[]{RELATIVE + "%", PREFIX + "%"},
                        MediaStore.Downloads.DATE_MODIFIED + " DESC");
                if (cur != null) {
                    while (cur.moveToNext()) {
                        long id = cur.getLong(0);
                        String name = cur.getString(1);
                        if (!isBackupName(name)) continue;
                        long size = cur.getLong(2);
                        long when = cur.getLong(3) * 1000L;
                        out.add(new Entry(name, size, when,
                                ContentUris.withAppendedId(
                                        MediaStore.Downloads.EXTERNAL_CONTENT_URI, id),
                                typeOf(name)));
                    }
                    cur.close();
                }
            } else {
                File[] all = dir(c).listFiles();
                if (all != null) {
                    for (File f : all) {
                        if (!f.isFile() || !isBackupName(f.getName())) continue;
                        out.add(new Entry(f.getName(), f.length(), f.lastModified(),
                                Uri.fromFile(f), typeOf(f.getName())));
                    }
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "listing the backup folder failed", e);
        }
        // Whatever the app saved must be restorable, wherever it went.
        try {
            File alt = new File(c.getExternalFilesDir(null), FOLDER);
            File[] all = alt.listFiles();
            if (all != null) {
                java.util.Set<String> seen = new java.util.HashSet<String>();
                for (Entry e : out) seen.add(e.name);
                for (File f : all) {
                    if (!f.isFile() || !isBackupName(f.getName()) || seen.contains(f.getName())) continue;
                    out.add(new Entry(f.getName(), f.length(), f.lastModified(),
                            Uri.fromFile(f), typeOf(f.getName())));
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "listing the app backup folder failed", e);
        }
        Collections.sort(out, new Comparator<Entry>() {
            public int compare(Entry a, Entry b) {
                if (a.modified != b.modified) return a.modified > b.modified ? -1 : 1;
                return a.name.compareTo(b.name);
            }
        });
        return out;
    }

    /** Opens one backup for reading. */
    public static InputStream open(Context c, Entry e) throws Exception {
        if (e.uri == null) throw new Exception("no uri for " + e.name);
        InputStream in = c.getContentResolver().openInputStream(e.uri);
        if (in == null) throw new Exception("openInputStream returned null for " + e.name);
        return in;
    }
}
