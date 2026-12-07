package com.programstec.channeleditor;

import android.content.Context;
import android.content.SharedPreferences;

import com.programstec.channeleditor.core.tp.KnownVersions;

/**
 * The two version numbers the app has already told him about. They live in the
 * app's own settings, not in a file: one small number each, nothing else.
 */
public final class KnownVersionsStore implements KnownVersions {
    private static final String FILE = "channel_editor";
    private static final String KEY_CHANNELS = "tp_channels_version";
    private static final String KEY_SATELLITES = "tp_satellites_version";
    private static final String KEY_SEEN = "tp_versions_seen";

    private final SharedPreferences prefs;

    public KnownVersionsStore(Context ctx) {
        prefs = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    public int channelsVersion() { return prefs.getInt(KEY_CHANNELS, 0); }

    public int satellitesVersion() { return prefs.getInt(KEY_SATELLITES, 0); }

    public void remember(int channels, int satellites) {
        prefs.edit()
                .putInt(KEY_CHANNELS, channels)
                .putInt(KEY_SATELLITES, satellites)
                .putBoolean(KEY_SEEN, true)
                .apply();
    }

    /** False on the very first run, so the first look at the list announces nothing. */
    public boolean seen() { return prefs.getBoolean(KEY_SEEN, false); }
}
