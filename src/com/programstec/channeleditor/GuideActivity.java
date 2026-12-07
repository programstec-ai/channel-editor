package com.programstec.channeleditor;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.ListView;

import com.programstec.channeleditor.core.Fmt;

/**
 * The user guide, reached from the settings. One screen of section titles only, one
 * title per row, so the reader says the name of the section and nothing else competes
 * with it; a section opens on its own screen.
 */
public class GuideActivity extends Activity {

    private String shownLook;

    @Override
    protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(LocaleHelper.wrap(base));
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Fmt.setArabicDigits(Prefs.arabicDigits(this));
        setContentView(R.layout.activity_guide);
        Titles.set(this, R.string.section_guide);
        String[] titles = getResources().getStringArray(R.array.guide_titles);
        ListView list = (ListView) findViewById(R.id.list);
        list.setAdapter(new ArrayAdapter<String>(this, R.layout.row_guide, R.id.rowTitle, titles));
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            public void onItemClick(AdapterView<?> parent, View v, int position, long id) {
                Intent i = new Intent(GuideActivity.this, GuideSectionActivity.class);
                i.putExtra(GuideSectionActivity.EXTRA_INDEX, position);
                startActivity(i);
            }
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
