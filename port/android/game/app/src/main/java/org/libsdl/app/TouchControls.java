package org.libsdl.app; // SDLControllerManager's natives are of this package

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;

/** A PS2 pad drawn over the game. To SDL it is one more controller (an Android game pad with these buttons). */
public class TouchControls extends View {
    private static final int DEVICE = -100;
    // SDL's gamepad button numbers the pad has: cross circle square triangle select start L1 R1 and the d-pad
    private static final int BUTTON_MASK = 0xF | 1 << 4 | 1 << 6 | 1 << 9 | 1 << 10 | 0xF << 11;

    /** x, y: in heights of the screen; x counted from the right edge when negative. */
    private static final class Key {
        final String label;
        final float x, y, r;
        final int code, axis; // a key code, or (code 0) a trigger's axis
        boolean down;

        Key(String label, float x, float y, float r, int code, int axis) {
            this.label = label;
            this.x = x;
            this.y = y;
            this.r = r;
            this.code = code;
            this.axis = axis;
        }
    }

    private final Key[] keys = {
        new Key("\u2715", -0.25f, 0.86f, 0.085f, KeyEvent.KEYCODE_BUTTON_A, -1),
        new Key("\u25CB", -0.11f, 0.72f, 0.085f, KeyEvent.KEYCODE_BUTTON_B, -1),
        new Key("\u25A1", -0.39f, 0.72f, 0.085f, KeyEvent.KEYCODE_BUTTON_X, -1),
        new Key("\u25B3", -0.25f, 0.58f, 0.085f, KeyEvent.KEYCODE_BUTTON_Y, -1),
        new Key("L2", 0.12f, 0.09f, 0.075f, 0, 4),
        new Key("L1", 0.12f, 0.27f, 0.075f, KeyEvent.KEYCODE_BUTTON_L1, -1),
        new Key("R2", -0.12f, 0.09f, 0.075f, 0, 5),
        new Key("R1", -0.12f, 0.27f, 0.075f, KeyEvent.KEYCODE_BUTTON_R1, -1),
        new Key("\u25B2", 0.62f, 0.64f, 0.06f, KeyEvent.KEYCODE_DPAD_UP, -1),
        new Key("\u25BC", 0.62f, 0.90f, 0.06f, KeyEvent.KEYCODE_DPAD_DOWN, -1),
        new Key("\u25C0", 0.49f, 0.77f, 0.06f, KeyEvent.KEYCODE_DPAD_LEFT, -1),
        new Key("\u25B6", 0.75f, 0.77f, 0.06f, KeyEvent.KEYCODE_DPAD_RIGHT, -1),
        new Key("SEL", 0.42f, 0.09f, 0.055f, KeyEvent.KEYCODE_BUTTON_SELECT, -1),
        new Key("START", -0.42f, 0.09f, 0.055f, KeyEvent.KEYCODE_BUTTON_START, -1),
    };
    // the left stick: its centre and radius
    private static final float SX = 0.24f, SY = 0.70f, SR = 0.19f;
    private float stickX, stickY;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public TouchControls(Context context) {
        super(context);
    }

    private float px(float x) {
        return x >= 0 ? x * getHeight() : getWidth() + x * getHeight();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float h = getHeight();
        paint.setTextAlign(Paint.Align.CENTER);
        for (Key k : keys) {
            paint.setColor(k.down ? 0x90FFFFFF : 0x40FFFFFF);
            canvas.drawCircle(px(k.x), k.y * h, k.r * h, paint);
            paint.setColor(0xC0000000);
            paint.setTextSize(k.r * h * (k.label.length() > 2 ? 0.6f : 0.9f));
            canvas.drawText(k.label, px(k.x), k.y * h - (paint.ascent() + paint.descent()) / 2, paint);
        }
        paint.setColor(0x30FFFFFF);
        canvas.drawCircle(px(SX), SY * h, SR * h, paint);
        paint.setColor(0x80FFFFFF);
        canvas.drawCircle(px(SX) + stickX * SR * h, SY * h + stickY * SR * h, SR * h * 0.45f, paint);
    }

    /** SDL ignores this for a controller it already has, and loses it before its controllers are started: so on
        every new touch. */
    private void plugIn() {
        SDLControllerManager.nativeAddJoystick(DEVICE, "Pantalla", "bt3-touch", 0x1209, 0x0B73, BUTTON_MASK,
                6, 0x3F, 0, false, false, false, false);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            plugIn();
            SDLControllerManager.onNativeJoy(DEVICE, 4, -1);
            SDLControllerManager.onNativeJoy(DEVICE, 5, -1);
        }
        int lifted = action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_UP ? e.getActionIndex() : -1;
        float h = getHeight(), x = 0, y = 0;
        boolean[] down = new boolean[keys.length];
        for (int i = 0; i < e.getPointerCount() && action != MotionEvent.ACTION_CANCEL; i++) {
            if (i == lifted) {
                continue;
            }
            float dx = (e.getX(i) - px(SX)) / (SR * h), dy = (e.getY(i) - SY * h) / (SR * h);
            float d = (float) Math.hypot(dx, dy);
            if (d < 1.4f) { // the stick, a little past its edge
                x = d > 1 ? dx / d : dx;
                y = d > 1 ? dy / d : dy;
                continue;
            }
            for (int k = 0; k < keys.length; k++) {
                if (Math.hypot(e.getX(i) - px(keys[k].x), e.getY(i) - keys[k].y * h) < keys[k].r * h * 1.15f) {
                    down[k] = true;
                }
            }
        }
        for (int k = 0; k < keys.length; k++) {
            Key key = keys[k];
            if (down[k] == key.down) {
                continue;
            }
            key.down = down[k];
            if (key.code == 0) {
                SDLControllerManager.onNativeJoy(DEVICE, key.axis, key.down ? 1 : -1);
            } else if (key.down) {
                SDLControllerManager.onNativePadDown(DEVICE, key.code, 0);
            } else {
                SDLControllerManager.onNativePadUp(DEVICE, key.code, 0);
            }
        }
        stickX = x;
        stickY = y;
        SDLControllerManager.onNativeJoy(DEVICE, 0, x);
        SDLControllerManager.onNativeJoy(DEVICE, 1, y);
        invalidate();
        return true;
    }
}
