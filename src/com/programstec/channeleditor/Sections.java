package com.programstec.channeleditor;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.view.View;
import android.widget.Toast;

/**
 * The five sections live in one bar at the bottom of every screen, the way True Fit
 * holds its tabs. The channels screen owns everything that needs an open file, so any
 * other screen sends him back there with the section he picked.
 */
public final class Sections {

    public static final int SEC_CHANNELS = 0;
    public static final int SEC_SAT = 1;
    public static final int SEC_FAV = 2;
    public static final int SEC_FILE = 3;
    public static final int SEC_SETTINGS = 4;

    /** No section picked: used on the first screen, where no tab is the current one. */
    public static final int SEC_NONE = -1;

    public static final String EXTRA_PANEL = "panel";

    /** True when the language changed while this screen was covered by settings. */
    public static boolean staleLanguage(Activity a, String shown) {
        return shown != null && !shown.equals(LocaleHelper.getLang(a));
    }

    /** Language, text size and digits in one string: a screen rebuilds when any changes. */
    public static String lookKey(Context c) {
        return LocaleHelper.getLang(c) + "|" + Prefs.fontStep(c)
                + "|" + (Prefs.arabicDigits(c) ? "1" : "0");
    }

    public static boolean staleLook(Activity a, String shown) {
        return shown != null && !shown.equals(lookKey(a));
    }

    /** The file the app has open, so every screen can lead back to the channels list. */
    public static Uri uri;

    /** A plain «رجوع» button on a screen that has no bar: it returns to the screen before it. */
    public static void wireBack(final Activity a) {
        View b = a.findViewById(R.id.btnBack);
        if (b == null) return;
        b.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { a.finish(); }
        });
    }

    private Sections() {
    }

    /** Wires the bar on a screen that is not the channels screen. */
    public static void wire(final Activity a, final int current) {
        View bar = a.findViewById(R.id.bottomBar);
        if (bar == null) return;

        bind(a, R.id.tabSecChannels, current, SEC_CHANNELS);
        bind(a, R.id.tabSecSat, current, SEC_SAT);
        bind(a, R.id.tabSecFav, current, SEC_FAV);
        bind(a, R.id.tabSecFile, current, SEC_FILE);

        View settings = a.findViewById(R.id.tabSecSettings);
        if (settings != null) {
            settings.setSelected(current == SEC_SETTINGS);
            settings.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    if (current != SEC_SETTINGS) a.startActivity(new Intent(a, SettingsActivity.class));
                }
            });
        }
    }

    private static void bind(final Activity a, int id, final int current, final int section) {
        View v = a.findViewById(id);
        if (v == null) return;
        v.setSelected(current == section);
        v.setOnClickListener(new View.OnClickListener() {
            public void onClick(View view) {
                if (current == section) return;
                if (uri == null) {
                    final String text = a.getString(R.string.need_open_first);
                    View line = a.findViewById(R.id.status);
                    if (line != null) {
                        // The screen's own line shows the sentence at once, and the reader says
                        // it once it has finished whatever it was reading.
                        Speak.after(line, text);
                        return;
                    }
                    // A screen with no line of its own: the toast shows it, and the sentence is
                    // spoken after the same wait.
                    Toast.makeText(a, text, Toast.LENGTH_LONG).show();
                    View root = a.getWindow() == null ? null : a.getWindow().getDecorView();
                    if (root != null) Speak.after(root, text);
                    return;
                }
                goChannels(a, section);
            }
        });
    }

    /** Brings the channels screen forward and asks it for the section he picked. */
    private static void goChannels(Activity a, int section) {
        Intent i = new Intent(a, ChannelsActivity.class);
        i.setData(uri);
        i.putExtra(EXTRA_PANEL, section);
        i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        a.startActivity(i);
        a.finish();
    }
}
