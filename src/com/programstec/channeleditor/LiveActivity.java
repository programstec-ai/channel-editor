package com.programstec.channeleditor;

import android.app.Activity;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.media.MediaCodec;
import android.media.MediaFormat;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.nio.ByteBuffer;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * 1.15: the box pushes H.264 to us over UDP 8888 and AAC over UDP 8890.
 * This screen receives the video, decodes it with MediaCodec and draws it on a
 * SurfaceView, so the picture shows inside our own app. Audio is received and
 * counted only in this build.
 */
public class LiveActivity extends Activity implements SurfaceHolder.Callback {

    private SurfaceView sv;
    private TextView statsView;
    private Surface surface;

    private static final String ACCESS = "urn:schemas-upnp-org:service:AccessControlServer:1";

    private String host;
    private String accessCtl;
    private String mirrorCtl;
    private String remoteId;
    private String myIp;
    private boolean helloOk;
    private Button retryBtn;

    private volatile boolean running;
    private Thread worker;
    private DatagramSocket videoSock;
    private DatagramSocket audioSock;
    private MediaCodec codec;
    private int width;
    private int height;

    private byte[] sps;
    private byte[] pps;
    private volatile long frames;
    private volatile long skipped;
    private volatile long bytesIn;
    private volatile long audioPackets;
    private volatile long audioBytes;
    private long startedAt;
    private long lastStats;
    private long lastFrames;
    private long lastBytes;
    private long lastAudio;
    private long lastFrameAt;
    private long errors;
    private long pts;
    private int resets;
    private volatile boolean needReset;
    private volatile long audioFrames;
    private volatile long audioErrors;
    private MediaCodec aCodec;
    private AudioTrack track;
    private int aRate = 44100;
    private int aChannels = 2;
    private final ByteArrayOutputStream aBuf = new ByteArrayOutputStream(8192);
    private Thread statsThread;
    private boolean mirrorStarted;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ByteArrayOutputStream frame = new ByteArrayOutputStream(200000);

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_live);
        sv = (SurfaceView) findViewById(R.id.surface);
        statsView = (TextView) findViewById(R.id.liveStats);
        Button stop = (Button) findViewById(R.id.liveStop);
        stop.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { finish(); }
        });
        retryBtn = (Button) findViewById(R.id.liveRetry);
        retryBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                retryBtn.setVisibility(View.GONE);
                stop();
                start();
            }
        });
        host = getIntent().getStringExtra("host");
        accessCtl = getIntent().getStringExtra("access");
        mirrorCtl = getIntent().getStringExtra("mirror");
        remoteId = storedRemoteId();
        myIp = localIp();
        sv.getHolder().addCallback(this);
        statsView.setText("الريسيفر " + host + " · الموبايل " + myIp);
    }

    public void surfaceCreated(SurfaceHolder h) { surface = h.getSurface(); start(); }

    @Override
    protected void onPause() {
        stop();
        super.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (surface != null && surface.isValid()) start();
    }

    /** Nothing leaves the home network: the box address must be private. */
    private static boolean isPrivate(String ip) {
        if (ip == null) return false;
        if (ip.startsWith("10.") || ip.startsWith("192.168.")) return true;
        if (ip.startsWith("172.")) {
            try {
                int second = Integer.parseInt(ip.split("[.]")[1]);
                return second >= 16 && second <= 31;
            } catch (Throwable t) { return false; }
        }
        return false;
    }
    public void surfaceChanged(SurfaceHolder h, int f, int w, int hh) { }
    public void surfaceDestroyed(SurfaceHolder h) { stop(); surface = null; }

    @Override
    protected void onDestroy() {
        stop();
        super.onDestroy();
    }

    /**
     * One fixed id per phone, kept in the app's own settings and reused on every run. Byebye
     * does not clear the ClientID the box keeps, so a fresh random id each run would make the
     * box look like a stranger holds the session.
     */
    private String storedRemoteId() {
        android.content.SharedPreferences sp = getSharedPreferences("iconprobe", MODE_PRIVATE);
        String saved = sp.getString("remote_id", null);
        if (saved != null && saved.length() >= 11) return saved;
        String fresh = newRemoteId();
        sp.edit().putString("remote_id", fresh).apply();
        return fresh;
    }

    private String newRemoteId() {
        String seed = null;
        try {
            seed = android.provider.Settings.Secure.getString(getContentResolver(),
                    android.provider.Settings.Secure.ANDROID_ID);
        } catch (Throwable t) { }
        if (seed == null || seed.length() == 0) seed = String.valueOf(System.currentTimeMillis());
        try {
            byte[] d = java.security.MessageDigest.getInstance("SHA-256").digest(seed.getBytes("UTF-8"));
            return String.format(Locale.US, "02:%02X:%02X:%02X:%02X:%02X",
                    Integer.valueOf(d[0] & 0xFF), Integer.valueOf(d[1] & 0xFF), Integer.valueOf(d[2] & 0xFF),
                    Integer.valueOf(d[3] & 0xFF), Integer.valueOf(d[4] & 0xFF));
        } catch (Throwable t) {
            return "02:49:43:4E:50:52";
        }
    }

    private static String localIp() {
        try {
            List<NetworkInterface> all = Collections.list(NetworkInterface.getNetworkInterfaces());
            for (NetworkInterface ni : all) {
                if (!ni.isUp() || ni.isLoopback()) continue;
                for (java.net.InetAddress a : Collections.list(ni.getInetAddresses())) {
                    if (a.isLoopbackAddress() || a.getAddress().length != 4) continue;
                    String s = a.getHostAddress();
                    if (s.startsWith("192.168.") || s.startsWith("10.") || s.startsWith("172.")) return s;
                }
            }
            for (NetworkInterface ni : all) {
                if (!ni.isUp() || ni.isLoopback()) continue;
                for (java.net.InetAddress a : Collections.list(ni.getInetAddresses())) {
                    if (a.isLoopbackAddress() || a.getAddress().length != 4) continue;
                    return a.getHostAddress();
                }
            }
        } catch (Throwable t) { }
        return "0.0.0.0";
    }

    private void start() {
        if (running) return;
        running = true;
        frames = 0; skipped = 0; bytesIn = 0; audioPackets = 0; audioBytes = 0;
        startedAt = System.currentTimeMillis();
        lastStats = startedAt;
        lastFrameAt = startedAt;
        pts = 0;
        errors = 0;
        worker = new Thread(new Runnable() { public void run() { loop(); } });
        worker.start();
        statsThread = new Thread(new Runnable() { public void run() { statsLoop(); } });
        statsThread.start();
    }

    private void stop() {
        running = false;
        try { if (videoSock != null) videoSock.close(); } catch (Throwable t) { }
        try { if (audioSock != null) audioSock.close(); } catch (Throwable t) { }
        Thread w = worker;
        worker = null;
        if (w != null) { try { w.join(1500); } catch (Throwable t) { } }
        Thread st = statsThread;
        statsThread = null;
        if (st != null) { try { st.join(1200); } catch (Throwable t) { } }
        releaseCodec();
        releaseAudio();
        sps = null;
        pps = null;
        frame.reset();
        if (mirrorStarted) {
            soap(mirrorCtl, "urn:schemas-upnp-org:service:MirrorControlServer:1", "StopMirror",
                    "<RemoteID>" + remoteId + "</RemoteID>");
            mirrorStarted = false;
        }
        if (helloOk && accessCtl != null) {
            soap(accessCtl, "urn:schemas-upnp-org:service:AccessControlServer:1", "Byebye",
                    "<RemoteID>" + remoteId + "</RemoteID>");
        }
        helloOk = false;
    }

    private DatagramSocket bind(int port) {
        try {
            DatagramSocket s = new DatagramSocket(null);
            s.setReuseAddress(true);
            s.setReceiveBufferSize(512 * 1024);
            s.bind(new InetSocketAddress(port));
            s.setSoTimeout(1000);
            return s;
        } catch (Throwable t) {
            note("فتح UDP " + port + " فشل: " + t);
            return null;
        }
    }

    private void loop() {
        videoSock = bind(8888);
        audioSock = bind(8890);
        if (videoSock == null) { note("مش قادر أفتح 8888، فوقفت."); return; }
        final DatagramSocket as = audioSock;
        if (as != null) {
            new Thread(new Runnable() {
                public void run() {
                    byte[] buf = new byte[4096];
                    DatagramPacket p = new DatagramPacket(buf, buf.length);
                    while (running) {
                        try {
                            p.setLength(buf.length);
                            as.receive(p);
                            audioPackets++;
                            audioBytes += p.getLength();
                            onAudio(buf, p.getLength());
                        } catch (SocketTimeoutException te) { continue; }
                        catch (Throwable t) { return; }
                    }
                }
            }).start();
        }
        if (!isPrivate(host)) { note("عنوان الريسيفر مش على الشبكة المحلية، فوقفت."); running = false; return; }
        if (!beginSession()) { running = false; return; }
        String param = mirrorParam();
        String set = soap(mirrorCtl, "urn:schemas-upnp-org:service:MirrorControlServer:1",
                "SetMirrorParameter", "<RemoteID>" + remoteId + "</RemoteID><MirrorParameter>" + param + "</MirrorParameter>");
        String start = soap(mirrorCtl, "urn:schemas-upnp-org:service:MirrorControlServer:1",
                "StartMirror", "<RemoteID>" + remoteId + "</RemoteID>");
        mirrorStarted = start != null && start.indexOf("<MirrorStatus>1</MirrorStatus>") >= 0;
        note("Hello " + (set != null ? "ok" : "لا") + " · StartMirror " + (mirrorStarted ? "1" : "مش 1"));

        byte[] buf = new byte[16384];
        DatagramPacket p = new DatagramPacket(buf, buf.length);
        while (running) {
            if (needReset) {
                needReset = false;
                releaseCodec();
                sps = null;
                pps = null;
                frame.reset();
                resets++;
                if (resets >= 2 && mirrorStarted) {
                    resets = 0;
                    note("الصورة واقفة، بطلب من الريسيفر يبدأ من جديد.");
                    soap(mirrorCtl, "urn:schemas-upnp-org:service:MirrorControlServer:1", "StopMirror",
                            "<RemoteID>" + remoteId + "</RemoteID>");
                    soap(mirrorCtl, "urn:schemas-upnp-org:service:MirrorControlServer:1", "SetMirrorParameter",
                            "<RemoteID>" + remoteId + "</RemoteID><MirrorParameter>" + mirrorParam() + "</MirrorParameter>");
                    soap(mirrorCtl, "urn:schemas-upnp-org:service:MirrorControlServer:1", "StartMirror",
                            "<RemoteID>" + remoteId + "</RemoteID>");
                } else {
                    note("الديكودر وقف، بعيد تشغيله من أول فريم.");
                }
            }
            try {
                p.setLength(buf.length);
                videoSock.receive(p);
            } catch (SocketTimeoutException te) {
                if (codec != null) { try { drain(); } catch (Throwable t) { } }
                tick();
                continue;
            } catch (Throwable t) {
                break;
            }
            int n = p.getLength();
            bytesIn += n;
            if (n <= 12) continue;
            int seq = ((buf[3] & 0xFF) << 8) | (buf[2] & 0xFF);
            boolean last = (buf[1] & 0x80) != 0;
            frame.write(buf, 12, n - 12);
            if (!last && frame.size() < 400000) { tick(); continue; }
            byte[] f = frame.toByteArray();
            frame.reset();
            if (f.length < 12) { tick(); continue; }
            int len = le32(f, 8);
            int end = 12 + ((len > 0 && len <= f.length - 12) ? len : (f.length - 12));
            decode(f, 12, end - 12);
            tick();
        }
    }

    /**
     * Take the mirror session, in this order: read who holds it, proceed if the slot is free or
     * ours, otherwise tell the box the old client left (Byebye with that id) and try Hello again.
     * One more round after two seconds, then a clear message and a retry button.
     */
    private boolean beginSession() {
        String lastOther = "";
        for (int attempt = 1; attempt <= 2; attempt++) {
            if (!running) return false;
            String holder = holderNow();
            if (holder.length() == 0 || holder.equals("0") || holder.equals(remoteId)) {
                if (hello()) return true;
            } else {
                lastOther = holder;
                note("الجلسة ماسكها " + holder + " · بقول للريسيفر إنها خرجت.");
                soap(accessCtl, ACCESS, "Byebye", "<RemoteID>" + holder + "</RemoteID>");
                if (hello()) {
                    String after = holderNow();
                    if (after.length() == 0 || after.equals("0") || after.equals(remoteId)) return true;
                    lastOther = after;
                }
            }
            if (attempt < 2) { try { Thread.sleep(2000); } catch (Throwable t) { } }
        }
        showConflict(lastOther);
        return false;
    }

    private String mirrorParam() {
        return "fps=15,resend=0,cip=" + myIp + ",cport=8888,video_play=1,audio_play=1,source=h264";
    }

    /** The box's own record of which client holds the mirror session. */
    private String holderNow() {
        String v = queryVar(mirrorCtl, "HI_UPNP_VAR_CLIENTID");
        if (v == null) v = "";
        return v.trim();
    }

    /** Hello with our stable id. True only when the box answers with a free slot or our id. */
    private boolean hello() {
        String reply = soap(accessCtl, ACCESS, "Hello",
                "<RemoteID>" + remoteId + "</RemoteID><RemoteIP>" + myIp + "</RemoteIP>"
                        + "<Version>3.0.1.0</Version><DeviceInfo>IconProbe</DeviceInfo><SDKVersion>24</SDKVersion>");
        if (reply == null) { note("الريسيفر مش بيرد على Hello."); return false; }
        String current = tagOf(reply, "CurrentRemoteID").trim();
        if (current.length() == 0 || current.equals("0") || current.equals(remoteId)) {
            helloOk = true;
            return true;
        }
        return false;
    }

    private void showConflict(String other) {
        final String who = (other == null || other.length() == 0) ? "عميل تاني" : other;
        ui.post(new Runnable() {
            public void run() {
                if (isFinishing()) return;
                statsView.setText("مش قادر أبدأ العرض: الريسيفر ماسكه " + who
                        + ".\nاقفل التطبيق التاني أو استنى شوية، وبعدها دوس «حاول تاني».");
                retryBtn.setVisibility(View.VISIBLE);
            }
        });
    }

    private void decode(byte[] d, int off, int len) {
        try {
            if (codec == null) {
                if (!findParams(d, off, len)) return;
                if (!initCodec()) return;
            }
            drain();                                    // never let finished output pile up
            int in = codec.dequeueInputBuffer(10000);
            if (in < 0) { drain(); in = codec.dequeueInputBuffer(10000); }
            if (in < 0) { skipped++; return; }
            ByteBuffer ib = codec.getInputBuffer(in);
            if (ib == null) { skipped++; return; }
            ib.clear();
            ib.put(d, off, len);
            pts += 33333;                               // increasing timestamps keep the surface moving
            codec.queueInputBuffer(in, 0, len, pts, 0);
            drain();
        } catch (MediaCodec.CodecException ce) {
            errors++;
            skipped++;
            needReset = true;
        } catch (Throwable t) {
            errors++;
            skipped++;
        }
    }

    private void drain() {
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        while (true) {
            int out = codec.dequeueOutputBuffer(info, 0);
            if (out >= 0) {
                codec.releaseOutputBuffer(out, true);
                frames++;
                lastFrameAt = System.currentTimeMillis();
            } else if (out == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                MediaFormat f = codec.getOutputFormat();
                width = f.getInteger("width", width);
                height = f.getInteger("height", height);
            } else {
                break;
            }
        }
    }

    /** Pull SPS and PPS out of an Annex-B frame. */
    private boolean findParams(byte[] d, int off, int len) {
        int i = off;
        while (i + 4 < off + len) {
            int sc = startCodeAt(d, i, off + len);
            if (sc < 0) { i++; continue; }
            int nal = d[i + sc] & 0x1F;
            int next = i + sc;
            int j = next + 1;
            int endOfNal = off + len;
            while (j + 3 < off + len) {
                if (startCodeAt(d, j, off + len) > 0) { endOfNal = j; break; }
                j++;
            }
            if (nal == 7 && sps == null) sps = copyOf(d, next, endOfNal);
            else if (nal == 8 && pps == null) pps = copyOf(d, next, endOfNal);
            i = endOfNal;
            if (sps != null && pps != null) return true;
        }
        return sps != null && pps != null;
    }

    private static int startCodeAt(byte[] d, int i, int end) {
        if (i + 3 < end && d[i] == 0 && d[i + 1] == 0 && d[i + 2] == 1) return 3;
        if (i + 4 < end && d[i] == 0 && d[i + 1] == 0 && d[i + 2] == 0 && d[i + 3] == 1) return 4;
        return -1;
    }

    private static byte[] copyOf(byte[] d, int from, int to) {
        byte[] r = new byte[Math.max(0, to - from)];
        System.arraycopy(d, from, r, 0, r.length);
        return r;
    }

    private static byte[] withStartCode(byte[] nal) {
        byte[] r = new byte[nal.length + 4];
        r[0] = 0; r[1] = 0; r[2] = 0; r[3] = 1;
        System.arraycopy(nal, 0, r, 4, nal.length);
        return r;
    }

    private boolean initCodec() {
        int[] dim = spsSize(sps);
        width = dim[0];
        height = dim[1];
        if (width <= 0 || height <= 0) { width = 1280; height = 720; }
        try {
            MediaFormat f = MediaFormat.createVideoFormat("video/avc", width, height);
            f.setByteBuffer("csd-0", ByteBuffer.wrap(withStartCode(sps)));
            f.setByteBuffer("csd-1", ByteBuffer.wrap(withStartCode(pps)));
            codec = MediaCodec.createDecoderByType("video/avc");
            codec.configure(f, surface, null, 0);
            codec.start();
            note("ديكودر H.264 بدأ · " + width + "×" + height);
            return true;
        } catch (Throwable t) {
            note("الديكودر فشل: " + t);
            releaseCodec();
            return false;
        }
    }

    private void releaseCodec() {
        MediaCodec c = codec;
        codec = null;
        if (c != null) {
            try { c.stop(); } catch (Throwable t) { }
            try { c.release(); } catch (Throwable t) { }
        }
    }

    /** 8890 carries ADTS AAC after the 12-byte packet header: decode it and play it. */
    private void onAudio(byte[] b, int n) {
        int off = 12;
        for (int i = off; i + 1 < n; i++) {
            if ((b[i] & 0xFF) == 0xFF && (b[i + 1] & 0xF0) == 0xF0) { off = i; break; }
        }
        if (off >= n) return;
        aBuf.write(b, off, n - off);
        byte[] all = aBuf.toByteArray();
        int pos = 0;
        while (true) {
            if (all.length - pos < 7) break;
            if ((all[pos] & 0xFF) != 0xFF || (all[pos + 1] & 0xF0) != 0xF0) { pos++; continue; }
            int len = ((all[pos + 3] & 0x03) << 11) | ((all[pos + 4] & 0xFF) << 3) | ((all[pos + 5] & 0xFF) >> 5);
            if (len < 7 || all.length - pos < len) break;
            if (aCodec == null && !initAudio(all, pos)) { pos += len; continue; }
            feedAudio(all, pos + 7, len - 7);
            pos += len;
        }
        aBuf.reset();
        if (pos < all.length) aBuf.write(all, pos, all.length - pos);
    }

    private boolean initAudio(byte[] d, int p) {
        try {
            int freqIdx = ((d[p + 2] & 0x3F) >> 2) & 0x0F;
            int chans = ((d[p + 2] & 0x01) << 2) | ((d[p + 3] & 0xC0) >> 6);
            int[] rates = {96000, 88200, 64000, 48000, 44100, 32000, 24000, 22050, 16000, 12000, 11025, 8000, 7350};
            aRate = freqIdx < rates.length ? rates[freqIdx] : 44100;
            aChannels = chans > 0 ? chans : 2;
            byte[] csd = new byte[2];
            csd[0] = (byte) ((2 << 3) | (freqIdx >> 1));
            csd[1] = (byte) (((freqIdx & 1) << 7) | (aChannels << 3));
            MediaFormat f = MediaFormat.createAudioFormat("audio/mp4a-latm", aRate, aChannels);
            f.setByteBuffer("csd-0", ByteBuffer.wrap(csd));
            aCodec = MediaCodec.createDecoderByType("audio/mp4a-latm");
            aCodec.configure(f, null, null, 0);
            aCodec.start();
            int mask = aChannels == 1 ? AudioFormat.CHANNEL_OUT_MONO : AudioFormat.CHANNEL_OUT_STEREO;
            int min = AudioTrack.getMinBufferSize(aRate, mask, AudioFormat.ENCODING_PCM_16BIT);
            track = new AudioTrack(AudioManager.STREAM_MUSIC, aRate, mask,
                    AudioFormat.ENCODING_PCM_16BIT, Math.max(min, 16384), AudioTrack.MODE_STREAM);
            track.play();
            note("صوت AAC بدأ · " + aRate + " هرتز · " + aChannels + " قناة");
            return true;
        } catch (Throwable t) {
            note("ديكودر الصوت فشل: " + t);
            releaseAudio();
            return false;
        }
    }

    private void feedAudio(byte[] d, int off, int len) {
        try {
            drainAudio();
            int in = aCodec.dequeueInputBuffer(4000);
            if (in < 0) { drainAudio(); in = aCodec.dequeueInputBuffer(4000); }
            if (in < 0) { audioErrors++; return; }
            ByteBuffer ib = aCodec.getInputBuffer(in);
            if (ib == null) { audioErrors++; return; }
            ib.clear();
            int n = Math.min(len, ib.remaining());
            ib.put(d, off, n);
            aCodec.queueInputBuffer(in, 0, n, 0, 0);
            drainAudio();
        } catch (Throwable t) {
            audioErrors++;
        }
    }

    private void drainAudio() {
        if (aCodec == null) return;
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        while (true) {
            int out = aCodec.dequeueOutputBuffer(info, 0);
            if (out >= 0) {
                ByteBuffer ob = aCodec.getOutputBuffer(out);
                if (ob != null && info.size > 0 && track != null) {
                    byte[] pcm = new byte[info.size];
                    ob.position(info.offset);
                    ob.get(pcm, 0, info.size);
                    track.write(pcm, 0, pcm.length);
                    audioFrames++;
                }
                aCodec.releaseOutputBuffer(out, false);
            } else if (out == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                MediaFormat f = aCodec.getOutputFormat();
                aRate = f.getInteger("sample-rate", aRate);
            } else {
                break;
            }
        }
    }

    private void releaseAudio() {
        MediaCodec c = aCodec;
        aCodec = null;
        if (c != null) {
            try { c.stop(); } catch (Throwable t) { }
            try { c.release(); } catch (Throwable t) { }
        }
        AudioTrack t = track;
        track = null;
        if (t != null) {
            try { t.pause(); } catch (Throwable x) { }
            try { t.flush(); } catch (Throwable x) { }
            try { t.release(); } catch (Throwable x) { }
        }
        aBuf.reset();
    }

    /** Rates are sampled once a second on their own thread, not when packets happen to arrive. */
    private void statsLoop() {
        while (running) {
            try { Thread.sleep(1000); } catch (Throwable t) { return; }
            if (!running) return;
            long now = System.currentTimeMillis();
            long dt = Math.max(200, now - lastStats);
            long f = frames, b = bytesIn, a = audioPackets, s = skipped;
            long df = f - lastFrames;
            long db = b - lastBytes;
            long da = a - lastAudio;
            lastFrames = f;
            lastBytes = b;
            lastAudio = a;
            lastStats = now;
            if (df == 0 && b > 0 && now - lastFrameAt > 2000) needReset = true;
            final String text = String.format(Locale.US,
                    "%d×%d · %d إطار/ث · %d كيلوبت/ث · إطارات %d · تخطّي %d · صوت %d حزمة · %d إطار صوت · أخطاء %d/%d",
                    Integer.valueOf(width), Integer.valueOf(height),
                    Long.valueOf(df * 1000 / dt), Long.valueOf(db * 8 / dt),
                    Long.valueOf(f), Long.valueOf(s),
                    Long.valueOf(a), Long.valueOf(audioFrames),
                    Long.valueOf(errors), Long.valueOf(audioErrors));
            ui.post(new Runnable() {
                public void run() { if (!isFinishing()) statsView.setText(text); }
            });
        }
    }

    /** Kept for the packet loops: the once-a-second sampler owns the numbers now. */
    private void tick() { }

    private void note(final String s) {
        ui.post(new Runnable() { public void run() { statsView.setText(s); } });
    }

    private static int le32(byte[] b, int o) {
        return (b[o] & 0xFF) | ((b[o + 1] & 0xFF) << 8) | ((b[o + 2] & 0xFF) << 16) | ((b[o + 3] & 0xFF) << 24);
    }

    /** Minimal SPS parse: width and height from the first SPS NAL. */
    private static int[] spsSize(byte[] nal) {
        try {
            Bits r = new Bits(nal, 1);
            int profile = r.u(8);
            r.u(8);
            r.u(8);
            r.ue();
            if (profile == 100 || profile == 110 || profile == 122 || profile == 244 || profile == 44
                    || profile == 83 || profile == 86 || profile == 118 || profile == 128 || profile == 138
                    || profile == 139 || profile == 134 || profile == 135) {
                int chroma = r.ue();
                if (chroma == 3) r.u(1);
                r.ue();
                r.ue();
                r.u(1);
                if (r.u(1) == 1) {
                    int lists = chroma == 3 ? 12 : 8;
                    for (int i = 0; i < lists; i++) {
                        if (r.u(1) == 1) skipScalingList(r, i < 6 ? 16 : 64);
                    }
                }
            }
            r.ue();
            int poc = r.ue();
            if (poc == 0) r.ue();
            else if (poc == 1) {
                r.u(1);
                r.se();
                r.se();
                int n = r.ue();
                for (int i = 0; i < n; i++) r.se();
            }
            r.ue();
            r.u(1);
            int wMbs = r.ue() + 1;
            int hMbs = r.ue() + 1;
            int frameMbsOnly = r.u(1);
            if (frameMbsOnly == 0) r.u(1);
            r.u(1);
            int cl = 0, cr = 0, ct = 0, cb = 0;
            if (r.u(1) == 1) {
                cl = r.ue(); cr = r.ue(); ct = r.ue(); cb = r.ue();
            }
            int subW = 2, subH = 2;
            int w = wMbs * 16 - (cl + cr) * subW;
            int h = (2 - frameMbsOnly) * hMbs * 16 - (ct + cb) * subH * (2 - frameMbsOnly);
            if (w <= 0 || h <= 0) return new int[]{0, 0};
            return new int[]{w, h};
        } catch (Throwable t) {
            return new int[]{0, 0};
        }
    }

    private static void skipScalingList(Bits r, int size) {
        int last = 8, next = 8;
        for (int i = 0; i < size; i++) {
            if (next != 0) next = (last + r.se() + 256) % 256;
            last = next == 0 ? last : next;
        }
    }

    /** Bit reader for exp-Golomb fields in an SPS. */
    private static final class Bits {
        private final byte[] d;
        private int pos;
        Bits(byte[] d, int byteOffset) { this.d = d; this.pos = byteOffset * 8; }
        int u(int n) {
            int v = 0;
            for (int i = 0; i < n; i++) {
                int bit = 0;
                int idx = pos >> 3;
                if (idx < d.length) bit = (d[idx] >> (7 - (pos & 7))) & 1;
                v = (v << 1) | bit;
                pos++;
            }
            return v;
        }
        int ue() {
            int zeros = 0;
            while (u(1) == 0 && zeros < 32) zeros++;
            if (zeros == 0) return 0;
            return (1 << zeros) - 1 + u(zeros);
        }
        int se() {
            int v = ue();
            return ((v & 1) == 1) ? (v + 1) / 2 : -(v / 2);
        }
    }

    private String queryVar(String ctl, String name) {
        String r = soap(ctl, "urn:schemas-upnp-org:control-1-0", "QueryStateVariable",
                "<u:varName>" + name + "</u:varName>");
        if (r == null) return null;
        return tagOf(r, "return");
    }

    private static String tagOf(String xml, String name) {
        if (xml == null) return "";
        String low = xml.toLowerCase(Locale.US);
        String open = "<" + name.toLowerCase(Locale.US) + ">";
        int a = low.indexOf(open);
        if (a < 0) return "";
        int st = a + open.length();
        int e = low.indexOf("</" + name.toLowerCase(Locale.US) + ">", st);
        if (e < 0) return "";
        return xml.substring(st, e).trim();
    }

    private String soap(String ctl, String type, String action, String args) {
        if (ctl == null) return null;
        HttpURLConnection c = null;
        try {
            URL u = new URL(ctl);
            String body = "<?xml version=\"1.0\" encoding=\"utf-8\"?>"
                    + "<s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\" "
                    + "s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\"><s:Body>"
                    + "<u:" + action + " xmlns:u=\"" + type + "\">" + args + "</u:" + action + ">"
                    + "</s:Body></s:Envelope>";
            byte[] bb = body.getBytes("UTF-8");
            c = (HttpURLConnection) u.openConnection();
            c.setConnectTimeout(4000);
            c.setReadTimeout(4000);
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "text/xml; charset=\"utf-8\"");
            c.setRequestProperty("SOAPACTION", "\"" + type + "#" + action + "\"");
            c.setRequestProperty("Connection", "close");
            OutputStream os = c.getOutputStream();
            os.write(bb);
            os.flush();
            os.close();
            int code = c.getResponseCode();
            InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
            String text = readAll(in);
            return "HTTP " + code + " " + text;
        } catch (Throwable t) {
            return null;
        } finally {
            try { if (c != null) c.disconnect(); } catch (Throwable t) { }
        }
    }

    private static String readAll(InputStream in) {
        if (in == null) return "";
        try {
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
            in.close();
            return new String(b.toByteArray(), "UTF-8");
        } catch (Throwable t) {
            return "";
        }
    }
}
