package com.programstec.channeleditor;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.wifi.WifiManager;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.Socket;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds the iCon receiver on the home network with no typing: the address that worked last time,
 * then SSDP, then one quick look at port 49152 across the phone's own /24. Everything stays on
 * the local network; nothing is sent anywhere else.
 */
final class LiveLaunch {

    static final String PREFS = "iconprobe";
    static final String LAST_HOST = "last_host";

    private static final String SSDP_HOST = "239.255.255.250";
    private static final int SSDP_PORT = 1900;
    private static final String ST_BOX = "urn:schemas-upnp-org:device:HiMultiScreenServerDevice:1";
    private static final String[] DESC_PATHS = {"/description.xml", "/rootDesc.xml", "/desc.xml", "/"};

    private LiveLaunch() { }

    static final class Box {
        String host;
        String friendly;
        String access;
        String mirror;
    }

    interface Cb {
        void done(Box box, String error);
    }

    /** Runs the whole search off the UI thread and hands back the box's three facts. */
    static void find(final Context ctx, final Cb cb) {
        new Thread(new Runnable() {
            public void run() {
                SharedPreferences sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
                String last = sp.getString(LAST_HOST, null);
                Box b = last == null ? null : describe(last);
                if (b == null) b = viaSsdp();
                if (b == null) b = viaSweep(ctx);
                if (b == null) {
                    cb.done(null, "مش لاقي ريسيفر أيكون على الشبكة. اتأكد إن الموبايل على نفس شبكة الريسيفر.");
                    return;
                }
                sp.edit().putString(LAST_HOST, b.host).apply();
                cb.done(b, null);
            }
        }).start();
    }

    static Intent intentFor(Context ctx, Box b) {
        Intent i = new Intent(ctx, LiveActivity.class);
        i.putExtra("host", b.host);
        i.putExtra("access", b.access);
        i.putExtra("mirror", b.mirror);
        return i;
    }

    /** Reads one host's UPnP description and keeps it only if it is a mirror box we can drive. */
    static Box describe(String ip) {
        if (ip == null || ip.length() == 0) return null;
        for (String path : DESC_PATHS) {
            String body = get("http://" + ip + ":49152" + path);
            if (body == null || body.indexOf("serviceType") < 0) continue;
            String access = controlFor(body, "AccessControlServer");
            String mirror = controlFor(body, "MirrorControlServer");
            if (access == null || mirror == null) continue;
            Box b = new Box();
            b.host = ip;
            b.friendly = first(body, "friendlyName");
            b.access = absolute(ip, access);
            b.mirror = absolute(ip, mirror);
            return b;
        }
        return null;
    }

    private static String absolute(String ip, String path) {
        if (path.startsWith("http")) return path;
        if (!path.startsWith("/")) path = "/" + path;
        return "http://" + ip + ":49152" + path;
    }

    private static String controlFor(String body, String service) {
        Matcher m = Pattern.compile("<service>(.*?)</service>", Pattern.DOTALL).matcher(body);
        while (m.find()) {
            String block = m.group(1);
            if (block.indexOf(service) < 0) continue;
            String ctl = first(block, "controlURL");
            if (ctl != null) return ctl;
        }
        return null;
    }

    private static String first(String body, String tag) {
        Matcher m = Pattern.compile("<" + tag + ">(.*?)</" + tag + ">", Pattern.DOTALL).matcher(body);
        return m.find() ? m.group(1).trim() : null;
    }

    private static String get(String url) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(700);
            c.setReadTimeout(1200);
            c.setRequestProperty("Connection", "close");
            InputStream in = c.getInputStream();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0 && out.size() < 200000) out.write(buf, 0, n);
            in.close();
            return out.toString("UTF-8");
        } catch (Throwable t) {
            return null;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private static List<String> localSubnets(Context ctx) {
        List<String> res = new ArrayList<String>();
        try {
            WifiManager wm = (WifiManager) ctx.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            if (wm != null && wm.getConnectionInfo() != null) {
                int ipInt = wm.getConnectionInfo().getIpAddress();
                if (ipInt != 0) {
                    String ip = String.format(Locale.US, "%d.%d.%d",
                            Integer.valueOf(ipInt & 0xFF), Integer.valueOf((ipInt >> 8) & 0xFF),
                            Integer.valueOf((ipInt >> 16) & 0xFF));
                    if (!res.contains(ip)) res.add(ip);
                }
            }
        } catch (Throwable ignored) { }
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp() || ni.isLoopback()) continue;
                for (InetAddress a : Collections.list(ni.getInetAddresses())) {
                    if (a.getAddress().length != 4) continue;
                    String s = a.getHostAddress();
                    int dot = s.lastIndexOf('.');
                    if (dot < 0) continue;
                    String subnet = s.substring(0, dot);
                    if (subnet.startsWith("127.")) continue;
                    if (!res.contains(subnet)) res.add(subnet);
                }
            }
        } catch (Throwable ignored) { }
        return res;
    }

    private static Box viaSsdp() {
        List<String> hosts = new ArrayList<String>();
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp() || ni.isLoopback()) continue;
                InetAddress local = null;
                for (InetAddress a : Collections.list(ni.getInetAddresses())) {
                    if (a.getAddress().length == 4 && !a.isLoopbackAddress()) { local = a; break; }
                }
                if (local == null) continue;
                DatagramSocket s = null;
                try {
                    s = new DatagramSocket(null);
                    s.bind(new InetSocketAddress(local, 0));
                    s.setSoTimeout(700);
                    String req = "M-SEARCH * HTTP/1.1\r\n"
                            + "HOST: " + SSDP_HOST + ":" + SSDP_PORT + "\r\n"
                            + "MAN: \"ssdp:discover\"\r\n"
                            + "MX: 2\r\n"
                            + "ST: " + ST_BOX + "\r\n\r\n";
                    byte[] b = req.getBytes("UTF-8");
                    s.send(new DatagramPacket(b, b.length, InetAddress.getByName(SSDP_HOST), SSDP_PORT));
                    long end = System.currentTimeMillis() + 2500;
                    byte[] buf = new byte[4096];
                    while (System.currentTimeMillis() < end) {
                        DatagramPacket p = new DatagramPacket(buf, buf.length);
                        try { s.receive(p); } catch (Exception e) { continue; }
                        String text = new String(p.getData(), 0, p.getLength(), "UTF-8");
                        Matcher m = Pattern.compile("(?i)^LOCATION:\\s*(.+)$", Pattern.MULTILINE).matcher(text);
                        if (m.find()) {
                            String loc = m.group(1).trim();
                            String host = hostOf(loc);
                            if (host != null && !hosts.contains(host)) hosts.add(host);
                        }
                    }
                } catch (Throwable ignored) {
                } finally {
                    if (s != null) try { s.close(); } catch (Throwable ignored) { }
                }
            }
        } catch (Throwable ignored) { }
        for (String h : hosts) {
            Box b = describe(h);
            if (b != null) return b;
        }
        return null;
    }

    private static String hostOf(String url) {
        try {
            return new URL(url).getHost();
        } catch (Throwable t) {
            return null;
        }
    }

    /** No answer to SSDP: one quick probe of 49152 across the phone's own /24, 32 at a time. */
    private static Box viaSweep(Context ctx) {
        final List<String> ips = new ArrayList<String>();
        for (String subnet : localSubnets(ctx)) {
            for (int i = 1; i < 255; i++) ips.add(subnet + "." + i);
        }
        if (ips.isEmpty()) return null;
        final List<String> open = Collections.synchronizedList(new ArrayList<String>());
        final int[] next = {0};
        List<Thread> ts = new ArrayList<Thread>();
        for (int t = 0; t < 32; t++) {
            Thread th = new Thread(new Runnable() {
                public void run() {
                    while (true) {
                        String ip;
                        synchronized (ips) {
                            if (next[0] >= ips.size()) return;
                            ip = ips.get(next[0]++);
                        }
                        Socket so = null;
                        try {
                            so = new Socket();
                            so.connect(new InetSocketAddress(ip, 49152), 350);
                            open.add(ip);
                        } catch (Throwable ignored) {
                        } finally {
                            if (so != null) try { so.close(); } catch (Throwable ignored) { }
                        }
                    }
                }
            });
            th.start();
            ts.add(th);
        }
        for (Thread th : ts) {
            try { th.join(9000); } catch (Throwable ignored) { }
        }
        for (String ip : open) {
            Box b = describe(ip);
            if (b != null) return b;
        }
        return null;
    }
}
