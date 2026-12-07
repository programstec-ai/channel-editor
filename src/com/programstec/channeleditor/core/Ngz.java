package com.programstec.channeleditor.core;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * The .ngz settings file is a gzip'd tar of the receiver's /data folder. The channel
 * database sits at data/db/service.db. Editing keeps every other member byte for byte.
 */
public final class Ngz {
    public static final String DB_PATH = "data/db/service.db";

    private Ngz() {}

    public static boolean isGzip(byte[] head) {
        return head != null && head.length >= 2 && (head[0] & 0xff) == 0x1f && (head[1] & 0xff) == 0x8b;
    }

    public static byte[] gunzip(byte[] gz) throws IOException {
        GZIPInputStream in = new GZIPInputStream(new ByteArrayInputStream(gz));
        ByteArrayOutputStream out = new ByteArrayOutputStream(Math.max(1024, gz.length * 4));
        byte[] buf = new byte[65536];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        in.close();
        return out.toByteArray();
    }

    public static byte[] gzip(byte[] raw) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(Math.max(1024, raw.length / 3));
        GZIPOutputStream gz = new GZIPOutputStream(out);
        gz.write(raw);
        gz.finish();
        gz.close();
        return out.toByteArray();
    }

    public static byte[] extractDb(byte[] gz) throws IOException {
        byte[] tar = gunzip(gz);
        for (Member m : parse(tar)) {
            if (DB_PATH.equals(m.name)) return m.data;
        }
        throw new IOException("service.db not found in archive");
    }

    public static byte[] repack(byte[] gz, byte[] newDb) throws IOException {
        byte[] tar = gunzip(gz);
        List<Member> members = parse(tar);
        boolean replaced = false;
        for (Member m : members) {
            if (DB_PATH.equals(m.name)) { m.data = newDb; replaced = true; }
        }
        if (!replaced) throw new IOException("service.db not found in archive");
        return gzip(build(members));
    }

    static class Member {
        String name;
        byte[] header;
        byte[] data;
        Member(String name, byte[] header, byte[] data) {
            this.name = name; this.header = header; this.data = data;
        }
    }

    static List<Member> parse(byte[] tar) throws IOException {
        List<Member> out = new ArrayList<Member>();
        int off = 0;
        while (off + 512 <= tar.length) {
            byte[] h = Arrays.copyOfRange(tar, off, off + 512);
            if (isZero(h)) break;
            String name = nameOf(h);
            long size = octal(h, 124, 12);
            int dataOff = off + 512;
            if (size < 0 || dataOff + size > tar.length) throw new IOException("bad tar size for " + name);
            byte[] data = Arrays.copyOfRange(tar, dataOff, dataOff + (int) size);
            out.add(new Member(name, h, data));
            off = dataOff + (int) (((size + 511) / 512) * 512);
        }
        return out;
    }

    static byte[] build(List<Member> members) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (Member m : members) {
            byte[] h = m.header.clone();
            setOctal(h, 124, 12, m.data.length);
            for (int i = 148; i < 156; i++) h[i] = ' ';
            long sum = 0;
            for (int i = 0; i < 512; i++) sum += (h[i] & 0xff);
            setChecksum(h, sum);
            out.write(h, 0, 512);
            out.write(m.data, 0, m.data.length);
            int pad = (512 - (m.data.length % 512)) % 512;
            if (pad > 0) out.write(new byte[pad], 0, pad);
        }
        out.write(new byte[1024], 0, 1024);
        return out.toByteArray();
    }

    private static boolean isZero(byte[] b) {
        for (int i = 0; i < b.length; i++) if (b[i] != 0) return false;
        return true;
    }

    private static String nameOf(byte[] h) {
        String base = cstr(h, 0, 100);
        String prefix = cstr(h, 345, 155);
        if (prefix.length() > 0) return prefix + "/" + base;
        return base;
    }

    private static String cstr(byte[] b, int off, int len) {
        int end = off;
        while (end < off + len && b[end] != 0) end++;
        return new String(b, off, end - off, java.nio.charset.Charset.forName("UTF-8"));
    }

    private static long octal(byte[] b, int off, int len) {
        long v = 0;
        int i = off;
        while (i < off + len && (b[i] == ' ' || b[i] == 0)) i++;
        for (; i < off + len; i++) {
            int c = b[i] & 0xff;
            if (c == 0 || c == ' ') break;
            if (c < '0' || c > '7') return -1;
            v = (v << 3) + (c - '0');
        }
        return v;
    }

    private static void setChecksum(byte[] b, long sum) {
        String s = Long.toOctalString(sum);
        while (s.length() < 6) s = "0" + s;
        if (s.length() > 6) s = s.substring(s.length() - 6);
        byte[] sb = s.getBytes(java.nio.charset.Charset.forName("US-ASCII"));
        System.arraycopy(sb, 0, b, 148, 6);
        b[154] = 0;
        b[155] = ' ';
    }

    private static void setOctal(byte[] b, int off, int len, long value) {
        String s = Long.toOctalString(value);
        while (s.length() < len - 1) s = "0" + s;
        if (s.length() > len - 1) s = s.substring(s.length() - (len - 1));
        byte[] sb = s.getBytes(java.nio.charset.Charset.forName("US-ASCII"));
        System.arraycopy(sb, 0, b, off, sb.length);
        b[off + len - 1] = 0;
    }
}
