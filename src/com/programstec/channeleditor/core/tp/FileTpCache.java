package com.programstec.channeleditor.core.tp;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;

/** Keeps the last good document on the device, used only when the destination is a file. */
public final class FileTpCache implements TpCache {
    private final File dir;
    private final int maxBytes;

    public FileTpCache(File dir, int maxBytes) {
        this.dir = dir;
        this.maxBytes = maxBytes;
        if (dir != null && !dir.exists()) dir.mkdirs();
    }

    public byte[] body(String sourceId) {
        File f = file(sourceId, "body");
        if (f == null || !f.isFile() || f.length() > maxBytes) return null;
        try {
            return read(f, maxBytes);
        } catch (IOException e) {
            return null;
        }
    }

    public String etag(String sourceId) {
        File f = file(sourceId, "etag");
        if (f == null || !f.isFile() || f.length() > 512) return "";
        try {
            return new String(read(f, 512), TpXml.UTF8).trim();
        } catch (IOException e) {
            return "";
        }
    }

    public void store(String sourceId, String etag, byte[] body) {
        if (body == null) return;
        File b = file(sourceId, "body");
        File e = file(sourceId, "etag");
        if (b == null || e == null) return;
        try {
            write(b, body);
            write(e, (etag == null ? "" : etag).getBytes(TpXml.UTF8));
        } catch (IOException ignored) {
            // A cache that cannot be written is not a failure of the download.
        }
    }

    public void clear() {
        File[] all = dir == null ? null : dir.listFiles();
        if (all == null) return;
        for (File f : all) {
            String n = f.getName();
            if (n.endsWith(".body") || n.endsWith(".etag")) f.delete();
        }
    }

    private File file(String sourceId, String kind) {
        if (dir == null || sourceId == null) return null;
        StringBuilder name = new StringBuilder();
        for (int i = 0; i < sourceId.length() && name.length() < 40; i++) {
            char c = sourceId.charAt(i);
            boolean ok = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9')
                    || c == '-' || c == '_';
            name.append(ok ? c : '_');
        }
        return new File(dir, name + "." + kind);
    }

    private static byte[] read(File f, int cap) throws IOException {
        FileInputStream in = new FileInputStream(f);
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                if (out.size() > cap) throw new IOException("too large");
            }
            return out.toByteArray();
        } finally {
            try { in.close(); } catch (IOException ignored) { }
        }
    }

    private static void write(File f, byte[] data) throws IOException {
        FileOutputStream out = new FileOutputStream(f);
        try {
            out.write(data);
        } finally {
            try { out.close(); } catch (IOException ignored) { }
        }
    }
}
