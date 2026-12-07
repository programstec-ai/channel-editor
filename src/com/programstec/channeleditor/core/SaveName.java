package com.programstec.channeleditor.core;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Builds the name of a saved copy: base_YYYY-MM-DD.ext, with a counter when taken. */
public final class SaveName {

    private SaveName() {}

    /** Today's date on the phone, always Latin digits. */
    public static String today() {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
    }

    /**
     * The name for a saved copy. counter 1 gives base_date.ext, 2 gives
     * base_date_2.ext, and so on. The extension is kept exactly as it was.
     */
    public static String dated(String originalName, String date, int counter) {
        String name = originalName == null ? "" : originalName.trim();
        if (name.length() == 0) name = "channels.nsvc";
        String base = name;
        String ext = "";
        int dot = name.lastIndexOf('.');
        if (dot > 0 && dot < name.length() - 1) {
            base = name.substring(0, dot);
            ext = name.substring(dot);
        }
        String suffix = counter <= 1 ? "" : "_" + counter;
        return base + "_" + date + suffix + ext;
    }

    public static String dated(String originalName, String date) {
        return dated(originalName, date, 1);
    }
}
