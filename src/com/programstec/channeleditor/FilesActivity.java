package com.programstec.channeleditor;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.Toast;

import com.programstec.channeleditor.core.Fmt;

/**
 * شاشة «الملفات»: آخر ملف، والملفات المحفوظة، وحذف ملف، وتعديل اسم الملف.
 * الشاشة الرئيسية تبقى للقنوات، وهذه تجمع أوامر الملفات في مكان واحد.
 */
public class FilesActivity extends Activity {

    private static final String PREFS = "channel_editor";
    private static final String KEY_LAST = "last_uri";

    private String shownLook;

    @Override
    protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(LocaleHelper.wrap(base));
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (Sections.staleLook(this, shownLook)) recreate();
        refreshLast();
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Fmt.setArabicDigits(Prefs.arabicDigits(this));
        setContentView(R.layout.activity_files);
        Titles.set(this, R.string.files_title);

        findViewById(R.id.btnLast).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { openLast(); }
        });
        findViewById(R.id.btnSaved).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { openSaved(SavedFilesActivity.MODE_VIEW); }
        });
        findViewById(R.id.btnDelete).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { openSaved(SavedFilesActivity.MODE_DELETE); }
        });
        findViewById(R.id.btnRename).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { openSaved(SavedFilesActivity.MODE_RENAME); }
        });
        findViewById(R.id.btnBack).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { finish(); }
        });

        Sections.wire(this, Sections.SEC_NONE);
        refreshLast();
        shownLook = Sections.lookKey(this);
    }

    /** «آخر ملف» stays dead until a file has been opened once. */
    private void refreshLast() {
        Button b = (Button) findViewById(R.id.btnLast);
        if (b != null) b.setEnabled(prefs().getString(KEY_LAST, null) != null);
    }

    private void openLast() {
        String last = prefs().getString(KEY_LAST, null);
        if (last == null) {
            Toast.makeText(this, R.string.no_last_file, Toast.LENGTH_SHORT).show();
            return;
        }
        Intent i = new Intent(this, ChannelsActivity.class);
        i.setData(Uri.parse(last));
        startActivity(i);
    }

    private void openSaved(int mode) {
        Intent i = new Intent(this, SavedFilesActivity.class);
        i.putExtra(SavedFilesActivity.EXTRA_MODE, mode);
        startActivity(i);
    }

    private SharedPreferences prefs() {
        return getSharedPreferences(PREFS, MODE_PRIVATE);
    }
}
