package com.programstec.channeleditor.android;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;

import org.json.JSONObject;

/**
 * The optional online route: MyMemory, free and with no account.
 * One short request per name, one at a time, and it stops the moment the
 * service says no rather than hammering it.
 */
public final class OnlineTranslate {

    private static final String ENDPOINT = "https://api.mymemory.translated.net/get?q=";
    private static final int TIMEOUT_MS = 15000;

    /** Set when the service refused, ran out of quota or answered badly. */
    public boolean failed;

    public String translate(String name) {
        failed = false;
        if (name == null || name.trim().length() == 0) return null;
        HttpURLConnection c = null;
        try {
            String url = ENDPOINT + URLEncoder.encode(name.trim(), "UTF-8") + "&langpair=en|ar";
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(TIMEOUT_MS);
            c.setReadTimeout(TIMEOUT_MS);
            c.setRequestProperty("User-Agent", "ChannelEditor/1.7");
            int code = c.getResponseCode();
            if (code != 200) { failed = true; return null; }
            InputStream in = c.getInputStream();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            in.close();
            JSONObject o = new JSONObject(new String(out.toByteArray(), "UTF-8"));
            int status = o.optInt("responseStatus", 200);
            if (status != 200) { failed = true; return null; }
            String text = o.optString("responseData", "");
            if (text.length() == 0) return null;
            return text;
        } catch (Throwable t) {
            failed = true;
            return null;
        } finally {
            if (c != null) c.disconnect();
        }
    }
}
