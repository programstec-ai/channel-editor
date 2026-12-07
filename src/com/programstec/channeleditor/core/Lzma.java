package com.programstec.channeleditor.core;

import java.io.ByteArrayOutputStream;
import java.io.IOException;

/**
 * LZMA1 "alone" streams, the way the Hello Box 8 stores its preset data:
 * props byte 0x5d (lc 3, lp 0, pb 2), 16 KB dictionary, the uncompressed size in
 * the header and no end marker. Standard tools refuse these streams, so both
 * directions live here.
 */
public final class Lzma {

    /** Set to true to trace the first symbols while debugging a stream. */
    public static boolean DEBUG = false;

    private Lzma() {
    }

    /** Cheap test for the container: first byte 0x5d and a sane header. */
    public static boolean looksLikeAlone(byte[] d) {
        return d != null && d.length > 14 && (d[0] & 0xFF) == 0x5d;
    }

    // ------------------------------------------------------------------ alone

    public static byte[] decodeAlone(byte[] file) throws IOException {
        if (file.length < 14) throw new IOException("short header");
        int props = file[0] & 0xFF;
        if (props >= 9 * 5 * 5) throw new IOException("bad props");
        int lc = props % 9;
        props /= 9;
        int lp = props % 5;
        int pb = props / 5;
        int dict = (file[1] & 0xFF) | ((file[2] & 0xFF) << 8) | ((file[3] & 0xFF) << 16) | ((file[4] & 0xFF) << 24);
        long size = 0;
        for (int i = 12; i >= 5; i--) size = (size << 8) | (file[i] & 0xFF);
        if (size < 0 || size > (1L << 30)) throw new IOException("bad size " + size);
        if (dict <= 0) dict = 1 << 16;
        return decodeStream(file, 13, (int) size, lc, lp, pb, dict);
    }

    public static byte[] encodeAlone(byte[] data) {
        return encodeAlone(data, 1 << 14, 3, 0, 2);
    }

    public static byte[] encodeAlone(byte[] data, int dictSize, int lc, int lp, int pb) {
        byte[] body = encodeStream(data, dictSize, lc, lp, pb);
        byte[] out = new byte[13 + body.length];
        out[0] = (byte) ((pb * 5 + lp) * 9 + lc);
        out[1] = (byte) dictSize;
        out[2] = (byte) (dictSize >>> 8);
        out[3] = (byte) (dictSize >>> 16);
        out[4] = (byte) (dictSize >>> 24);
        long n = data.length;
        for (int i = 0; i < 8; i++) out[5 + i] = (byte) (n >>> (8 * i));
        System.arraycopy(body, 0, out, 13, body.length);
        return out;
    }

    /** Decodes only the first n bytes; used to compare a stream byte range by range. */
    public static byte[] decodePrefix(byte[] file, int n) throws IOException {
        int props = file[0] & 0xFF;
        int lc = props % 9;
        props /= 9;
        int lp = props % 5;
        int pb = props / 5;
        int dict = (file[1] & 0xFF) | ((file[2] & 0xFF) << 8) | ((file[3] & 0xFF) << 16) | ((file[4] & 0xFF) << 24);
        long size = 0;
        for (int i = 12; i >= 5; i--) size = (size << 8) | (file[i] & 0xFF);
        int want = (int) Math.min(size, n);
        return decodeStream(file, 13, want, lc, lp, pb, dict);
    }

    // ---------------------------------------------------------------- decoder

    private static final class RangeDec {
        private final byte[] buf;
        private int pos;
        private long range = 0xFFFFFFFFL;
        private long code;

        RangeDec(byte[] b, int off) {
            buf = b;
            pos = off;
        }

        void init() throws IOException {
            code = 0;
            for (int i = 0; i < 5; i++) code = ((code << 8) | next()) & 0xFFFFFFFFL;
        }

        private int next() throws IOException {
            if (pos >= buf.length) throw new IOException("lzma stream ended");
            return buf[pos++] & 0xFF;
        }

        private void normalize() throws IOException {
            if (range < (1 << 24)) {
                range = (range << 8) & 0xFFFFFFFFL;
                code = ((code << 8) | next()) & 0xFFFFFFFFL;
            }
        }

        int bit(int[] probs, int index) throws IOException {
            int prob = probs[index];
            long bound = (range >>> 11) * prob;
            int symbol;
            if (code < bound) {
                range = bound;
                probs[index] = prob + ((2048 - prob) >>> 5);
                symbol = 0;
            } else {
                range -= bound;
                code -= bound;
                probs[index] = prob - (prob >>> 5);
                symbol = 1;
            }
            normalize();
            return symbol;
        }

        int directBits(int numBits) throws IOException {
            int res = 0;
            for (int i = 0; i < numBits; i++) {
                range >>>= 1;
                if (code >= range) {
                    code -= range;
                    res = (res << 1) | 1;
                } else {
                    res <<= 1;
                }
                normalize();
            }
            return res;
        }
    }

    private static int[] probs(int n) {
        int[] p = new int[n];
        java.util.Arrays.fill(p, 1024);
        return p;
    }

    private static int tree(RangeDec rc, int[] p, int base, int bits) throws IOException {
        int m = 1;
        for (int i = 0; i < bits; i++) m = (m << 1) | rc.bit(p, base + m);
        return m - (1 << bits);
    }

    private static int rtree(RangeDec rc, int[] p, int base, int bits) throws IOException {
        int m = 1;
        int sym = 0;
        for (int i = 0; i < bits; i++) {
            int b = rc.bit(p, base + m);
            m = (m << 1) | b;
            sym |= b << i;
        }
        return sym;
    }

    private static int decodeLen(RangeDec rc, int[] choice, int[] choice2, int[] low, int[] mid, int[] high, int posState)
            throws IOException {
        if (rc.bit(choice, 0) == 0) return tree(rc, low, posState << 3, 3);
        if (rc.bit(choice2, 0) == 0) return 8 + tree(rc, mid, posState << 3, 3);
        return 16 + tree(rc, high, 0, 8);
    }

    public static byte[] decodeStream(byte[] in, int off, int outSize, int lc, int lp, int pb, int dictSize) throws IOException {
        byte[] out = new byte[outSize];
        RangeDec rc = new RangeDec(in, off);
        rc.init();

        int pbMask = (1 << pb) - 1;
        int lpMask = (1 << lp) - 1;

        int[] isMatch = probs(12 << 4);
        int[] isRep = probs(12);
        int[] isRepG0 = probs(12);
        int[] isRepG1 = probs(12);
        int[] isRepG2 = probs(12);
        int[] isRep0Long = probs(12 << 4);
        // matches and repeated matches each have their own length coder
        int[] choice = probs(1);
        int[] choice2 = probs(1);
        int[] low = probs(16 << 3);
        int[] mid = probs(16 << 3);
        int[] high = probs(1 << 8);
        int[] rchoice = probs(1);
        int[] rchoice2 = probs(1);
        int[] rlow = probs(16 << 3);
        int[] rmid = probs(16 << 3);
        int[] rhigh = probs(1 << 8);
        int[][] posSlot = new int[4][];
        for (int i = 0; i < 4; i++) posSlot[i] = probs(1 << 6);
        int[] specPos = probs(115);
        int[] align = probs(1 << 4);
        int[] literal = probs(0x300 << (lc + lp));

        int state = 0;
        int rep0 = 0, rep1 = 0, rep2 = 0, rep3 = 0;
        int pos = 0;

        while (pos < outSize) {
            int posState = pos & pbMask;
            if (rc.bit(isMatch, (state << 4) + posState) == 0) {
                int prevByte = pos > 0 ? (out[pos - 1] & 0xFF) : 0;
                int litState = ((pos & lpMask) << lc) + (prevByte >>> (8 - lc));
                int base = 0x300 * litState;
                int symbol = 1;
                if (state >= 7) {
                    int matchByte = out[pos - rep0 - 1] & 0xFF;
                    do {
                        int matchBit = (matchByte >>> 7) & 1;
                        matchByte = (matchByte << 1) & 0xFF;
                        int bit = rc.bit(literal, base + ((1 + matchBit) << 8) + symbol);
                        symbol = (symbol << 1) | bit;
                        if (matchBit != bit) break;
                    } while (symbol < 0x100);
                }
                while (symbol < 0x100) symbol = (symbol << 1) | rc.bit(literal, base + symbol);
                if (DEBUG && pos < 48) System.err.println("pos " + pos + " literal " + Integer.toHexString(symbol) + " state " + state);
                out[pos++] = (byte) symbol;
                state = state < 4 ? 0 : (state < 10 ? state - 3 : state - 6);
                continue;
            }

            int len;
            if (rc.bit(isRep, state) != 0) {
                if (pos == 0) throw new IOException("rep at start");
                if (rc.bit(isRepG0, state) == 0) {
                    if (rc.bit(isRep0Long, (state << 4) + posState) == 0) {
                        state = state < 7 ? 9 : 11;
                        out[pos] = out[pos - rep0 - 1];
                        pos++;
                        continue;
                    }
                } else {
                    int dist;
                    if (rc.bit(isRepG1, state) == 0) {
                        dist = rep1;
                    } else {
                        if (rc.bit(isRepG2, state) == 0) {
                            dist = rep2;
                        } else {
                            dist = rep3;
                            rep3 = rep2;
                        }
                        rep2 = rep1;
                    }
                    rep1 = rep0;
                    rep0 = dist;
                }
                len = decodeLen(rc, rchoice, rchoice2, rlow, rmid, rhigh, posState) + 2;
                state = state < 7 ? 8 : 11;
            } else {
                rep3 = rep2;
                rep2 = rep1;
                rep1 = rep0;
                len = decodeLen(rc, choice, choice2, low, mid, high, posState) + 2;
                state = state < 7 ? 7 : 10;
                int lenState = len - 2;
                if (lenState > 3) lenState = 3;
                int slot = tree(rc, posSlot[lenState], 0, 6);
                if (DEBUG && pos < 60) System.err.println("  match len " + len + " lenState " + lenState + " slot " + slot + " state " + state);
                if (slot >= 4) {
                    int direct = (slot >>> 1) - 1;
                    rep0 = (2 | (slot & 1)) << direct;
                    if (slot < 14) {
                        rep0 += rtree(rc, specPos, rep0 - slot - 1, direct);
                    } else {
                        rep0 += rc.directBits(direct - 4) << 4;
                        rep0 += rtree(rc, align, 0, 4);
                    }
                } else {
                    rep0 = slot;
                }
            }
            if (DEBUG && pos < 48) System.err.println("pos " + pos + " match len " + len + " dist " + (rep0 + 1));
            if (rep0 < 0 || rep0 >= pos) throw new IOException("bad distance " + rep0 + " at " + pos);
            if (rep0 >= dictSize) throw new IOException("distance beyond dictionary");
            for (int i = 0; i < len && pos < outSize; i++) {
                out[pos] = out[pos - rep0 - 1];
                pos++;
            }
        }
        return out;
    }

    // ---------------------------------------------------------------- encoder

    private static final class RangeEnc {
        byte[] out = new byte[1024];
        int len;
        long low;
        long range = 0xFFFFFFFFL;
        int cache;
        long cacheSize = 1;

        void put(int b) {
            if (len == out.length) {
                byte[] bigger = new byte[out.length * 2];
                System.arraycopy(out, 0, bigger, 0, len);
                out = bigger;
            }
            out[len++] = (byte) b;
        }

        void shiftLow() {
            if (low < 0xFF000000L || low >= (1L << 32)) {
                int carry = (int) (low >>> 32);
                int temp = cache;
                do {
                    put((temp + carry) & 0xFF);
                    temp = 0xFF;
                    cacheSize--;
                } while (cacheSize != 0);
                cache = (int) ((low >>> 24) & 0xFF);
            }
            cacheSize++;
            low = (low & 0x00FFFFFFL) << 8;
        }

        void bit(int[] p, int i, int b) {
            int v = p[i];
            long bound = (range >>> 11) * v;
            if (b == 0) {
                range = bound;
                p[i] = v + ((2048 - v) >>> 5);
            } else {
                low += bound;
                range -= bound;
                p[i] = v - (v >>> 5);
            }
            while (range < (1 << 24)) {
                range = (range << 8) & 0xFFFFFFFFL;
                shiftLow();
            }
        }

        void direct(int v, int n) {
            for (int k = n - 1; k >= 0; k--) {
                range >>>= 1;
                if (((v >>> k) & 1) != 0) low += range;
                while (range < (1 << 24)) {
                    range = (range << 8) & 0xFFFFFFFFL;
                    shiftLow();
                }
            }
        }

        void tree(int[] p, int base, int n, int v) {
            int m = 1;
            for (int k = n - 1; k >= 0; k--) {
                int b = (v >>> k) & 1;
                bit(p, base + m, b);
                m = (m << 1) | b;
            }
        }

        void rtree(int[] p, int base, int n, int v) {
            int m = 1;
            for (int k = 0; k < n; k++) {
                int b = (v >>> k) & 1;
                bit(p, base + m, b);
                m = (m << 1) | b;
            }
        }

        byte[] finish() {
            for (int i = 0; i < 5; i++) shiftLow();
            byte[] r = new byte[len];
            System.arraycopy(out, 0, r, 0, len);
            return r;
        }
    }

    /** Greedy matcher and range coder, the same settings as the reference encoder. */
    static byte[] encodeStream(byte[] data, int dictSize, int lc, int lp, int pb) {
        RangeEnc rc = new RangeEnc();
        int[] isMatch = probs(12 << 4);
        int[] isRep = probs(12);
        int[] lit = probs(0x300 << (lc + lp));
        int[] posSlotP = probs(4 * 64);
        int[] spec = probs(115);
        int[] alignP = probs(16);
        int[] choice = probs(1);
        int[] choice2 = probs(1);
        int[] llow = probs(16 * 8);
        int[] lmid = probs(16 * 8);
        int[] lhigh = probs(256);

        int n = data.length;
        int pos = 0;
        int state = 0;
        int rep0 = 0;
        int pbMask = (1 << pb) - 1;

        java.util.HashMap<Integer, Integer> head = new java.util.HashMap<Integer, Integer>();
        int[] chain = new int[Math.max(n, 1)];
        java.util.Arrays.fill(chain, -1);

        while (pos < n) {
            int posState = pos & pbMask;
            int best = 0;
            int bestDist = 0;
            if (pos + 3 <= n) {
                Integer startObj = head.get(key(data, pos));
                int c = startObj == null ? -1 : startObj.intValue();
                int depth = 0;
                while (c >= 0 && depth < 48 && pos - c <= dictSize) {
                    int l = 0;
                    int max = Math.min(273, n - pos);
                    while (l < max && data[c + l] == data[pos + l]) l++;
                    if (l > best) {
                        best = l;
                        bestDist = pos - c;
                    }
                    c = chain[c];
                    depth++;
                }
            }
            if (best >= 3) {
                rc.bit(isMatch, (state << 4) + posState, 1);
                rc.bit(isRep, state, 0);
                int l = best - 2;
                if (l < 8) {
                    rc.bit(choice, 0, 0);
                    rc.tree(llow, posState * 8, 3, l);
                } else if (l < 16) {
                    rc.bit(choice, 0, 1);
                    rc.bit(choice2, 0, 0);
                    rc.tree(lmid, posState * 8, 3, l - 8);
                } else {
                    rc.bit(choice, 0, 1);
                    rc.bit(choice2, 0, 1);
                    rc.tree(lhigh, 0, 8, l - 16);
                }
                int dist = bestDist - 1;
                int ls = Math.min(l, 3);
                int slot;
                if (dist < 4) {
                    slot = dist;
                } else {
                    int bl = 32 - Integer.numberOfLeadingZeros(dist);
                    slot = 2 * (bl - 1) + ((dist >>> (bl - 2)) & 1);
                }
                rc.tree(posSlotP, ls * 64, 6, slot);
                if (slot >= 4) {
                    int fb = (slot >>> 1) - 1;
                    int base = (2 | (slot & 1)) << fb;
                    int red = dist - base;
                    if (slot < 14) {
                        rc.rtree(spec, base - slot - 1, fb, red);
                    } else {
                        rc.direct(red >>> 4, fb - 4);
                        rc.rtree(alignP, 0, 4, red & 15);
                    }
                }
                rep0 = dist;
                state = state < 7 ? 7 : 10;
                for (int k = 0; k < best; k++) insert(data, pos + k, head, chain, n);
                pos += best;
            } else {
                rc.bit(isMatch, (state << 4) + posState, 0);
                int prev = pos > 0 ? (data[pos - 1] & 0xFF) : 0;
                int base = 0x300 * ((prev >>> (8 - lc)) + ((pos & ((1 << lp) - 1)) << lc));
                int byteVal = data[pos] & 0xFF;
                int symbol = byteVal | 0x100;
                if (state >= 7) {
                    int mb = data[pos - rep0 - 1] & 0xFF;
                    int offs = 0x100;
                    while (symbol < 0x10000) {
                        mb = (mb << 1) & 0xFFFFFFFF;
                        rc.bit(lit, base + offs + (mb & offs) + (symbol >>> 8), (symbol >>> 7) & 1);
                        symbol <<= 1;
                        offs &= ~(mb ^ symbol);
                    }
                } else {
                    while (symbol < 0x10000) {
                        rc.bit(lit, base + (symbol >>> 8), (symbol >>> 7) & 1);
                        symbol <<= 1;
                    }
                }
                state = state < 4 ? 0 : (state < 10 ? state - 3 : state - 6);
                insert(data, pos, head, chain, n);
                pos += 1;
            }
        }
        return rc.finish();
    }

    private static void insert(byte[] data, int i, java.util.HashMap<Integer, Integer> head, int[] chain, int n) {
        if (i + 3 <= n) {
            int k = key(data, i);
            Integer prev = head.get(k);
            chain[i] = prev == null ? -1 : prev.intValue();
            head.put(k, i);
        }
    }

    private static int key(byte[] d, int i) {
        return ((d[i] & 0xFF) << 16) | ((d[i + 1] & 0xFF) << 8) | (d[i + 2] & 0xFF);
    }
}
