package org.bt3.android;

import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;

import org.libsdl.app.PadBridge;
import org.libsdl.app.SDLActivity;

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

    @Override
    protected void onPause() {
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
