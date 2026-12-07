package com.programstec.channeleditor;

import android.app.Activity;
import android.app.Application;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.LayerDrawable;
import android.os.Bundle;

/**
 * Puts the faint night sky behind every screen, in one place, over the plain gradient the
 * theme already sets. If the sky cannot be built for any reason the gradient stays and the
 * screen opens as before: the sky is decoration, never a reason to fail.
 */
public class CeApp extends Application {

    @Override
    public void onCreate() {
        super.onCreate();
        registerActivityLifecycleCallbacks(new ActivityLifecycleCallbacks() {
            public void onActivityCreated(Activity a, Bundle saved) {
                sky(a);
            }

            public void onActivityStarted(Activity a) {
            }

            public void onActivityResumed(Activity a) {
                // The bar leaves the screen while a dialog is up and comes back after it.
                Bars.install(a);
            }

            public void onActivityPaused(Activity a) {
            }

            public void onActivityStopped(Activity a) {
            }

            public void onActivitySaveInstanceState(Activity a, Bundle saved) {
            }

            public void onActivityDestroyed(Activity a) {
            }
        });
    }

    private static void sky(Activity a) {
        try {
            Drawable base = a.getResources().getDrawable(R.drawable.bg_page, a.getTheme());
            a.getWindow().setBackgroundDrawable(new LayerDrawable(new Drawable[]{base, new NightSky(a, null)}));
        } catch (Throwable ignored) {
            // the plain gradient stays
        }
    }
}
