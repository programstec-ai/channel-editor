package com.programstec.channeleditor;

import android.content.Context;
import android.content.SharedPreferences;

/** The three things he can set on the settings screen, kept between runs. */
public final class Prefs {

    private static final String KEY_FONT = "font_step";
    private static final String KEY_DIGITS = "arabic_digits";
    private static final String KEY_BACKUP = "backup_before_save";
    private static final String KEY_ARABIZE_METHOD = "arabize_method";

    /** صغير، عادي، كبير، كبير جدًا — عادي is the size the app has always used. */
    private static final float[] SCALES = {0.85f, 1.0f, 1.15f, 1.30f};

    public static final int FONT_STEPS = SCALES.length;
    public static final int FONT_NORMAL = 1;

    private Prefs() {
    }

    private static SharedPreferences p(Context c) {
        return c.getSharedPreferences(LocaleHelper.PREFS, Context.MODE_PRIVATE);
    }

    public static int fontStep(Context c) {
        int v;
        try {
            v = p(c).getInt(KEY_FONT, FONT_NORMAL);
        } catch (Throwable t) {
            v = FONT_NORMAL;
        }
        return v < 0 || v >= SCALES.length ? FONT_NORMAL : v;
    }

    public static void setFontStep(Context c, int step) {
        p(c).edit().putInt(KEY_FONT, step).apply();
    }

    public static float fontScale(int step) {
        return step < 0 || step >= SCALES.length ? 1.0f : SCALES[step];
    }

    /**
     * On by default, as he asked. The default only reaches an install that has never
     * stored this key: a phone where the button was tapped keeps what it stored.
     */
    public static boolean arabicDigits(Context c) {
        try {
            return p(c).getBoolean(KEY_DIGITS, true);
        } catch (Throwable t) {
            return true;
        }
    }

    public static void setArabicDigits(Context c, boolean on) {
        p(c).edit().putBoolean(KEY_DIGITS, on).apply();
    }

    /**
     * On by default, as he asked. The default only reaches an install that has never
     * stored this key: a phone where the button was tapped keeps what it stored.
     */
    public static boolean backupBeforeSave(Context c) {
        try {
            return p(c).getBoolean(KEY_BACKUP, true);
        } catch (Throwable t) {
            return true;
        }
    }

    public static void setBackupBeforeSave(Context c, boolean on) {
        p(c).edit().putBoolean(KEY_BACKUP, on).apply();
    }

    /** 0 = words then rules, 1 = the dictionary only, 2 = the letter rules only. */
    public static int arabizeMethod(Context c) {
        int v;
        try {
            v = p(c).getInt(KEY_ARABIZE_METHOD, 0);
        } catch (Throwable t) {
            v = 0;
        }
        return v < 0 || v > 2 ? 0 : v;
    }

    public static void setArabizeMethod(Context c, int method) {
        p(c).edit().putInt(KEY_ARABIZE_METHOD, method).apply();
    }
}
