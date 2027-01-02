package org.bt3.android;

import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;

import org.libsdl.app.PadBridge;
import org.libsdl.app.SDLActivity;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** The game, in SDL's activity, with the touch controls of DragonLR over it. */
public class GameActivity extends SDLActivity {
    private TouchControls controls;

    /**
     * The game's requests to the matchmaking and ranked services (port/src/gs/net_match.c calls this from its own
     * threads). POST of body, or GET when it is null; headers are "Name: value" lines. The answer's bytes, also for an
     * error status (the services say why in them); null when there is no answer.
     */
    public static byte[] httpRequest(String url, byte[] body, String headers) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(8000);
            c.setReadTimeout(12000);
            c.setRequestProperty("User-Agent", "Tenkaichi3Decomp");
            for (String line : headers.split("\n")) {
                int colon = line.indexOf(':');
                if (colon > 0) {
                    c.setRequestProperty(line.substring(0, colon), line.substring(colon + 1).trim());
                }
            }
            if (body != null) {
                c.setRequestMethod("POST");
                c.setRequestProperty("Content-Type", "application/json");
                c.setDoOutput(true);
                try (OutputStream out = c.getOutputStream()) {
                    out.write(body);
                }
            }
            int status = c.getResponseCode();
            try (InputStream in = status >= 400 ? c.getErrorStream() : c.getInputStream()) {
                if (in == null) {
                    return null;
                }
                ByteArrayOutputStream answer = new ByteArrayOutputStream();
                byte[] buffer = new byte[4096];
                for (int n; (n = in.read(buffer)) > 0; ) {
                    answer.write(buffer, 0, n);
                }
                return answer.toByteArray();
            }
        } catch (IOException | RuntimeException e) {
            Log.w("bt3", "http: " + e); // (not the address: nothing of the request is logged)
            return null;
        } finally {
            if (c != null) {
                c.disconnect();
            }
        }
    }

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
