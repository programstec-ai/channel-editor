package com.programstec.channeleditor;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;

/**
 * The group and the channel on Telegram, with the note about writing a real name.
 * The links are plain https addresses, so Android hands them to Telegram when it is
 * installed and to the browser when it is not. No address is put in any label.
 */
public class TgActivity extends Activity {

    private static final String GROUP_URL = "https://t.me/SatelliteDevicesScreenReaders";
    private static final String CHANNEL_URL = "https://t.me/ProgramsIconIron";

    @Override
    protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(LocaleHelper.wrap(base));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_tg);
        Sections.wireBack(this);
        Titles.set(this, R.string.btn_tg_join);

        Button group = (Button) findViewById(R.id.btnTgGroup);
        Button channel = (Button) findViewById(R.id.btnTgChannel);
        group.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { open(GROUP_URL); }
        });
        channel.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { open(CHANNEL_URL); }
        });
    }

    private void open(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (ActivityNotFoundException ignored) {
            // Nothing on the phone opens the address: no message, nothing happens.
        }
    }
}
