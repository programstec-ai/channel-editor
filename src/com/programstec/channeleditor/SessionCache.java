package com.programstec.channeleditor;

import com.programstec.channeleditor.android.FileSession;
import com.programstec.channeleditor.core.ChannelDb;

/**
 * الملف المفتوح يبقى محمّلًا في الذاكرة ما دام التطبيق حيًّا، فلا يُقرأ من جديد كل مرة.
 * يُقرأ من القرص مرة أخرى إذا تغيّر تاريخ تعديل الملف أو حجمه.
 */
public final class SessionCache {

    private static String path;
    private static long modified;
    private static long length;
    private static FileSession session;
    private static ChannelDb db;

    private SessionCache() {
    }

    /** True when the cached file is the same file and has not changed on disk since. */
    public static boolean matches(String p, long mod, long len) {
        return session != null && db != null && path != null && path.equals(p)
                && modified == mod && length == len;
    }

    public static FileSession session() {
        return session;
    }

    public static ChannelDb db() {
        return db;
    }

    /** True when this database belongs to the cache and must not be closed by a screen. */
    public static boolean holds(ChannelDb other) {
        return other != null && other == db;
    }

    public static void put(String p, long mod, long len, FileSession s, ChannelDb d) {
        if (db != null && db != d) {
            try { db.close(); } catch (Throwable ignored) { }
        }
        path = p;
        modified = mod;
        length = len;
        session = s;
        db = d;
    }

    public static void clear() {
        if (db != null) {
            try { db.close(); } catch (Throwable ignored) { }
        }
        path = null;
        session = null;
        db = null;
    }
}
