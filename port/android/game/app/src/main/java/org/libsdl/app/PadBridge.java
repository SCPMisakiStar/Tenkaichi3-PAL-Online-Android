package org.libsdl.app; // SDLControllerManager's natives are of this package

import android.view.KeyEvent;

/** The touch controls as one more controller of SDL's. Takes SDL's gamepad button and axis numbers. */
public final class PadBridge {
    private static final int DEVICE = -100;
    private static final int[] KEYS = {
        KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BUTTON_X, KeyEvent.KEYCODE_BUTTON_Y,
        KeyEvent.KEYCODE_BUTTON_SELECT, 0, KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_BUTTON_THUMBL,
        KeyEvent.KEYCODE_BUTTON_THUMBR, KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_BUTTON_R1,
        KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
    };
    private static long added;
    // what is held now (axes as SDL takes them: the triggers rest at -1)
    private static final boolean[] held = new boolean[KEYS.length];
    private static final float[] axes = { 0, 0, 0, 0, -1, -1 };

    private PadBridge() {
    }

    /** SDL ignores this for a controller it has, and loses it before its controllers are started: so again, now and
        then. */
    private static void plugIn() {
        long now = android.os.SystemClock.uptimeMillis();
        if (added != 0 && now - added < 1000) {
            return;
        }
        added = now;
        int mask = 0;
        for (int i = 0; i < KEYS.length; i++) {
            if (KEYS[i] != 0) {
                mask |= 1 << i;
            }
        }
        SDLControllerManager.nativeAddJoystick(DEVICE, "Pantalla", "bt3-touch", 0x1209, 0x0B73, mask, 6, 0x3F, 0,
                false, false, false, false);
        // A controller SDL has just taken in is told what is held; one it already had hears nothing new. (Sending the
        // triggers' rest here let go of a held L2 / R2 as soon as another button was pressed.)
        for (int i = 0; i < axes.length; i++) {
            SDLControllerManager.onNativeJoy(DEVICE, i, axes[i]);
        }
        for (int i = 0; i < held.length; i++) {
            if (held[i]) {
                SDLControllerManager.onNativePadDown(DEVICE, KEYS[i], 0);
            }
        }
    }

    public static void button(int button, boolean down) {
        if (button < 0 || button >= KEYS.length || KEYS[button] == 0) {
            return;
        }
        held[button] = down;
        plugIn();
        if (down) {
            SDLControllerManager.onNativePadDown(DEVICE, KEYS[button], 0);
        } else {
            SDLControllerManager.onNativePadUp(DEVICE, KEYS[button], 0);
        }
    }

    /** value: -32768..32767, as SDL's virtual joysticks take it. */
    public static void axis(int axis, int value) {
        if (axis < 0 || axis >= axes.length) {
            return;
        }
        axes[axis] = Math.max(-1f, value / 32767f);
        plugIn();
        SDLControllerManager.onNativeJoy(DEVICE, axis, axes[axis]);
    }
}
