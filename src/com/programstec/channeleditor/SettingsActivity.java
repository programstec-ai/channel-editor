package com.programstec.channeleditor;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.provider.DocumentsContract;
import android.view.View;
import android.widget.Button;
import android.widget.Toast;

import com.programstec.channeleditor.core.Backup;
import com.programstec.channeleditor.core.BackupFolder;
import com.programstec.channeleditor.core.Dates;
import com.programstec.channeleditor.core.FileStore;
import com.programstec.channeleditor.core.Fmt;
import com.programstec.channeleditor.core.Lang;

import java.util.List;

/** The settings menu: language, the keys page, the supported devices and about the app. */
public class SettingsActivity extends Activity {

    private static final int REQ_STORAGE = 41;

    private String shownLang;
    private String pendingBackup;

    @Override
    protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(LocaleHelper.wrap(base));
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (Sections.staleLook(this, shownLang)) recreate();
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Fmt.setArabicDigits(Prefs.arabicDigits(this));
        setContentView(R.layout.activity_settings);
        Titles.set(this, R.string.section_settings);
        findViewById(R.id.btnFontSize).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { chooseFontSize(); }
        });
        findViewById(R.id.btnDigits).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                boolean on = !Prefs.arabicDigits(SettingsActivity.this);
                Prefs.setArabicDigits(SettingsActivity.this, on);
                Fmt.setArabicDigits(on);
                updateSettingButtons();
                Toast.makeText(SettingsActivity.this,
                        getString(R.string.digits_done, getString(on ? R.string.digits_on : R.string.digits_off)),
                        Toast.LENGTH_SHORT).show();
                recreate();
            }
        });
        findViewById(R.id.btnBackup).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                boolean on = !Prefs.backupBeforeSave(SettingsActivity.this);
                Prefs.setBackupBeforeSave(SettingsActivity.this, on);
                updateSettingButtons();
                Toast.makeText(SettingsActivity.this,
                        getString(R.string.backup_done, getString(on ? R.string.digits_on : R.string.digits_off)),
                        Toast.LENGTH_SHORT).show();
            }
        });
        findViewById(R.id.btnBackupRestore).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { askBackupRestore(); }
        });
        updateSettingButtons();
        findViewById(R.id.btnLang).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { LocaleHelper.showChoice(SettingsActivity.this, null); }
        });
        findViewById(R.id.btnBack).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { finish(); }
        });
        findViewById(R.id.btnGuide).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                startActivity(new android.content.Intent(SettingsActivity.this, GuideActivity.class));
            }
        });
        findViewById(R.id.btnAbout).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                String version = "";
                try {
                    version = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
                } catch (Throwable ignored) {
                }
                Changelog.showAbout(SettingsActivity.this, version);
            }
        });
        shownLang = Sections.lookKey(this);
    }

    /** «حجم الخط: عادي», «الأرقام العربية: متوقفة», «نسخة احتياطية قبل الحفظ: متوقفة». */
    private void updateSettingButtons() {
        Button f = (Button) findViewById(R.id.btnFontSize);
        if (f != null) {
            f.setText(getString(R.string.font_now, getString(fontNameRes(Prefs.fontStep(this)))));
        }
        Button d = (Button) findViewById(R.id.btnDigits);
        if (d != null) {
            d.setText(getString(R.string.digits_now,
                    getString(Prefs.arabicDigits(this) ? R.string.digits_on : R.string.digits_off)));
        }
        Button b = (Button) findViewById(R.id.btnBackup);
        if (b != null) {
            b.setText(getString(R.string.backup_now,
                    getString(Prefs.backupBeforeSave(this) ? R.string.digits_on : R.string.digits_off)));
        }
    }

    private int fontNameRes(int step) {
        switch (step) {
            case 0: return R.string.font_small;
            case 2: return R.string.font_large;
            case 3: return R.string.font_xlarge;
            default: return R.string.font_normal;
        }
    }

    private void chooseFontSize() {
        final int[] names = {R.string.font_small, R.string.font_normal,
                R.string.font_large, R.string.font_xlarge};
        String[] labels = new String[names.length];
        for (int i = 0; i < names.length; i++) labels[i] = getString(names[i]);
        new AlertDialog.Builder(this)
                .setTitle(R.string.btn_font_size)
                .setSingleChoiceItems(labels, Prefs.fontStep(this), new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        Prefs.setFontStep(SettingsActivity.this, which);
                        d.dismiss();
                        recreate();
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    /** «النسخ الاحتياطي والاستعادة»: ثلاثة أنواع من النسخ، والاستعادة، في مكان واحد. */
    private void askBackupRestore() {
        String[] labels = {getString(R.string.bk_item_settings), getString(R.string.bk_item_all),
                getString(R.string.bk_item_files), getString(R.string.bk_item_restore)};
        new AlertDialog.Builder(this)
                .setTitle(R.string.btn_backup_restore)
                .setItems(labels, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        if (which == 3) { askRestore(); return; }
                        String type = which == 0 ? Backup.TYPE_SETTINGS
                                : which == 1 ? Backup.TYPE_ALL : Backup.TYPE_FILES;
                        if (Backup.TYPE_FILES.equals(type) && FileStore.list(SettingsActivity.this).isEmpty()) {
                            Toast.makeText(SettingsActivity.this, R.string.bk_empty, Toast.LENGTH_LONG).show();
                            return;
                        }
                        startBackup(type);
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    /** Writes the backup into the fixed folder; Android 7 to 9 asks for the storage permission once. */
    private void startBackup(String type) {
        if (BackupFolder.needsPermission()
                && checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            pendingBackup = type;
            requestPermissions(new String[]{android.Manifest.permission.WRITE_EXTERNAL_STORAGE},
                    REQ_STORAGE);
            return;
        }
        runBackup(type);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] granted) {
        super.onRequestPermissionsResult(requestCode, permissions, granted);
        if (requestCode != REQ_STORAGE) return;
        String type = pendingBackup;
        pendingBackup = null;
        if (granted.length > 0 && granted[0] == android.content.pm.PackageManager.PERMISSION_GRANTED) {
            runBackup(type);
        } else {
            Toast.makeText(this, R.string.bk_failed, Toast.LENGTH_LONG).show();
        }
    }

    /** One backup, off the UI thread, with the cause logged when it fails. */
    private void runBackup(final String type) {
        Toast.makeText(this, R.string.bk_working, Toast.LENGTH_SHORT).show();
        Thread t = new Thread(new Runnable() {
            public void run() {
                String name = null;
                try {
                    name = BackupFolder.save(SettingsActivity.this, type);
                } catch (Exception e) {
                    android.util.Log.e("SettingsActivity", "backup of type " + type + " failed", e);
                }
                final String done = name;
                runOnUiThread(new Runnable() {
                    public void run() {
                        int msg;
                        String arg = done;
                        if (done == null) msg = R.string.bk_failed;
                        else if (BackupFolder.lastSaveUsedAppFolder) {
                            msg = R.string.bk_fallback;
                            arg = BackupFolder.lastSavePath;
                        } else msg = R.string.bk_done;
                        Toast.makeText(SettingsActivity.this,
                                done == null ? getString(msg) : getString(msg, arg),
                                Toast.LENGTH_LONG).show();
                    }
                });
            }
        });
        t.setDaemon(true);
        t.start();
    }

    /** «استعادة نسخة»: قائمة النسخ الموجودة في المجلد الثابت، من غير منتقي ملفات. */
    private void askRestore() {
        final List<BackupFolder.Entry> all = BackupFolder.list(this);
        if (all.isEmpty()) {
            Toast.makeText(this, R.string.rs_list_empty, Toast.LENGTH_LONG).show();
            return;
        }
        String[] rows = new String[all.size()];
        for (int i = 0; i < all.size(); i++) {
            BackupFolder.Entry e = all.get(i);
            rows[i] = typeName(e.type) + " · " + Dates.stamp(this, e.modified);
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.rs_list_title)
                .setItems(rows, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) { confirmRestore(all.get(which)); }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    /** The type name shown against a backup in the list. */
    private String typeName(String type) {
        if (Backup.TYPE_SETTINGS.equals(type)) return getString(R.string.rs_type_settings);
        if (Backup.TYPE_FILES.equals(type)) return getString(R.string.rs_type_files);
        return getString(R.string.rs_type_all);
    }

    /** Restoring replaces what is here now, so the warning comes first when there is something to replace. */
    private void confirmRestore(final BackupFolder.Entry e) {
        if (!hasSomethingToReplace()) {
            Restore.run(this, e.uri, true);
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.rs_title)
                .setMessage(R.string.rs_replace_warn)
                .setPositiveButton(R.string.btn_restore_backup, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        Restore.run(SettingsActivity.this, e.uri, true);
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private boolean hasSomethingToReplace() {
        try {
            if (!FileStore.list(this).isEmpty()) return true;
            return getSharedPreferences(LocaleHelper.PREFS, MODE_PRIVATE).getAll().size() > 0;
        } catch (Throwable t) {
            return false;
        }
    }
}
