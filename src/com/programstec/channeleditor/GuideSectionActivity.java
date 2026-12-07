package com.programstec.channeleditor;

import android.app.Activity;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;

import com.programstec.channeleditor.core.Fmt;

/** One section of the guide: its title at the top, then its text, read in order. */
public class GuideSectionActivity extends Activity {

    public static final String EXTRA_INDEX = "index";

    private String shownLook;

    @Override
    protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(LocaleHelper.wrap(base));
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Fmt.setArabicDigits(Prefs.arabicDigits(this));
        setContentView(R.layout.activity_guide_section);
        int index = getIntent() == null ? -1 : getIntent().getIntExtra(EXTRA_INDEX, -1);
        String[] titles = getResources().getStringArray(R.array.guide_titles);
        String[] bodies = getResources().getStringArray(R.array.guide_bodies);
        if (index < 0 || index >= titles.length || index >= bodies.length) { finish(); return; }
        Titles.set(this, titles[index]);
        TextView body = (TextView) findViewById(R.id.body);
        body.setText(bodies[index]);
        body.requestFocus();
        findViewById(R.id.btnGuideBack).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { finish(); }
        });
        Sections.wireBack(this);
        Sections.wire(this, Sections.SEC_SETTINGS);
        shownLook = Sections.lookKey(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (Sections.staleLook(this, shownLook)) recreate();
    }
}
