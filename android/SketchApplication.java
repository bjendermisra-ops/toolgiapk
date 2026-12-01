package com.allinone.pdf.image.tools.calculator;

import android.app.Application;
import android.content.Context;

/** Explicit application class: bypasses Sketchware's generated debug template. */
public final class SketchApplication extends Application {
    private static Context applicationContext;

    public static Context getContext() {
        return applicationContext;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        applicationContext = getApplicationContext();
    }
}
