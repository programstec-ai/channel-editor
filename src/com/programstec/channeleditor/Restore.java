package com.programstec.channeleditor;

import android.app.Activity;
import android.net.Uri;
import android.widget.Toast;

import com.programstec.channeleditor.core.Backup;
import com.programstec.channeleditor.core.Fmt;

import java.io.InputStream;

/**
 * يشغّل استعادة نسخة احتياطية من ملف اختاره هو، ويقول النتيجة، ويعيد بناء الشاشة
 * حتى تسري الإعدادات المستعادة.
 */
public final class Restore {

    private Restore() {
    }

    public static void run(final Activity a, final Uri uri, final boolean replace) {
        Toast.makeText(a, R.string.rs_working, Toast.LENGTH_SHORT).show();
        Thread t = new Thread(new Runnable() {
            public void run() {
                boolean notBackup = false;
                Backup.Result res = null;
                try {
                    InputStream in = a.getContentResolver().openInputStream(uri);
                    try {
                        res = Backup.restore(a, in, replace);
                    } finally {
                        try { in.close(); } catch (Exception ignored) { }
                    }
                } catch (Backup.NotBackup nb) {
                    notBackup = true;
                } catch (Exception e) {
                    res = null;
                }
                final boolean nb = notBackup;
                final Backup.Result r = res;
                a.runOnUiThread(new Runnable() {
                    public void run() {
                        if (nb) {
                            Toast.makeText(a, R.string.rs_not_backup, Toast.LENGTH_LONG).show();
                            return;
                        }
                        if (r == null) {
                            Toast.makeText(a, R.string.rs_failed, Toast.LENGTH_LONG).show();
                            return;
                        }
                        int msg;
                        if (r.files == 0 && Backup.TYPE_FILES.equals(r.type)) msg = R.string.rs_empty;
                        else if (Backup.TYPE_FILES.equals(r.type)) msg = R.string.rs_done_files;
                        else if (Backup.TYPE_SETTINGS.equals(r.type)) msg = R.string.rs_done_settings;
                        else msg = R.string.rs_done_all;
                        Toast.makeText(a, a.getString(msg, Fmt.n(r.files)), Toast.LENGTH_LONG).show();
                        // The restore is done: the first-run question must not come back on the next start.
                        Backup.markAsked(a);
                        // From the settings screen go back to the main screen instead of building
                        // this one again; the main screen takes the restored settings when it resumes.
                        if (a instanceof SettingsActivity) a.finish();
                        else a.recreate();
                    }
                });
            }
        });
        t.setDaemon(true);
        t.start();
    }
}
