package org.bt3.android;

import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.view.View;
import android.view.ViewGroup;

import org.libsdl.app.PadBridge;
import org.libsdl.app.SDLActivity;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** The game, in SDL's activity, with the touch controls of DragonLR over it. */
public class GameActivity extends SDLActivity {
    private TouchControls controls;

    // what TouchControls asks of the game
    static boolean nativeRunning() {
        return true;
    }

    static boolean nativeSettingsOpen() {
        return false;
    }

    static boolean nativeMenuTouch() {
        return false;
    }

    static boolean nativeMiscButton(int click) {
        return false;
    }

    static void nativeButton(int button, boolean down) {
        PadBridge.button(button, down);
    }

    static void nativeAxis(int axis, int value) {
        PadBridge.axis(axis, value);
    }

    void openTouchEditor() { // (the hybrid style and its editor are not brought over)
    }

    @Override
    protected String[] getLibraries() {
        return new String[] { "SDL3", "bt3loader" }; // the last one has SDL_main (port/android/loader.c)
    }

    @Override
    protected String[] getArguments() {
        String mode = getIntent().getStringExtra("mode");
        return new String[] { getFilesDir().getAbsolutePath(), mode == null ? "jugar" : mode };
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Screen.immersive(this);
        // SDL changes these flags when its window does: put them back
        getWindow().getDecorView().setOnSystemUiVisibilityChangeListener(
                v -> getWindow().getDecorView().postDelayed(() -> Screen.immersive(this), 500));
        if (mLayout != null) {
            controls = new TouchControls(this);
            mLayout.addView(controls, new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
    }

    // the phone's heat, every 10 s: a hot phone lowers its clocks, and that looks like the game getting slower
    private final Handler heat = new Handler(Looper.getMainLooper());
    private final Runnable heatNote = new Runnable() {
        @Override
        public void run() {
            Intent battery = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            int tenths = battery == null ? 0 : battery.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0);
            int status = ((PowerManager) getSystemService(POWER_SERVICE)).getCurrentThermalStatus();
            String line = new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date()) + " bateria " + tenths / 10.0f
                    + " C, estado termico " + status + " (0 normal, 3 o mas: el telefono se frena)\n";
            try (FileOutputStream out = new FileOutputStream(new File(getFilesDir(), "termico.txt"), true)) {
                out.write(line.getBytes(StandardCharsets.UTF_8));
            } catch (IOException ignored) {
            }
            heat.postDelayed(this, 10000);
        }
    };

    @Override
    protected void onResume() {
        super.onResume();
        heat.removeCallbacks(heatNote);
        heat.post(heatNote);
    }

    @Override
    protected void onPause() {
        heat.removeCallbacks(heatNote);
        if (controls != null) {
            controls.releaseForInactiveWindow();
        }
        super.onPause();
    }

    @Override
    public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        if (focus) {
            Screen.immersive(this);
        }
    }
}
