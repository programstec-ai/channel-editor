package com.programstec.channeleditor;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.provider.DocumentsContract;
import android.database.Cursor;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.programstec.channeleditor.core.Dates;
import com.programstec.channeleditor.core.FileStore;
import com.programstec.channeleditor.core.Fmt;

import java.io.File;
import java.io.FileInputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * «الملفات المحفوظة»: النسخ التي يحتفظ بها البرنامج من الملفات التي فُتحت، الأحدث أولًا.
 * الشاشة تعرضها وتستردها وتمسحها وتغيّر اسمها. لا تُحذف نسخة إلا بطلبه هو.
 */
public class SavedFilesActivity extends Activity {

    public static final String EXTRA_MODE = "mode";
    public static final int MODE_VIEW = 0;
    public static final int MODE_DELETE = 1;
    public static final int MODE_RENAME = 2;

    private static final int REQ_TREE_ONE = 31;
    private static final int REQ_TREE_ALL = 32;

    private int mode = MODE_VIEW;
    private File waitingOne;
    private String shownLook;

    @Override
    protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(LocaleHelper.wrap(base));
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (Sections.staleLook(this, shownLook)) { recreate(); return; }
        build();
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Fmt.setArabicDigits(Prefs.arabicDigits(this));
        setContentView(R.layout.activity_saved);
        mode = getIntent().getIntExtra(EXTRA_MODE, MODE_VIEW);
        Titles.set(this, mode == MODE_DELETE ? R.string.delete_file_title
                : mode == MODE_RENAME ? R.string.sf_rename_title : R.string.saved_title);

        findViewById(R.id.btnBack).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { finish(); }
        });
        findViewById(R.id.btnRestoreAll).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { askRestoreAll(); }
        });
        Sections.wire(this, Sections.SEC_NONE);
        shownLook = Sections.lookKey(this);
        build();
    }

    private void build() {
        List<File> all = FileStore.list(this);
        TextView count = (TextView) findViewById(R.id.count);
        count.setText(getString(R.string.saved_count, Fmt.n(all.size()), Fmt.n(FileStore.KEEP)));

        TextView note = (TextView) findViewById(R.id.fullNote);
        note.setVisibility(FileStore.lastPruneAt > 0 ? View.VISIBLE : View.GONE);
        FileStore.lastPruneAt = 0;

        findViewById(R.id.btnRestoreAll).setVisibility(
                mode == MODE_VIEW && !all.isEmpty() ? View.VISIBLE : View.GONE);
        findViewById(R.id.empty).setVisibility(all.isEmpty() ? View.VISIBLE : View.GONE);
        findViewById(R.id.warning).setVisibility(mode == MODE_VIEW ? View.VISIBLE : View.GONE);

        LinearLayout rows = (LinearLayout) findViewById(R.id.rows);
        rows.removeAllViews();
        for (final File f : all) rows.addView(row(f));
    }

    /** One saved file: its name, its size and date, and the way into its three actions. */
    private View row(final File f) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, 6, 0, 6);

        // Tapping the row opens the file itself; the button under it still holds the actions.
        box.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (mode == MODE_DELETE) askDelete(f);
                else if (mode == MODE_RENAME) askRename(f);
                else openSaved(f);
            }
        });
        box.setFocusable(true);

        TextView name = new TextView(this);
        name.setText(shownName(f, FileStore.list(this)));
        name.setTextSize(17);
        name.setTextColor(getResources().getColor(R.color.heading));
        box.addView(name);

        TextView meta = new TextView(this);
        meta.setText(Sizes.human(this, f.length()) + "  " + Dates.stamp(this, f.lastModified()));
        meta.setTextSize(15);
        meta.setTextColor(getResources().getColor(R.color.text_hint));
        box.addView(meta);

        Button action = new Button(this);
        action.setMinHeight(52);
        action.setTextSize(16);
        action.setText(mode == MODE_VIEW ? R.string.row_actions
                : mode == MODE_DELETE ? R.string.act_delete : R.string.act_rename);
        action.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (mode == MODE_DELETE) askDelete(f);
                else if (mode == MODE_RENAME) askRename(f);
                else actionsFor(f);
            }
        });
        box.addView(action, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return box;
    }

    /** «استرداد»، «تعديل الاسم»، «حذف» for one file. */
    private void actionsFor(final File f) {
        CharSequence[] items = {getString(R.string.act_restore),
                getString(R.string.act_rename), getString(R.string.act_delete)};
        new AlertDialog.Builder(this)
                .setTitle(shownName(f, FileStore.list(this)))
                .setItems(items, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        if (which == 0) { waitingOne = f; pickTree(REQ_TREE_ONE); }
                        else if (which == 1) askRename(f);
                        else askDelete(f);
                    }
                })
                .show();
    }

    private void askDelete(final File f) {
        new AlertDialog.Builder(this)
                .setTitle(R.string.delete_file_title)
                .setMessage(R.string.delete_saved_msg)
                .setPositiveButton(R.string.act_delete, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        if (f.delete()) {
                            Toast.makeText(SavedFilesActivity.this, R.string.saved_deleted,
                                    Toast.LENGTH_SHORT).show();
                        }
                        build();
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void askRename(final File f) {
        final EditText in = new EditText(this);
        in.setSingleLine(true);
        in.setText(shownName(f, FileStore.list(this)));
        in.setSelection(in.getText().length());
        new AlertDialog.Builder(this)
                .setTitle(R.string.sf_rename_title)
                .setView(in)
                .setPositiveButton(R.string.rename_save, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        rename(f, in.getText().toString());
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    /**
     * The name as the list reads it: the extension is hidden, because it belongs to the file
     * and is not his to type. A file whose hidden name matches another one keeps its extension
     * on the row, so two files that differ only in extension are never read as the same file.
     */
    private String shownName(File f, List<File> all) {
        String full = f.getName();
        String base = withoutExt(full);
        if (base.length() == 0) return full;
        for (File x : all) {
            if (x == f || x.getName().equals(full)) continue;
            if (withoutExt(x.getName()).equals(base)) return full;
        }
        return base;
    }

    private String withoutExt(String name) {
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    /** The new name keeps the old extension when he leaves it out, and takes (2) when taken. */
    private void rename(File f, String text) {
        String name = FileStore.safeName(text);
        if (name.length() == 0) {
            Toast.makeText(this, R.string.sf_rename_empty, Toast.LENGTH_SHORT).show();
            return;
        }
        String old = f.getName();
        int dot = old.lastIndexOf('.');
        if (dot > 0 && name.lastIndexOf('.') <= 0) name = name + old.substring(dot);

        Set<String> taken = new HashSet<String>();
        for (File x : FileStore.list(this)) if (!x.getName().equals(old)) taken.add(x.getName());
        File dest = new File(FileStore.dir(this), FileStore.freeName(name, taken));
        if (f.renameTo(dest)) {
            Toast.makeText(this, R.string.saved_renamed, Toast.LENGTH_SHORT).show();
        } else {
            Toast.makeText(this, R.string.rename_failed, Toast.LENGTH_SHORT).show();
        }
        build();
    }

    /** «استعادة الملفات»: the whole list into one folder he picks. */
    private void askRestoreAll() {
        int n = FileStore.list(this).size();
        if (n == 0) return;
        new AlertDialog.Builder(this)
                .setTitle(R.string.restore_all)
                .setMessage(getString(R.string.restore_all_msg, Fmt.n(n)))
                .setPositiveButton(R.string.restore_btn, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) { pickTree(REQ_TREE_ALL); }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void pickTree(int req) {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try {
            startActivityForResult(i, req);
        } catch (Throwable t) {
            Toast.makeText(this, R.string.sf_restore_failed, Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        if (requestCode != REQ_TREE_ONE && requestCode != REQ_TREE_ALL) return;
        if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
        Uri tree = data.getData();
        try {
            getContentResolver().takePersistableUriPermission(tree,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        } catch (Throwable ignored) {
        }
        List<File> files = new ArrayList<File>();
        if (requestCode == REQ_TREE_ONE && waitingOne != null) files.add(waitingOne);
        if (requestCode == REQ_TREE_ALL) files.addAll(FileStore.list(this));
        waitingOne = null;
        if (!files.isEmpty()) restore(tree, files);
    }

    /** Writes the copies into the folder, one by one, taking a free name for each. */
    private void restore(final Uri tree, final List<File> files) {
        new Thread(new Runnable() {
            public void run() {
                int done = 0;
                try {
                    String docId = DocumentsContract.getTreeDocumentId(tree);
                    Uri dir = DocumentsContract.buildDocumentUriUsingTree(tree, docId);
                    Set<String> taken = childNames(tree, docId);
                    for (File f : files) {
                        String name = FileStore.freeName(f.getName(), taken);
                        Uri made = DocumentsContract.createDocument(getContentResolver(), dir,
                                mimeFor(name), name);
                        if (made == null) continue;
                        if (copy(f, made)) {
                            taken.add(name);
                            done++;
                        } else {
                            try { DocumentsContract.deleteDocument(getContentResolver(), made); } catch (Throwable ignored) { }
                        }
                    }
                } catch (Throwable t) {
                    done = 0;
                }
                final int n = done;
                runOnUiThread(new Runnable() {
                    public void run() {
                        if (n <= 0) {
                            Toast.makeText(SavedFilesActivity.this, R.string.sf_restore_failed,
                                    Toast.LENGTH_LONG).show();
                        } else if (n == 1) {
                            Toast.makeText(SavedFilesActivity.this, R.string.restore_done_one,
                                    Toast.LENGTH_LONG).show();
                        } else {
                            Toast.makeText(SavedFilesActivity.this,
                                    getString(R.string.restore_done_many, Fmt.n(n)),
                                    Toast.LENGTH_LONG).show();
                        }
                    }
                });
            }
        }).start();
    }

    private Set<String> childNames(Uri tree, String docId) {
        Set<String> out = new HashSet<String>();
        Cursor c = null;
        try {
            Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, docId);
            c = getContentResolver().query(children,
                    new String[]{DocumentsContract.Document.COLUMN_DISPLAY_NAME}, null, null, null);
            while (c != null && c.moveToNext()) {
                String n = c.getString(0);
                if (n != null) out.add(n);
            }
        } catch (Throwable ignored) {
        } finally {
            if (c != null) c.close();
        }
        return out;
    }

    private boolean copy(File from, Uri to) {
        FileInputStream in = null;
        OutputStream out = null;
        try {
            in = new FileInputStream(from);
            out = getContentResolver().openOutputStream(to, "wt");
            if (out == null) return false;
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            out.flush();
            return true;
        } catch (Throwable t) {
            return false;
        } finally {
            try { if (in != null) in.close(); } catch (Throwable ignored) { }
            try { if (out != null) out.close(); } catch (Throwable ignored) { }
        }
    }

    private String mimeFor(String name) {
        String n = name == null ? "" : name.toLowerCase(java.util.Locale.US);
        if (n.endsWith(".xml")) return "text/xml";
        if (n.endsWith(".chl")) return "text/plain";
        return "application/octet-stream";
    }

    /** يفتح النسخة المحفوظة ويدخل على «إدارة الأقمار والترددات» مباشرة. */
    private void openSaved(File f) {
        try {
            getSharedPreferences("channel_editor", MODE_PRIVATE).edit()
                    .putString("last_uri", Uri.fromFile(f).toString()).apply();
            Intent i = new Intent(this, ChannelsActivity.class);
            i.setData(Uri.fromFile(f));
            i.putExtra(Sections.EXTRA_PANEL, Sections.SEC_SAT);
            startActivity(i);
        } catch (Throwable t) {
            Toast.makeText(this, R.string.open_failed, Toast.LENGTH_LONG).show();
        }
    }
}
