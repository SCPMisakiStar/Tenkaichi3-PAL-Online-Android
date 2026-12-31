package org.bt3.android;

import android.app.Service;
import android.content.Intent;
import android.os.IBinder;

/** Runs the game's demo fight in its own process (port/android/loader.c). */
public class GameService extends Service {
    private static boolean started;

    private static native void runDemo(String files);

    @Override
    public int onStartCommand(Intent intent, int flags, int id) {
        if (!started) {
            started = true;
            System.loadLibrary("bt3loader");
            runDemo(getFilesDir().getAbsolutePath());
        }
        return START_NOT_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
