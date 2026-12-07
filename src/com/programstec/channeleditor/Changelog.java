package com.programstec.channeleditor;

import android.app.Activity;
import android.content.Context;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.app.AlertDialog;
import android.view.ViewGroup;
import android.widget.ScrollView;
import android.widget.TextView;

import com.programstec.channeleditor.core.Fmt;

import java.util.ArrayList;
import java.util.List;

/** The "what changed in this version" page, newest first. */
public class Changelog {

    private static final String KEY_SEEN = "notes_seen_version";

    /** The version the phone is running, or empty when it cannot be read. */
    static String installedVersion(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        } catch (Throwable t) {
            return "";
        }
    }

    /**
     * The page as text: this version's lines and the one before it, nothing older, so the
     * page stays short however long the program lives.
     */
    public static String text(Context c) {
        return text(c, installedVersion(c));
    }

    public static String text(Context c, String current) {
        String[] entries = c.getResources().getStringArray(R.array.changelog);
        StringBuilder b = new StringBuilder();
        for (String entry : entries) {
            int bar = entry.indexOf('|');
            if (bar < 0) continue;
            for (String line : entry.substring(bar + 1).split("\n")) {
                String t = line.trim();
                if (t.length() == 0) continue;
                b.append(t).append('\n');
            }
        }
        return b.toString().trim();
    }

    public static void show(final Activity a) {
        float d = a.getResources().getDisplayMetrics().density;
        int pad = (int) (16 * d + 0.5f);
        TextView tv = new TextView(a);
        tv.setText(text(a));
        tv.setTextSize(16f);
        tv.setTextColor(a.getResources().getColor(R.color.text_main));
        tv.setLineSpacing(4 * d, 1f);
        tv.setPadding(pad, pad, pad, pad * 2);
        ScrollView sv = new ScrollView(a);
        sv.setFillViewport(true);
        sv.addView(tv, new android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        new AlertDialog.Builder(a)
                .setTitle(R.string.changelog_title)
                .setView(sv)
                .setPositiveButton(R.string.btn_close, null)
                .show();
    }

    /** Shows the page once for each version the phone has not seen yet. */
    /** True when the notes hold a line for exactly this version. */
    static boolean hasEntry(Context c, String version) {
        String[] entries = c.getResources().getStringArray(R.array.changelog);
        for (String entry : entries) {
            int bar = entry.indexOf('|');
            if (bar > 0 && entry.substring(0, bar).trim().equals(version)) return true;
        }
        return false;
    }

    public static void showIfNew(Activity a, String version) {
        if (version == null || version.length() == 0) return;
        SharedPreferences p = a.getSharedPreferences(LocaleHelper.PREFS, Context.MODE_PRIVATE);
        if (version.equals(p.getString(KEY_SEEN, ""))) return;
        // Nothing to announce when this build has no notes line of its own yet.
        if (!hasEntry(a, version)) return;
        p.edit().putString(KEY_SEEN, version).apply();
        show(a);
    }

    /** The about box, with a way through to the notes. */
    public static void showAbout(final Activity a, String version) {
        new AlertDialog.Builder(a)
                .setTitle(R.string.btn_about)
                .setMessage(a.getString(R.string.about_text) + "\n"
                        + a.getString(R.string.version_label, Fmt.version(version)))
                .setPositiveButton(R.string.devices_title, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        Devices.show(a);
                    }
                })
                .setNeutralButton(R.string.changelog_title, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        show(a);
                    }
                })
                .setNegativeButton(R.string.btn_close, null)
                .show();
    }
}
