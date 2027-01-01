package org.bt3.android;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentValues;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.ParcelFileDescriptor;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import com.chaquo.python.Python;
import com.chaquo.python.android.AndroidPlatform;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.text.SimpleDateFormat;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Date;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** The launcher, after DragonLR's: its artwork and font, the menu in the lower left frame, the chosen page on the
    right. The options are written to bt3_settings.txt, which the game and its own menu (START + SELECT) read. */
public class LauncherActivity extends Activity {
    private static final int PICK_ISO = 1;
    private static final int GOLD = Color.rgb(255, 207, 80);

    private final Handler ui = new Handler();
    private final StringBuilder status = new StringBuilder();
    private Typeface font;
    private LinearLayout menu, page;
    private ScrollView pageScroll;
    private TextView installLog;
    private boolean installing, options;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        font = Typeface.createFromAsset(getAssets(), "fonts/Barge-Black.otf");
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        for (String layer : new String[] { "back", "frame1", "frame2" }) {
            ImageView image = new ImageView(this);
            try (InputStream in = getAssets().open("launcher/" + layer + ".png")) {
                image.setImageBitmap(BitmapFactory.decodeStream(in));
            } catch (IOException ignored) {
            }
            image.setScaleType(ImageView.ScaleType.FIT_XY);
            root.addView(image, -1, -1);
        }
        menu = new LinearLayout(this);
        menu.setOrientation(LinearLayout.VERTICAL);
        menu.setGravity(Gravity.CENTER);
        root.addView(menu);
        pageScroll = new ScrollView(this);
        GradientDrawable frame = new GradientDrawable();
        frame.setColor(Color.argb(226, 8, 10, 17));
        frame.setCornerRadius(dp(16));
        frame.setStroke(dp(1), Color.argb(150, 255, 190, 65));
        pageScroll.setBackground(frame);
        page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(18), dp(12), dp(18), dp(16));
        pageScroll.addView(page);
        root.addView(pageScroll);
        // the two frames of the artwork, as parts of the screen (DragonLR's numbers)
        root.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            int w = r - l, h = b - t;
            place(menu, w * .025f, h * .54f, w * .325f, h * .405f);
            place(pageScroll, w * .487f, h * .105f, w * .465f, h * .765f);
        });
        setContentView(root);
        showMain();
        if (installed()) {
            showPlay();
        } else {
            showLibrary();
        }
    }

    private void place(View v, float x, float y, float w, float h) {
        FrameLayout.LayoutParams p = (FrameLayout.LayoutParams) v.getLayoutParams();
        if (p.width != (int) w || p.height != (int) h || p.leftMargin != (int) x) {
            p.width = (int) w;
            p.height = (int) h;
            p.leftMargin = (int) x;
            p.topMargin = (int) y;
            p.gravity = Gravity.TOP | Gravity.START;
            v.post(() -> v.setLayoutParams(p));
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        Screen.immersive(this);
    }

    @Override
    public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        if (focus) {
            Screen.immersive(this);
        }
    }

    @Override
    public void onBackPressed() {
        if (options) {
            showMain();
        } else {
            super.onBackPressed();
        }
    }

    // ---- the menu

    private void showMain() {
        options = false;
        menu.removeAllViews();
        item("JUGAR", this::showPlay);
        item("BIBLIOTECA", this::showLibrary);
        item("OPCIONES", this::showOptions);
        item("DIAGNÓSTICO", this::showDiagnostics);
    }

    private void showOptions() {
        options = true;
        menu.removeAllViews();
        item("Pantalla", this::showDisplay);
        item("Efectos", this::showEffects);
        item("Sonido", this::showSound);
        item("Controles", this::showControls);
        item("‹ VOLVER", this::showMain);
        showDisplay();
    }

    private void item(String label, Runnable action) {
        TextView t = text(label, 17, Color.WHITE);
        t.setGravity(Gravity.CENTER);
        t.setOnClickListener(v -> {
            for (int i = 0; i < menu.getChildCount(); i++) {
                ((TextView) menu.getChildAt(i)).setTextColor(Color.WHITE);
            }
            t.setTextColor(GOLD);
            action.run();
        });
        menu.addView(t, new LinearLayout.LayoutParams(-1, 0, 1));
    }

    // ---- the pages

    private void title(String title) {
        page.removeAllViews();
        installLog = null;
        pageScroll.scrollTo(0, 0);
        page.addView(text(title, 22, GOLD));
    }

    private TextView text(String s, int size, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setTypeface(font);
        return t;
    }

    private void note(String s) {
        TextView t = text(s, 12, Color.LTGRAY);
        t.setTypeface(Typeface.DEFAULT);
        t.setPadding(0, dp(6), 0, dp(6));
        page.addView(t);
    }

    private void action(String label, boolean enabled, Runnable run) {
        TextView t = text(label, 15, enabled ? Color.WHITE : Color.GRAY);
        t.setPadding(dp(10), dp(10), dp(10), dp(10));
        GradientDrawable box = new GradientDrawable();
        box.setColor(Color.argb(90, 255, 255, 255));
        box.setCornerRadius(dp(8));
        t.setBackground(box);
        t.setEnabled(enabled);
        t.setOnClickListener(v -> run.run());
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(6);
        page.addView(t, p);
    }

    private void showPlay() {
        title("JUGAR");
        action("EMPEZAR", installed() && !installing, () -> start("jugar"));
        note(installed() ? "Budokai Tenkaichi 3 (PAL). Dentro del juego, START + SELECT abre el menú del puerto."
                : "Primero importa tu ISO en BIBLIOTECA.");
    }

    private void showLibrary() {
        title("BIBLIOTECA");
        note(installed() ? "ISO instalada: SLES-54945." : "Todavía no hay ISO instalada.");
        action("IMPORTAR ISO", !installing, () -> {
            Intent open = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            open.addCategory(Intent.CATEGORY_OPENABLE);
            open.setType("*/*");
            startActivityForResult(open, PICK_ISO);
        });
        note("Los datos del juego salen de tu propia ISO y se quedan en el teléfono.");
        installLog = text(status.toString(), 11, Color.LTGRAY);
        installLog.setTypeface(Typeface.MONOSPACE);
        page.addView(installLog);
    }

    private void showDiagnostics() {
        title("DIAGNÓSTICO");
        String log = named(read("game.log"));
        action("COPIAR REGISTRO", !log.isEmpty(), () -> ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE))
                .setPrimaryClip(ClipData.newPlainText("bt3", log)));
        action("GUARDAR REGISTRO (.txt)", true, () -> exportLog(false));
        action("COMPARTIR REGISTRO (.txt)", true, () -> exportLog(true));
        action("PELEA DE DEMOSTRACIÓN", installed() && !installing, () -> start("demo"));
        note(log.isEmpty() ? "Todavía no hay registro." : log);
    }

    private void keepPrevious(String name, String as) {
        File from = new File(getFilesDir(), name), to = new File(getFilesDir(), as);
        to.delete();
        if (from.exists()) {
            from.renameTo(to);
        }
    }

    /** Writes everything known about the last two sessions to Descargas/BT3, and offers to send the file. */
    private void exportLog(boolean share) {
        String name = "bt3-registro-" + new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date()) + ".txt";
        ContentValues values = new ContentValues();
        values.put(MediaStore.Downloads.DISPLAY_NAME, name);
        values.put(MediaStore.Downloads.MIME_TYPE, "text/plain");
        values.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/BT3");
        Uri uri;
        try {
            uri = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
            if (uri == null) {
                throw new IOException("no se pudo crear el archivo");
            }
            try (OutputStream out = getContentResolver().openOutputStream(uri)) {
                out.write(report().getBytes(StandardCharsets.UTF_8));
            }
        } catch (IOException | RuntimeException e) {
            Toast.makeText(this, "ERROR: " + e.getMessage(), Toast.LENGTH_LONG).show();
            return;
        }
        Toast.makeText(this, "Guardado en Descargas/BT3/" + name, Toast.LENGTH_LONG).show();
        if (share) {
            Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_STREAM, uri)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            send.setClipData(ClipData.newRawUri(name, uri));
            startActivity(Intent.createChooser(send, "Compartir registro"));
        }
    }

    private String report() {
        ActivityManager.MemoryInfo memory = new ActivityManager.MemoryInfo();
        ((ActivityManager) getSystemService(ACTIVITY_SERVICE)).getMemoryInfo(memory);
        String version = "?";
        try {
            version = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException ignored) {
        }
        StringBuilder s = new StringBuilder();
        s.append("BT3 Android ").append(version).append('\n')
                .append("telefono: ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
                .append(", Android ").append(Build.VERSION.RELEASE).append(", ").append(Build.HARDWARE)
                .append(", RAM ").append(memory.totalMem >> 20).append(" MB (libre ")
                .append(memory.availMem >> 20).append(" MB)\n");
        s.append("\n== ajustes ==\n").append(readAll("bt3_settings.txt"));
        section(s, "ultima sesion: fallo", "bt3_crash.txt");
        section(s, "ultima sesion: temperatura", "termico.txt");
        section(s, "ultima sesion: registro", "game.log");
        section(s, "sesion anterior: fallo", "crash_prev.txt");
        section(s, "sesion anterior: temperatura", "termico_prev.txt");
        section(s, "sesion anterior: registro", "game_prev.log");
        return s.toString();
    }

    private void section(StringBuilder s, String title, String file) {
        String text = readAll(file);
        if (!text.isEmpty()) {
            s.append("\n== ").append(title).append(" ==\n").append(named(text));
        }
    }

    private void showDisplay() {
        title("PANTALLA");
        choice("Relación de aspecto", "aspect_milli", 1333, new int[] { 1333, 1778, 2222 },
                new String[] { "4:3 original", "16:9 panorámica", "20:9 toda la pantalla" });
        choice("Resolución interna", "scale", 2, new int[] { 1, 2, 3 },
                new String[] { "1x (más rápida)", "2x", "3x (más pesada)" });
        toggle("Filtrado 2D suave", "smooth_2d", 1);
        toggle("Sincronización vertical", "vsync", 0);
        toggle("Salto de fotogramas", "frame_skip", 1);
    }

    private void showEffects() {
        title("EFECTOS");
        slider("Resplandor", "glow", 60, 200);
        slider("Brillo", "glare", 60, 200);
        toggle("Desenfoque de escenario nítido", "sharp_blur", 1);
    }

    private void showSound() {
        title("SONIDO");
        slider("Música", "music", 100, 200);
        slider("Efectos", "effects", 100, 200);
        slider("Voces", "voices", 100, 200);
        slider("Sonidos del escenario", "stage_sounds", 100, 200);
    }

    private void showControls() {
        title("CONTROLES");
        SharedPreferences prefs = getSharedPreferences("dragonlr_game_settings", MODE_PRIVATE);
        boolean visible = prefs.getBoolean("touch_visible", true);
        action("Controles táctiles · " + (visible ? "ACTIVADOS" : "DESACTIVADOS"), true, () -> {
            prefs.edit().putBoolean("touch_visible", !visible).apply();
            showControls();
        });
        int style = prefs.getInt("touch_style", TouchControls.STYLE_PS2);
        for (int s : new int[] { TouchControls.STYLE_PS2, TouchControls.STYLE_CLASSIC, TouchControls.STYLE_AURA,
                TouchControls.STYLE_GOLD }) {
            action((s == style ? "✓ " : "") + "Diseño " + TouchControls.STYLE_NAMES[s], true, () -> {
                prefs.edit().putInt("touch_style", s).apply();
                showControls();
            });
        }
        seek("Tamaño de botones", prefs.getInt("touch_size", 104), 80, 120,
                v -> prefs.edit().putInt("touch_size", v).apply());
        seek("Opacidad", prefs.getInt("touch_opacity", 50), 0, 90,
                v -> prefs.edit().putInt("touch_opacity", v).apply());
        slider("Vibración", "touch_haptic_strength", 5, 10);
    }

    // ---- settings

    private Map<String, String> settings() {
        Map<String, String> map = new LinkedHashMap<>();
        for (String line : readAll("bt3_settings.txt").split("\n")) {
            int at = line.indexOf('=');
            if (at > 0) {
                map.put(line.substring(0, at).trim(), line.substring(at + 1).trim());
            }
        }
        return map;
    }

    private int setting(String key, int fallback) {
        try {
            return Integer.parseInt(settings().get(key));
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private void save(String key, int value) {
        Map<String, String> map = settings();
        map.put(key, Integer.toString(value));
        StringBuilder s = new StringBuilder();
        for (Map.Entry<String, String> e : map.entrySet()) {
            s.append(e.getKey()).append('=').append(e.getValue()).append('\n');
        }
        File temp = new File(getFilesDir(), "bt3_settings.tmp");
        try (OutputStream out = new FileOutputStream(temp)) {
            out.write(s.toString().getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            return;
        }
        temp.renameTo(new File(getFilesDir(), "bt3_settings.txt"));
    }

    private void toggle(String label, String key, int fallback) {
        boolean on = setting(key, fallback) != 0;
        action(label + " · " + (on ? "ACTIVADO" : "DESACTIVADO"), true, () -> {
            save(key, on ? 0 : 1);
            int y = pageScroll.getScrollY();
            showDisplayOrEffects(key);
            pageScroll.post(() -> pageScroll.scrollTo(0, y));
        });
    }

    private void showDisplayOrEffects(String key) {
        if (key.equals("sharp_blur")) {
            showEffects();
        } else {
            showDisplay();
        }
    }

    private void choice(String label, String key, int fallback, int[] values, String[] names) {
        note(label);
        int now = setting(key, fallback);
        for (int i = 0; i < values.length; i++) {
            int value = values[i];
            action((now == value ? "✓ " : "") + names[i], true, () -> {
                save(key, value);
                int y = pageScroll.getScrollY();
                showDisplay();
                pageScroll.post(() -> pageScroll.scrollTo(0, y));
            });
        }
    }

    private void slider(String label, String key, int fallback, int max) {
        seek(label, setting(key, fallback), 0, max, v -> save(key, v));
    }

    private interface Value {
        void set(int v);
    }

    private void seek(String label, int now, int min, int max, Value set) {
        TextView t = text(label + " · " + now, 13, Color.WHITE);
        t.setPadding(0, dp(8), 0, 0);
        page.addView(t);
        SeekBar bar = new SeekBar(this);
        bar.setMax(max - min);
        bar.setProgress(now - min);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar b, int v, boolean user) {
                t.setText(label + " · " + (v + min));
            }

            @Override
            public void onStartTrackingTouch(SeekBar b) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar b) {
                set.set(b.getProgress() + min);
            }
        });
        page.addView(bar, new LinearLayout.LayoutParams(-1, -2));
    }

    // ---- the game

    private boolean installed() {
        return new File(getFilesDir(), "gamedata/.installed").isFile();
    }

    private void start(String mode) {
        try (InputStream in = getAssets().open("bt3.dat");
             OutputStream out = new FileOutputStream(new File(getFilesDir(), "bt3.dat"))) {
            copy(in, out);
            unzip("res.zip", getFilesDir()); // fonts, translations, the online screens' pictures
        } catch (IOException e) {
            note("ERROR: " + e.getMessage());
            return;
        }
        keepPrevious("game.log", "game_prev.log");
        keepPrevious("bt3_crash.txt", "crash_prev.txt");
        keepPrevious("termico.txt", "termico_prev.txt");
        startActivity(new Intent(this, GameActivity.class).putExtra("mode", mode));
    }

    // ---- the installer (port/tools/pal/install_pal.py, run by setup_android.py)

    /** Also called from setup_android.py. */
    public void line(String s) {
        ui.post(() -> {
            status.append(s).append('\n');
            if (installLog != null) {
                installLog.setText(status);
                pageScroll.post(() -> pageScroll.fullScroll(View.FOCUS_DOWN));
            }
        });
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        if (request != PICK_ISO || result != RESULT_OK || data == null || installing) {
            return;
        }
        Uri uri = data.getData();
        installing = true;
        showLibrary();
        line("Instalando. No cierres la app; tarda varios minutos.");
        new Thread(() -> {
            try (ParcelFileDescriptor iso = getContentResolver().openFileDescriptor(uri, "r")) {
                File repo = new File(getFilesDir(), "repo");
                unzip("repo.zip", repo);
                if (!Python.isStarted()) {
                    Python.start(new AndroidPlatform(getApplicationContext()));
                }
                Python.getInstance().getModule("setup_android").callAttr("run", iso.getFd(),
                        repo.getAbsolutePath(), getFilesDir().getAbsolutePath(), this);
                line("Instalado. Ya puedes pulsar JUGAR.");
            } catch (Throwable e) {
                line("ERROR: " + e.getMessage());
            }
            ui.post(() -> {
                installing = false;
                showLibrary();
            });
        }).start();
    }

    private void unzip(String asset, File to) throws IOException {
        try (ZipInputStream zip = new ZipInputStream(getAssets().open(asset))) {
            for (ZipEntry e; (e = zip.getNextEntry()) != null; ) {
                File f = new File(to, e.getName());
                if (!f.getCanonicalPath().startsWith(to.getCanonicalPath() + "/") || e.isDirectory()) {
                    continue;
                }
                f.getParentFile().mkdirs();
                try (OutputStream out = new FileOutputStream(f)) {
                    copy(zip, out);
                }
            }
        }
    }

    private static void copy(InputStream in, OutputStream out) throws IOException {
        byte[] buffer = new byte[65536];
        for (int n; (n = in.read(buffer)) > 0; ) {
            out.write(buffer, 0, n);
        }
    }

    // ---- the log

    private String readAll(String name) {
        try (InputStream in = new FileInputStream(new File(getFilesDir(), name))) {
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            copy(in, out);
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            return "";
        }
    }

    /** The end of a file. */
    private String read(String name) {
        String s = readAll(name);
        return s.length() > 6000 ? s.substring(s.length() - 6000) : s;
    }

    private long[] addresses;
    private String[] names;

    /** Adds the function's name to each "@+0x..." of a crash report (assets/libgame.sym). */
    private String named(String log) {
        Matcher m = Pattern.compile("@\\+0x([0-9a-f]+)").matcher(log);
        StringBuffer out = new StringBuffer();
        while (m.find()) {
            loadSymbols();
            long at = Long.parseLong(m.group(1), 16);
            int i = Arrays.binarySearch(addresses, at);
            i = i >= 0 ? i : -i - 2;
            m.appendReplacement(out, Matcher.quoteReplacement(i < 0 ? m.group()
                    : names[i] + "+0x" + Long.toHexString(at - addresses[i])));
        }
        m.appendTail(out);
        return out.toString();
    }

    private void loadSymbols() {
        if (addresses != null) {
            return;
        }
        List<String[]> all = new ArrayList<>();
        try (BufferedReader in = new BufferedReader(new InputStreamReader(getAssets().open("libgame.sym")))) {
            for (String l; (l = in.readLine()) != null; ) {
                all.add(l.split(" "));
            }
        } catch (IOException e) {
            line("ERROR: " + e.getMessage());
        }
        addresses = new long[all.size()];
        names = new String[all.size()];
        for (int i = 0; i < addresses.length; i++) {
            addresses[i] = Long.parseLong(all.get(i)[0], 16);
            names[i] = all.get(i)[1];
        }
    }

    private int dp(float v) {
        return (int) (v * getResources().getDisplayMetrics().density + .5f);
    }
}
