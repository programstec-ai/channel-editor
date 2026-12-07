package com.programstec.channeleditor;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;

import com.programstec.channeleditor.core.Fmt;
import com.programstec.channeleditor.core.Lang;

/** The file menu: everything that reads or writes a file, in one place. */
public class FileOpsActivity extends Activity {

    public static final String EXTRA_ACTION = "action";

    private String shownLang;

    @Override
    protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(LocaleHelper.wrap(base));
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Fmt.setArabicDigits(Prefs.arabicDigits(this));
        setContentView(R.layout.activity_file_ops);
        Titles.set(this, R.string.section_file);
        bind(R.id.btnOpen, "open");
        bind(R.id.btnImport, "import");
        bind(R.id.btnDownload, "download");
        bind(R.id.btnMerge, "merge");
        bind(R.id.btnTpManage, "tpm");
        bind(R.id.btnSave, "save");
        bind(R.id.btnSaveAs, "saveas");
        bind(R.id.btnShare, "share");
        bind(R.id.btnRestore, "restore");
        Sections.wireBack(this);
        Sections.wire(this, Sections.SEC_FILE);
        shownLang = LocaleHelper.getLang(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (Sections.staleLanguage(this, shownLang)) recreate();
    }

    private void bind(int id, final String action) {
        findViewById(id).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                Intent out = new Intent();
                out.putExtra(EXTRA_ACTION, action);
                setResult(RESULT_OK, out);
                finish();
            }
        });
    }
}
