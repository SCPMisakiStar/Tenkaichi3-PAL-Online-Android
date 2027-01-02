package org.bt3.android;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

/** The touch buttons without the game under them: drag to move, then size, opacity, shape. The panel is DragonLR's.
    It runs in the launcher's process, so the launcher and the editor share one copy of the preferences. */
public class TouchEditorActivity extends Activity {
    private static final int GOLD = 0xFFFFCF50;

    private TouchControls controls;
    private LinearLayout tools;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Screen.immersive(this);
        FrameLayout root = new FrameLayout(this);
        root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[] { 0xFF1A2436, 0xFF05080D }));
        controls = new TouchControls(this);
        controls.beginEditor();
        root.addView(controls, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setGravity(Gravity.CENTER_HORIZONTAL);
        panel.setPadding(dp(8), dp(6), dp(8), dp(6));
        GradientDrawable background = new GradientDrawable();
        background.setColor(Color.argb(238, 8, 14, 22));
        background.setCornerRadius(dp(12));
        background.setStroke(dp(1), Color.argb(210, 255, 207, 80));
        panel.setBackground(background);

        tools = new LinearLayout(this);
        tools.setOrientation(LinearLayout.VERTICAL);

        LinearLayout buttons = new LinearLayout(this);
        buttons.setGravity(Gravity.CENTER);
        action(buttons, "\u2212", () -> resize(-1));
        action(buttons, "+", () -> resize(1));
        action(buttons, "Forma", () -> {
            if (controls.cycleSelectedShape() == null) {
                toast("La forma solo cambia en el diseño Clásico, con un botón elegido.");
            }
        });
        action(buttons, "Restaurar", () -> controls.resetLayout());
        tools.addView(buttons);

        bar("Opacidad", 20, 90, controls.getOpacity(), v -> controls.setOpacity(v, false),
                v -> controls.setOpacity(v, true));
        bar("Tamaño", 80, 120, controls.getSizeScale(), v -> controls.setSizeScale(v), v -> { });

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER);
        action(top, "Panel", () -> tools.setVisibility(
                tools.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE));
        action(top, "Guardar y salir", this::finish);
        panel.addView(top);
        panel.addView(tools, new LinearLayout.LayoutParams(dp(260), -2));

        FrameLayout.LayoutParams place = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        place.topMargin = dp(8);
        root.addView(panel, place);
        setContentView(root);
        toast("Arrastra los botones. Toca uno para cambiar su tamaño.");
    }

    private void resize(int step) {
        controls.resizeSelected(step);
    }

    private interface Value {
        void set(int v);
    }

    private void bar(String label, int min, int max, int now, Value moving, Value done) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView name = new TextView(this);
        name.setText(label);
        name.setTextColor(Color.WHITE);
        name.setTextSize(12);
        row.addView(name, new LinearLayout.LayoutParams(dp(68), -2));
        SeekBar seek = new SeekBar(this);
        seek.setMax(max - min);
        seek.setProgress(now - min);
        seek.setProgressTintList(ColorStateList.valueOf(GOLD));
        seek.setThumbTintList(ColorStateList.valueOf(GOLD));
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar b, int v, boolean user) {
                if (user) {
                    moving.set(v + min);
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar b) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar b) {
                done.set(b.getProgress() + min);
            }
        });
        row.addView(seek, new LinearLayout.LayoutParams(0, dp(34), 1));
        tools.addView(row);
    }

    private void action(LinearLayout row, String label, Runnable run) {
        TextView button = new TextView(this);
        button.setText(label);
        button.setTextColor(GOLD);
        button.setTextSize(13);
        button.setGravity(Gravity.CENTER);
        button.setPadding(dp(12), 0, dp(12), 0);
        button.setMinWidth(dp(40));
        GradientDrawable background = new GradientDrawable();
        background.setColor(Color.argb(150, 36, 44, 55));
        background.setCornerRadius(dp(8));
        background.setStroke(dp(1), Color.argb(150, 255, 207, 80));
        button.setBackground(background);
        button.setOnClickListener(v -> run.run());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, dp(34));
        params.setMargins(dp(2), dp(2), dp(2), dp(2));
        row.addView(button, params);
    }

    private void toast(String text) {
        Toast.makeText(this, text, Toast.LENGTH_SHORT).show();
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    @Override
    public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        if (focus) {
            Screen.immersive(this);
        }
    }

    @Override
    protected void onPause() {
        controls.endEditor(); // saves the layout, however the screen is left
        super.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        controls.beginEditor();
    }
}
