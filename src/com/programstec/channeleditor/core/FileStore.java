package com.programstec.channeleditor.core;

import android.content.Context;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/** Copies of the channel files the user opened, kept inside the app so they can be opened again. */
public class FileStore {

    /** How many copies are kept; the oldest goes when one more arrives. */
    public static final int KEEP = 10;

    /** Set when a copy was dropped to make room, so the saved list can say so once. */
    public static long lastPruneAt;

    private static final String DIR = "stored";

    public static File dir(Context c) {
        File d = new File(c.getFilesDir(), DIR);
        if (!d.exists()) d.mkdirs();
        return d;
    }

    /** The stored copies, newest first. */
    public static List<File> list(Context c) {
        File[] all = dir(c).listFiles();
        List<File> out = new ArrayList<File>();
        if (all != null) {
            for (File f : all) {
                if (f.isFile() && !f.getName().endsWith(".part")) out.add(f);
            }
        }
        Collections.sort(out, new Comparator<File>() {
            public int compare(File a, File b) {
                long x = a.lastModified();
                long y = b.lastModified();
                if (x != y) return x > y ? -1 : 1;
                return a.getName().compareTo(b.getName());
            }
        });
        return out;
    }

    /** True when this file is one of our own stored copies, so it is not copied in again. */
    public static boolean holds(Context c, File f) {
        try {
            return f != null && f.getCanonicalPath().startsWith(dir(c).getCanonicalPath() + File.separator);
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Copies one opened file into the store, then drops the oldest copies beyond KEEP.
     * Returns the copy, or null when the stream could not be read.
     */
    public static File keep(Context c, InputStream in, String name) {
        if (in == null) return null;
        File tmp = null;
        try {
            File d = dir(c);
            String safe = safeName(name);
            tmp = new File(d, safe + ".part");
            OutputStream out = new FileOutputStream(tmp);
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            out.close();
            File same = sameCopy(d, safe, tmp.length());
            if (same != null) {
                tmp.delete();
                same.setLastModified(System.currentTimeMillis());
                return same;
            }
            File dest = free(d, safe);
            if (!tmp.renameTo(dest)) {
                tmp.delete();
                return null;
            }
            tmp = null;
            dest.setLastModified(System.currentTimeMillis());
            prune(c);
            return dest;
        } catch (Exception e) {
            if (tmp != null) tmp.delete();
            return null;
        } finally {
            try { in.close(); } catch (Exception ignored) { }
        }
    }

    /** Drops the oldest copies beyond KEEP. Only our own copies are ever removed. */
    public static void prune(Context c) {
        List<File> all = list(c);
        for (int i = KEEP; i < all.size(); i++) {
            try {
                if (all.get(i).delete()) lastPruneAt = System.currentTimeMillis();
            } catch (Exception ignored) { }
        }
    }

    /**
     * A name that is not in the list yet: the same name, or «الاسم (2)» and so on.
     * Used when a copy goes back to a folder that already holds a file of that name.
     */
    public static String freeName(String name, java.util.Collection<String> taken) {
        String n = name == null ? "" : name;
        if (taken == null || !taken.contains(n)) return n;
        int dot = n.lastIndexOf('.');
        String base = dot > 0 ? n.substring(0, dot) : n;
        String ext = dot > 0 ? n.substring(dot) : "";
        for (int i = 2; i < 1000; i++) {
            String candidate = base + " (" + i + ")" + ext;
            if (!taken.contains(candidate)) return candidate;
        }
        return base + " (" + System.currentTimeMillis() + ")" + ext;
    }

    /** A copy of the same file already in the store: same name and same length. */
    private static File sameCopy(File d, String name, long length) {
        File f = new File(d, name);
        if (f.isFile() && f.length() == length) return f;
        int dot = name.lastIndexOf('.');
        String base = dot > 0 ? name.substring(0, dot) : name;
        String ext = dot > 0 ? name.substring(dot) : "";
        for (int i = 2; i < 1000; i++) {
            File c = new File(d, base + " (" + i + ")" + ext);
            if (!c.isFile()) return null;
            if (c.length() == length) return c;
        }
        return null;
    }

    private static File free(File d, String name) {
        File f = new File(d, name);
        if (!f.exists()) return f;
        int dot = name.lastIndexOf('.');
        String base = dot > 0 ? name.substring(0, dot) : name;
        String ext = dot > 0 ? name.substring(dot) : "";
        for (int i = 2; i < 1000; i++) {
            f = new File(d, base + " (" + i + ")" + ext);
            if (!f.exists()) return f;
        }
        return new File(d, base + " (" + System.currentTimeMillis() + ")" + ext);
    }

    public static String safeName(String name) {
        StringBuilder b = new StringBuilder();
        String n = name == null ? "" : name.trim();
        for (int i = 0; i < n.length() && b.length() < 80; i++) {
            char ch = n.charAt(i);
            if (ch == '/' || ch == '\\' || ch == ':' || ch == '*' || ch == '?' || ch == '"'
                    || ch == '<' || ch == '>' || ch == '|' || ch < ' ') continue;
            b.append(ch);
        }
        String out = b.toString().trim();
        if (out.length() == 0) out = "channels";
        return out;
    }
}
