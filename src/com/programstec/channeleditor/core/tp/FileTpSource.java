package com.programstec.channeleditor.core.tp;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;

/**
 * A transponder file the user picked on the device. It goes through exactly the
 * same compare and merge path as a download; the only difference is that the
 * bytes come from a file instead of a request. The file is read into memory and
 * never modified, and it is not copied anywhere.
 */
public final class FileTpSource implements TpSource {
    public static final String ID = "file";
    public static final int MAX_BYTES = 2 * 1024 * 1024;

    private final File file;
    private final byte[] data;
    private final String name;

    public FileTpSource(File file) {
        this.file = file;
        this.data = null;
        this.name = file == null ? "" : file.getName();
    }

    /** A file already read into memory, such as one picked through a content provider. */
    public FileTpSource(byte[] data, String name) {
        this.file = null;
        this.data = data;
        this.name = name == null ? "" : name;
    }

    public String id() { return ID; }

    public String expectedContentType() { return "xml"; }

    public int maxBytes() { return MAX_BYTES; }

    /** No request is made; http may be null. */
    public TpResult fetch(Http http, TpCache cache) {
        byte[] body = data;
        if (body == null) {
            if (file == null || !file.isFile() || file.length() <= 0 || file.length() > MAX_BYTES) {
                return new TpResult(TpResult.FAILED, null);
            }
            try {
                body = read(file);
            } catch (IOException e) {
                return new TpResult(TpResult.FAILED, null);
            }
        }
        if (body.length == 0 || body.length > MAX_BYTES) return new TpResult(TpResult.FAILED, null);
        try {
            TpList list = TpXml.parse(body, 0);
            list.sourceId = ID;
            list.sourceName = name;
            return new TpResult(TpResult.OK, list, body);
        } catch (IOException e) {
            return new TpResult(TpResult.BAD_RESPONSE, null);
        } catch (RuntimeException e) {
            return new TpResult(TpResult.BAD_RESPONSE, null);
        }
    }

    private static byte[] read(File f) throws IOException {
        FileInputStream in = new FileInputStream(f);
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                if (out.size() > MAX_BYTES) throw new IOException("too large");
            }
            return out.toByteArray();
        } finally {
            try { in.close(); } catch (IOException ignored) { }
        }
    }
}
