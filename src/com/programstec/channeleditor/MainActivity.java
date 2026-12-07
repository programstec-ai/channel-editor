package com.programstec.channeleditor;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.Toast;
import android.widget.TextView;

import com.programstec.channeleditor.android.AndroidHttp;
import com.programstec.channeleditor.core.Backup;
import com.programstec.channeleditor.core.Dates;
import com.programstec.channeleditor.core.Fmt;
import com.programstec.channeleditor.core.Lang;
import com.programstec.channeleditor.core.tp.MemoryTpCache;
import com.programstec.channeleditor.core.tp.TpVersionCheck;

public class MainActivity extends Activity {
    private String shownLang;

    private static final int REQ_OPEN = 11;
    private static final int REQ_RESTORE = 12;
    private static final String PREFS = "channel_editor";
    private static final String KEY_LAST = "last_uri";

    private TextView status;
    private Button btnFiles;
    private String versionName = "";

    @Override
    protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(LocaleHelper.wrap(base));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Fmt.setArabicDigits(Prefs.arabicDigits(this));
        setContentView(R.layout.activity_main);
        Titles.set(this, R.string.app_title_full);

        try {
            versionName = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Throwable ignored) {
        }
        if (!askRestoreOnce()) Changelog.showIfNew(this, versionName);
        TextView version = (TextView) findViewById(R.id.version);
        if (version != null) version.setText(getString(R.string.version_label, Fmt.version(versionName)));

        status = (TextView) findViewById(R.id.status);
        btnFiles = (Button) findViewById(R.id.btnFiles);
        Button btnOpen = (Button) findViewById(R.id.btnOpen);
        btnOpen.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { pickFile(); }
        });

        btnFiles.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, FilesActivity.class));
            }
        });

        Button btnLive = (Button) findViewById(R.id.btnLive);
        if (btnLive != null) {
            btnLive.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { openLive(); }
            });
        }

        Button btnTg = (Button) findViewById(R.id.btnTg);
        if (btnTg != null) {
            btnTg.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { startActivity(new Intent(MainActivity.this, TgActivity.class)); }
            });
        }

        findViewById(R.id.btnSettings).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, SettingsActivity.class));
            }
        });
        shownLang = LocaleHelper.getLang(this);

        refreshLast();
        checkListVersion();
        handleIncoming(getIntent());
    }

    /** A file handed to us by another app: opened by view, or shared to us. */
    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIncoming(intent);
    }

    private void handleIncoming(Intent intent) {
        if (intent == null) return;
        Uri uri = intent.getData();
        if (uri == null && intent.hasExtra(Intent.EXTRA_STREAM)) {
            Object extra = intent.getParcelableExtra(Intent.EXTRA_STREAM);
            if (extra instanceof Uri) uri = (Uri) extra;
        }
        if (uri == null) return;
        // A backup tapped in a file manager: the app opens and the restore starts here.
        if (uri.toString().toLowerCase().endsWith(Backup.EXT)) {
            // The backup is used once: drop the intent so a rebuilt screen does not offer it again.
            setIntent(new Intent());
            askRestoreFrom(uri);
            return;
        }
        try {
            int flags = intent.getFlags() & (Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            getContentResolver().takePersistableUriPermission(uri, flags);
        } catch (Exception ignored) {
        }
        prefs().edit().putString(KEY_LAST, uri.toString()).apply();
        refreshLast();
        openFile(uri);
    }

    /** A backup file handed to us from outside: warn first when there is something to replace. */
    private void askRestoreFrom(final Uri uri) {
        boolean has = false;
        try {
            has = getSharedPreferences(LocaleHelper.PREFS, MODE_PRIVATE).getAll().size() > 0;
        } catch (Throwable ignored) {
        }
        if (!has) {
            Restore.run(this, uri, true);
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.rs_title)
                .setMessage(R.string.rs_replace_warn)
                .setPositiveButton(R.string.btn_restore_backup, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) { Restore.run(MainActivity.this, uri, true); }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    /**
     * One small request when the app opens, for the version document only. Nothing
     * is downloaded here, and an offline phone gets no message at all.
     */
    private void checkListVersion() {
        if (!TpConfig.hasVersionCheck()) return;
        final KnownVersionsStore known = new KnownVersionsStore(this);
        Thread worker = new Thread(new Runnable() {
            public void run() {
                final TpVersionCheck.Update update =
                        TpVersionCheck.checkForUpdate(new AndroidHttp(), TpConfig.VERSION_URL, known,
                                new MemoryTpCache());
                if (update.mask == TpVersionCheck.NONE) return;
                runOnUiThread(new Runnable() {
                    public void run() { showUpdate(update, known); }
                });
            }
        });
        worker.setDaemon(true);
        worker.start();
    }

    private void showUpdate(final TpVersionCheck.Update update, final KnownVersionsStore known) {
        if (isFinishing()) return;
        if (!known.seen()) {
            known.remember(update.channelsVersion, update.satellitesVersion);
            return;
        }
        int both = TpVersionCheck.CHANNELS | TpVersionCheck.SATELLITES;
        int title = update.mask == both ? R.string.update_both
                : (update.mask & TpVersionCheck.CHANNELS) != 0 ? R.string.update_channels
                : R.string.update_satellites;
        String detail = getString(R.string.update_detail, Fmt.n(update.version), update.date);
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(detail)
                .setPositiveButton(R.string.close, new android.content.DialogInterface.OnClickListener() {
                    public void onClick(android.content.DialogInterface d, int which) {
                        known.remember(update.channelsVersion, update.satellitesVersion);
                    }
                })
                .setOnCancelListener(new android.content.DialogInterface.OnCancelListener() {
                    public void onCancel(android.content.DialogInterface d) {
                        known.remember(update.channelsVersion, update.satellitesVersion);
                    }
                })
                .show();
    }

    private void refreshLast() {
        String last = prefs().getString(KEY_LAST, null);
        // The hint has its own line in the layout; this one stays empty so it is not read twice.
        if (last == null) status.setText("");
    }

    private SharedPreferences prefs() {
        return getSharedPreferences(PREFS, MODE_PRIVATE);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (Sections.staleLanguage(this, shownLang)) recreate();
    }

    private void pickFile() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        startActivityForResult(i, REQ_OPEN);
    }

    private void openLast() {
        String last = prefs().getString(KEY_LAST, null);
        if (last == null) { status.setText(R.string.no_last_file); return; }
        openFile(Uri.parse(last));
    }

    private void openFile(final Uri uri) {
        keepCopy(uri);
        Intent i = new Intent(this, ChannelsActivity.class);
        i.setData(uri);
        startActivity(i);
    }

    /** Copies the opened file into the app's own store, so it can be opened again later. */
    private void keepCopy(final Uri uri) {
        if (uri == null || "file".equals(uri.getScheme())) {
            try {
                String p = uri == null ? "" : uri.getPath();
                if (p != null && com.programstec.channeleditor.core.FileStore.holds(this, new java.io.File(p))) return;
            } catch (Exception ignored) {
            }
        }
        final String name = com.programstec.channeleditor.android.FileSession.displayName(this, uri);
        Thread t = new Thread(new Runnable() {
            public void run() {
                java.io.InputStream in = null;
                try {
                    in = getContentResolver().openInputStream(uri);
                } catch (Exception ignored) {
                }
                com.programstec.channeleditor.core.FileStore.keep(MainActivity.this, in, name);
            }
        });
        t.setDaemon(true);
        t.start();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_RESTORE) {
            if (resultCode == RESULT_OK && data != null && data.getData() != null) restoreFrom(data.getData());
            return;
        }
        if (requestCode != REQ_OPEN || resultCode != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        int flags = data.getFlags() & (Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        try {
            getContentResolver().takePersistableUriPermission(uri, flags);
        } catch (Exception ignored) {
        }
        prefs().edit().putString(KEY_LAST, uri.toString()).apply();
        refreshLast();
        openFile(uri);
    }


    private void showText(String title, String text) {
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(text)
                .setPositiveButton(R.string.close, null)
                .show();
    }

    /** أول تشغيل بعد إعادة التثبيت: يسأل هل يريد استعادة نسخة احتياطية، ويسأل مرة واحدة. */
    private boolean askRestoreOnce() {
        try {
            if (!com.programstec.channeleditor.core.Backup.freshInstall(this)) return false;
            com.programstec.channeleditor.core.Backup.markAsked(this);
        } catch (Throwable t) {
            return false;
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.rs_title)
                .setMessage(R.string.rs_ask)
                .setPositiveButton(R.string.rs_choose, new android.content.DialogInterface.OnClickListener() {
                    public void onClick(android.content.DialogInterface d, int which) { askRestoreList(); }
                })
                .setNegativeButton(R.string.rs_later, null)
                .show();
        return true;
    }

    /** The backups already in the folder, listed inside the app: no file picker. */
    private void askRestoreList() {
        final java.util.List<com.programstec.channeleditor.core.BackupFolder.Entry> all =
                com.programstec.channeleditor.core.BackupFolder.list(this);
        if (all.isEmpty()) {
            Toast.makeText(this, R.string.rs_list_empty, Toast.LENGTH_LONG).show();
            return;
        }
        String[] rows = new String[all.size()];
        for (int i = 0; i < all.size(); i++) {
            com.programstec.channeleditor.core.BackupFolder.Entry e = all.get(i);
            rows[i] = backupTypeName(e.type) + " \u00b7 " + Dates.stamp(this, e.modified);
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.rs_list_title)
                .setItems(rows, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        com.programstec.channeleditor.core.BackupFolder.Entry e = all.get(which);
                        askRestoreFrom(e.uri);
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    /** The type name shown against a backup in the list. */
    private String backupTypeName(String type) {
        if (Backup.TYPE_SETTINGS.equals(type)) return getString(R.string.rs_type_settings);
        if (Backup.TYPE_FILES.equals(type)) return getString(R.string.rs_type_files);
        return getString(R.string.rs_type_all);
    }

    private void pickRestoreFile() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            startActivityForResult(i, REQ_RESTORE);
        } catch (Exception e) {
            Toast.makeText(this, R.string.rs_failed, Toast.LENGTH_LONG).show();
        }
    }

    private void restoreFrom(final Uri uri) {
        Restore.run(this, uri, false);
    }

    /** Finds the receiver on the home network and opens the picture, with no typing at all. */
    private void openLive() {
        if (status != null) status.setText(R.string.live_wait);
        LiveLaunch.find(this, new LiveLaunch.Cb() {
            public void done(final LiveLaunch.Box box, final String error) {
                runOnUiThread(new Runnable() {
                    public void run() {
                        if (box == null) {
                            if (status != null) status.setText(error);
                            return;
                        }
                        startActivity(LiveLaunch.intentFor(MainActivity.this, box));
                    }
                });
            }
        });
    }
}
