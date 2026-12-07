package com.programstec.channeleditor;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.content.res.Configuration;

import com.programstec.channeleditor.core.Lang;

import java.util.Locale;

/**
 * Applies the language the user picked inside the app, defaulting to Arabic
 * regardless of the phone's own language.
 */
public final class LocaleHelper {

    public static final String PREFS = "channel_editor";
    public static final String KEY_LANG = "lang";

    private LocaleHelper() {
    }

    public static String getLang(Context c) {
        SharedPreferences p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String raw;
        try {
            raw = p.getString(KEY_LANG, Lang.AR);
        } catch (Throwable t) {
            raw = Lang.AR;
        }
        return Lang.normalize(raw);
    }

    public static void setLang(Context c, String code) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putString(KEY_LANG, Lang.normalize(code)).apply();
    }

    public static Context wrap(Context base) {
        String code = getLang(base);
        Locale locale = new Locale(code);
        Locale.setDefault(locale);
        Configuration cfg = new Configuration(base.getResources().getConfiguration());
        cfg.setLocale(locale);
        cfg.setLayoutDirection(locale);
        // His text-size step multiplies the system scale, so every screen and every
        // dialog follows it without touching a single text size in the layouts.
        cfg.fontScale = base.getResources().getConfiguration().fontScale
                * Prefs.fontScale(Prefs.fontStep(base));
        return base.createConfigurationContext(cfg);
    }

    /** Asks which language to use, then rebuilds the screen in it. */
    public static void showChoice(final Activity a, final Runnable beforeRecreate) {
        new AlertDialog.Builder(a)
                .setTitle(a.getString(R.string.lang_title))
                .setItems(Lang.LABELS, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        String code = Lang.SUPPORTED[which];
                        if (code.equals(getLang(a))) return;
                        setLang(a, code);
                        if (beforeRecreate != null) beforeRecreate.run();
                        a.recreate();
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

}
