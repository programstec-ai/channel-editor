package com.programstec.channeleditor.core;

import android.content.Context;

import com.programstec.channeleditor.R;

import java.util.Calendar;

/** A date on a saved file, written the way the screen reads it: «٥ ديسمبر ٢٠٢٦، ٦:٤٢ م». */
public final class Dates {

    private Dates() {
    }

    public static String stamp(Context c, long millis) {
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(millis);
        String[] months = c.getResources().getStringArray(R.array.months);
        int m = cal.get(Calendar.MONTH);
        String month = m >= 0 && m < months.length ? months[m] : "";
        String day = Fmt.n(cal.get(Calendar.DAY_OF_MONTH));
        String year = Fmt.n(cal.get(Calendar.YEAR));

        int h24 = cal.get(Calendar.HOUR_OF_DAY);
        String min = Fmt.n(pad(cal.get(Calendar.MINUTE)));
        String am = c.getString(R.string.ampm_am);
        String pm = c.getString(R.string.ampm_pm);
        String time;
        if (am.length() == 0 && pm.length() == 0) {
            time = Fmt.n(h24) + ":" + min;
        } else {
            int h = h24 % 12;
            if (h == 0) h = 12;
            time = Fmt.n(h) + ":" + min + " " + (h24 < 12 ? am : pm);
        }
        return day + " " + month + " " + year + c.getString(R.string.date_comma) + " " + time;
    }

    private static String pad(int v) {
        return v < 10 ? "0" + v : String.valueOf(v);
    }
}
