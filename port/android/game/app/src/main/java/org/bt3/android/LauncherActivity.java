package org.bt3.android;

import android.app.Activity;
import java.text.ParseException;
import android.app.AlertDialog;
import android.app.ActivityManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentValues;
import android.content.Intent;
import android.database.Cursor;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.ParcelFileDescriptor;
import android.provider.MediaStore;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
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

/** The launcher: one upright page with four tabs. The options are written to bt3_settings.txt, which the game and its
    own menu (START + SELECT) read. */
public class LauncherActivity extends Activity {
    private static final int PICK_ISO = 1, PICK_MOD_FILE = 2, PICK_MOD_FOLDER = 3;
    private static final int BACK = Color.rgb(12, 14, 20), CARD = Color.rgb(24, 28, 39), FIELD = Color.rgb(37, 43, 59),
            ACCENT = Color.rgb(255, 138, 31), ACCENT_2 = Color.rgb(255, 94, 44), SOFT = Color.rgb(150, 158, 178);
    private static final String[] TABS = { "Inicio", "Ajustes", "Controles", "Mods", "Registro" };
    private static final String[] ICONS = { "\u25B6", "\u2699", "\u271A", "\u2B07", "\u2261" };

    private final Handler ui = new Handler();
    private final StringBuilder status = new StringBuilder();
    private LinearLayout page, card, bar;
    private ScrollView pageScroll;
    private TextView installLog;
    private int tab;
    private boolean installing;
    private boolean importingMods;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BACK);
        pageScroll = new ScrollView(this);
        pageScroll.setVerticalScrollBarEnabled(false);
        page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(16), dp(16), dp(16), dp(24));
        pageScroll.addView(page);
        root.addView(pageScroll, new LinearLayout.LayoutParams(-1, 0, 1));
        bar = new LinearLayout(this);
        bar.setBackgroundColor(CARD);
        bar.setPadding(dp(6), dp(6), dp(6), dp(8));
        root.addView(bar, new LinearLayout.LayoutParams(-1, -2));
        // keep clear of the camera's cut-out
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            if (Build.VERSION.SDK_INT >= 28 && insets.getDisplayCutout() != null) {
                v.setPadding(0, insets.getDisplayCutout().getSafeInsetTop(), 0, 0);
            }
            return insets;
        });
        setContentView(root);
        show(state == null ? 0 : state.getInt("tab"));
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putInt("tab", tab);
    }

    @Override
    protected void onResume() {
        super.onResume();
        Screen.immersive(this);
        show(tab); // (back from the game: the log and the settings may have changed)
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
        if (tab != 0) {
            show(0);
        } else {
            super.onBackPressed();
        }
    }

    // ---- the tabs and pages

    private void show(int which) {
        int y = which == tab ? pageScroll.getScrollY() : 0;
        tab = which;
        page.removeAllViews();
        installLog = null;
        card = null;
        if (tab == 0) {
            showHome();
        } else if (tab == 1) {
            showSettings();
        } else if (tab == 2) {
            showControls();
        } else if (tab == 3) {
            showMods();
        } else {
            showDiagnostics();
        }
        showBar();
        pageScroll.post(() -> pageScroll.scrollTo(0, y));
    }

    private void showBar() {
        bar.removeAllViews();
        for (int i = 0; i < TABS.length; i++) {
            int which = i;
            TextView t = text(ICONS[i] + "\n" + TABS[i], 12, i == tab ? ACCENT : SOFT);
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, dp(6), 0, dp(6));
            t.setBackground(pressable(i == tab ? FIELD : CARD, 14));
            t.setOnClickListener(v -> show(which));
            bar.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        }
    }

    private void showHome() {
        TextView over = text("DRAGON BALL Z", 13, ACCENT);
        over.setLetterSpacing(.25f);
        page.addView(over);
        TextView name = text("Budokai Tenkaichi 3", 28, Color.WHITE);
        name.setTypeface(Typeface.create("sans-serif-black", Typeface.NORMAL));
        page.addView(name);
        page.addView(text("PAL \u00B7 Android", 13, SOFT));

        boolean ready = installed() && !installing;
        TextView play = text("\u25B6  JUGAR", 22, ready ? Color.WHITE : SOFT);
        play.setTypeface(Typeface.create("sans-serif-black", Typeface.NORMAL));
        play.setGravity(Gravity.CENTER);
        GradientDrawable fill = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                ready ? new int[] { ACCENT, ACCENT_2 } : new int[] { FIELD, FIELD });
        fill.setCornerRadius(dp(22));
        play.setBackground(new RippleDrawable(ColorStateList.valueOf(Color.argb(70, 255, 255, 255)), fill, null));
        play.setEnabled(ready);
        play.setOnClickListener(v -> start("jugar"));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, dp(88));
        p.topMargin = dp(20);
        page.addView(play, p);

        card("Biblioteca");
        note(installing ? "Instalando tu juego\u2026" : installed() ? "ISO instalada: SLES-54945."
                : "Importa tu ISO para poder jugar.");
        button(installed() ? "Volver a importar la ISO" : "Importar ISO", !installing, () -> {
            Intent open = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            open.addCategory(Intent.CATEGORY_OPENABLE);
            open.setType("*/*");
            startActivityForResult(open, PICK_ISO);
        });
        note("Los datos del juego salen de tu propia ISO y se quedan en el teléfono.");
        if (status.length() > 0) {
            installLog = text(status.toString(), 11, SOFT);
            installLog.setTypeface(Typeface.MONOSPACE);
            card.addView(installLog);
        }

        card("Dentro del juego");
        note("START + SELECT abre el menú del puerto.");
    }

    private void showSettings() {
        heading("Ajustes");
        card("Pantalla");
        choice("Relación de aspecto", "aspect_milli", 1333, new int[] { 1333, 1778, 2222 },
                new String[] { "4:3", "16:9", "20:9" });
        choice("Resolución interna", "scale", 2, new int[] { 1, 2, 3 }, new String[] { "1x", "2x", "3x" });
        toggle("Filtrado 2D suave", null, "smooth_2d", 1);
        toggle("Sincronización vertical", null, "vsync", 0);

        card("Rendimiento");
        toggle("Salto de fotogramas", "Mantiene la velocidad del juego si el teléfono no llega", "frame_skip", 1);
        toggle("Caché del escenario", "Menos trabajo del procesador; apágalo si el escenario se ve mal",
                "gpu_state_cache", 1);
        toggle("Compartir copia de transparencia", "Menos cortes para la GPU; el escenario puede cambiar en algún punto",
                "gpu_date_share", 0);
        toggle("Sombreado de luchadores", "Apagado: menos dibujos, pero sin el sombreado tipo anime", "gpu_fighter_toon", 1);
        toggle("Recorte de superficies", "La GPU mueve menos memoria; apágalo si la imagen se ve mal", "gpu_render_area", 1);
        toggle("Hilo de render (experimental)", "Si el juego se cierra o no responde, apágalo", "android_render_thread", 0);

        card("Efectos");
        slider("Resplandor", "glow", 60, 200);
        slider("Brillo", "glare", 60, 200);
        toggle("Desenfoque de escenario nítido", null, "sharp_blur", 1);

        card("Sonido");
        slider("Música", "music", 100, 200);
        slider("Efectos de sonido", "effects", 100, 200);
        slider("Voces", "voices", 100, 200);
        slider("Sonidos del escenario", "stage_sounds", 100, 200);
    }

    private void showControls() {
        heading("Controles");
        SharedPreferences prefs = getSharedPreferences("dragonlr_game_settings", MODE_PRIVATE);
        card("Botones táctiles");
        flip("Mostrar controles", null, prefs.getBoolean("touch_visible", true),
                on -> prefs.edit().putBoolean("touch_visible", on).apply());
        int style = prefs.getInt("touch_style", TouchControls.STYLE_PS2);
        int[] styles = { TouchControls.STYLE_PS2, TouchControls.STYLE_CLASSIC, TouchControls.STYLE_AURA,
                TouchControls.STYLE_GOLD };
        String[] styleNames = new String[styles.length];
        for (int i = 0; i < styles.length; i++) {
            styleNames[i] = TouchControls.STYLE_NAMES[styles[i]];
        }
        chips("Diseño", styles, styleNames, style, s -> {
            prefs.edit().putInt("touch_style", s).apply();
            show(tab);
        });

        card("Ajuste fino");
        seek("Tamaño de botones", prefs.getInt("touch_size", 104), 80, 120,
                v -> prefs.edit().putInt("touch_size", v).apply());
        seek("Opacidad", prefs.getInt("touch_opacity", 50), 0, 90,
                v -> prefs.edit().putInt("touch_opacity", v).apply());
        slider("Vibración", "touch_haptic_strength", 5, 10);
    }

    private void showDiagnostics() {
        heading("Registro");
        boolean last = hasLastSession();
        String all = last ? lastSession() : "";
        File[] earlier = history();

        card("Última sesión");
        if (last) {
            long when = new File(getFilesDir(), "game.log").lastModified();
            String title = summary(when, all);
            note(title);
            button("Compartir", true, () -> exportLog(all, true));
            button("Más opciones", true, () -> sessionMenu(title, all, null));
        } else {
            note("Todavía no hay registro.");
        }

        card("Historial (" + earlier.length + ")");
        if (earlier.length == 0) {
            note("Al jugar de nuevo, la sesión anterior se guarda aquí. Se conservan las últimas " + HISTORY + ".");
        }
        for (File f : earlier) {
            String text = readAll("historial/" + f.getName());
            long when = f.lastModified();
            try {
                when = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).parse(f.getName().substring(7, 22)).getTime();
            } catch (ParseException | IndexOutOfBoundsException ignored) {
            }
            String title = summary(when, text);
            button(title, true, () -> sessionMenu(title, text, f));
        }
        if (earlier.length > 0) {
            button("Compartir todo en un archivo", true, () -> {
                StringBuilder s = new StringBuilder(all);
                for (File f : earlier) {
                    s.append("\n\n########## ").append(f.getName()).append(" ##########\n").append(readAll("historial/" + f.getName()));
                }
                exportLog(s.toString(), true);
            });
        }

        card("Pruebas");
        button("Pelea de demostración", installed() && !installing, () -> start("demo"));
    }


    // ---- mods Lua (importación SAF; no se instala ningún mod de fábrica)

    private void showMods() {
        heading("Mods Lua");
        card("Importar");
        note("Importa un archivo .lua individual o una carpeta completa con mod.lua y sus recursos. Los mods no vienen preinstalados.");
        button("Importar archivo Lua", !importingMods, () -> {
            Intent open = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            open.addCategory(Intent.CATEGORY_OPENABLE);
            open.setType("*/*");
            open.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
            startActivityForResult(open, PICK_MOD_FILE);
        });
        button("Importar carpeta completa", !importingMods, () -> {
            Intent open = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
            open.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
            startActivityForResult(open, PICK_MOD_FOLDER);
        });
        if (importingMods) note("Importando mod…");
        card("Mods importados");
        File dir = new File(getFilesDir(), "mods");
        File[] mods = dir.listFiles(File::isDirectory);
        if (mods == null || mods.length == 0) {
            note("Todavía no has importado ningún mod. El juego conserva su HUD y comportamiento originales.");
            return;
        }
        Arrays.sort(mods, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
        for (File mod : mods) {
            if (mod.getName().startsWith(".") || !new File(mod, "mod.lua").isFile()) continue;
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            TextView label = text(mod.getName(), 15, Color.WHITE);
            row.addView(label, new LinearLayout.LayoutParams(0, -2, 1));
            Switch enabled = new Switch(this);
            enabled.setText("Activo");
            enabled.setTextColor(Color.WHITE);
            enabled.setChecked(modEnabled(mod.getName()));
            enabled.setOnCheckedChangeListener((v, on) -> {
                if (!setModEnabled(mod.getName(), on)) {
                    Toast.makeText(this, "No se pudo guardar el estado del mod", Toast.LENGTH_LONG).show();
                    v.setChecked(!on);
                }
            });
            row.addView(enabled);
            TextView remove = text("Eliminar", 12, ACCENT_2);
            remove.setPadding(dp(10), dp(8), dp(10), dp(8));
            remove.setBackground(pressable(FIELD, 10));
            remove.setOnClickListener(v -> new AlertDialog.Builder(this)
                    .setTitle("Eliminar " + mod.getName() + "?")
                    .setMessage("Se borrará la carpeta del mod y todos sus recursos.")
                    .setNegativeButton("Cancelar", null)
                    .setPositiveButton("Eliminar", (d, w) -> {
                        if (deleteTree(mod)) {
                            setModEnabled(mod.getName(), false);
                            Toast.makeText(this, "Mod eliminado", Toast.LENGTH_SHORT).show();
                            show(3);
                        } else {
                            Toast.makeText(this, "No se pudo eliminar el mod", Toast.LENGTH_LONG).show();
                        }
                    }).show());
            row.addView(remove);
            card.addView(row);
        }
        note("Los cambios de activación se aplican al iniciar el juego. También puedes ajustar los mods desde F1 > Mods dentro del juego.");
    }

    private boolean modEnabled(String folder) {
        for (String line : readAll("bt3_mods.txt").split("\n")) {
            int at = line.indexOf('=');
            if (at > 0 && line.substring(0, at).trim().equals(folder))
                return !line.substring(at + 1).trim().equals("0");
        }
        return false;
    }

    private boolean setModEnabled(String folder, boolean enabled) {
        Map<String, String> values = new LinkedHashMap<>();
        for (String line : readAll("bt3_mods.txt").split("\n")) {
            int at = line.indexOf('=');
            if (at > 0) values.put(line.substring(0, at).trim(), line.substring(at + 1).trim());
        }
        values.put(folder, enabled ? "1" : "0");
        StringBuilder out = new StringBuilder();
        for (Map.Entry<String, String> entry : values.entrySet())
            out.append(entry.getKey()).append('=').append(entry.getValue()).append((char)10);
        File temp = new File(getFilesDir(), "bt3_mods.tmp");
        File target = new File(getFilesDir(), "bt3_mods.txt");
        try (OutputStream stream = new FileOutputStream(temp)) {
            stream.write(out.toString().getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) { return false; }
        if (temp.renameTo(target)) return true;
        target.delete();
        return temp.renameTo(target);
    }

    private static boolean deleteTree(File file) {
        File[] children = file.listFiles();
        if (children != null) for (File child : children) if (!deleteTree(child)) return false;
        return !file.exists() || file.delete();
    }

    private String displayName(Uri uri) {
        try (Cursor c = getContentResolver().query(uri, new String[] { OpenableColumns.DISPLAY_NAME }, null, null, null)) {
            if (c != null && c.moveToFirst()) return c.getString(0);
        } catch (RuntimeException ignored) { }
        return "";
    }

    private static String safeSegment(String name) throws IOException {
        if (name == null || name.isEmpty() || name.equals(".") || name.equals("..")
                || name.indexOf('/') >= 0 || name.indexOf('\\') >= 0 || name.indexOf('\0') >= 0)
            throw new IOException("Nombre de archivo no válido");
        return name;
    }

    private File modsDirectory() throws IOException {
        File dir = new File(getFilesDir(), "mods");
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("No se pudo crear la carpeta mods");
        return dir;
    }

    private File stagingDirectory(File mods) throws IOException {
        File stage = new File(mods, ".import-" + System.currentTimeMillis());
        if (!stage.mkdir()) throw new IOException("No se pudo preparar la importación");
        return stage;
    }

    private void startModImport(Uri uri, boolean folder) {
        importingMods = true;
        show(3);
        new Thread(() -> {
            File stage = null;
            try {
                try { getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION); }
                catch (SecurityException ignored) { }
                File mods = modsDirectory();
                String rawName;
                if (folder) {
                    String docId = DocumentsContract.getTreeDocumentId(uri);
                    rawName = displayName(DocumentsContract.buildDocumentUriUsingTree(uri, docId));
                } else {
                    rawName = displayName(uri);
                    if (rawName == null || !rawName.toLowerCase(Locale.ROOT).endsWith(".lua")) throw new IOException("Selecciona un archivo .lua");
                    rawName = rawName.substring(0, rawName.length() - 4);
                }
                String folderName = safeSegment(rawName).replaceAll("[^A-Za-z0-9_-]", "_");
                if (folderName.isEmpty() || folderName.length() > 63) throw new IOException("Nombre de mod no válido");
                File destination = new File(mods, folderName);
                if (destination.exists()) throw new IOException("Ya existe un mod llamado " + folderName + "; no se sobrescribió.");
                stage = stagingDirectory(mods);
                if (folder) {
                    long[] total = { 0 };
                    int[] count = { 0 };
                    copyTree(uri, DocumentsContract.getTreeDocumentId(uri), stage, 0, total, count);
                    File entry = new File(stage, "mod.lua");
                    if (!entry.isFile()) throw new IOException("La carpeta seleccionada debe contener mod.lua en su raíz.");
                    if (entry.length() == 0 || entry.length() > 4L * 1024 * 1024) throw new IOException("mod.lua está vacío o supera 4 MB.");
                } else {
                    try (InputStream in = getContentResolver().openInputStream(uri);
                         OutputStream out = new FileOutputStream(new File(stage, "mod.lua"))) {
                        if (in == null) throw new IOException("No se pudo abrir el archivo Lua");
                        copyLimited(in, out, 4L * 1024 * 1024);
                    }
                    if (new File(stage, "mod.lua").length() == 0) throw new IOException("El archivo Lua está vacío");
                }
                if (!stage.renameTo(destination)) throw new IOException("No se pudo finalizar la importación");
                line("Mod importado: " + folderName + ". Puedes activarlo desde esta pestaña.");
            } catch (Throwable e) {
                if (stage != null) deleteTree(stage);
                line("Error al importar mod: " + e.getMessage());
            }
            ui.post(() -> { importingMods = false; show(3); });
        }).start();
    }

    private void copyTree(Uri tree, String documentId, File destination, int depth, long[] total, int[] count)
            throws IOException {
        if (depth > 16) throw new IOException("La carpeta tiene demasiados niveles");
        Uri childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, documentId);
        String[] columns = { DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE };
        try (Cursor c = getContentResolver().query(childrenUri, columns, null, null, null)) {
            if (c == null) throw new IOException("No se pudo leer la carpeta seleccionada");
            while (c.moveToNext()) {
                if (++count[0] > 512) throw new IOException("El mod contiene demasiados archivos");
                String childId = c.getString(0);
                String name = safeSegment(c.getString(1));
                String mime = c.getString(2);
                File target = new File(destination, name);
                if (!target.getCanonicalPath().startsWith(destination.getCanonicalPath() + File.separator))
                    throw new IOException("Ruta de archivo no válida");
                if (DocumentsContract.Document.MIME_TYPE_DIR.equals(mime)) {
                    if (!target.mkdir()) throw new IOException("No se pudo crear " + name);
                    copyTree(tree, childId, target, depth + 1, total, count);
                } else {
                    try (InputStream in = getContentResolver().openInputStream(
                            DocumentsContract.buildDocumentUriUsingTree(tree, childId));
                         OutputStream out = new FileOutputStream(target)) {
                        if (in == null) throw new IOException("No se pudo leer " + name);
                        long limit = name.toLowerCase(Locale.ROOT).endsWith(".lua") ? 4L * 1024 * 1024 : 32L * 1024 * 1024;
                        long copied = copyLimited(in, out, limit);
                        total[0] += copied;
                        if (total[0] > 128L * 1024 * 1024) throw new IOException("El mod supera 128 MB");
                    }
                }
            }
        }
    }

    private static long copyLimited(InputStream in, OutputStream out, long limit) throws IOException {
        byte[] buffer = new byte[32768];
        long total = 0;
        for (int n; (n = in.read(buffer)) > 0; ) {
            total += n;
            if (total > limit) throw new IOException("El archivo supera el límite permitido");
            out.write(buffer, 0, n);
        }
        return total;
    }

    // ---- the logs: the last session's files, and one file per earlier session in historial/

    private static final int HISTORY = 20;

    private String version() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException e) {
            return "?";
        }
    }

    /** What the session about to start is: the phone, and the options as they are now. */
    private void writeSessionHeader(String mode) {
        ActivityManager.MemoryInfo memory = new ActivityManager.MemoryInfo();
        ((ActivityManager) getSystemService(ACTIVITY_SERVICE)).getMemoryInfo(memory);
        String header = "BT3 Android " + version() + "\nfecha: "
                + new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date()) + "\nmodo: " + mode
                + "\ntelefono: " + Build.MANUFACTURER + ' ' + Build.MODEL + ", Android " + Build.VERSION.RELEASE + ", "
                + Build.HARDWARE + ", RAM " + (memory.totalMem >> 20) + " MB (libre " + (memory.availMem >> 20) + " MB)\n"
                + "\n== ajustes ==\n" + readAll("bt3_settings.txt");
        write(new File(getFilesDir(), "sesion.txt"), header);
    }

    private void write(File to, String text) {
        try (OutputStream out = new FileOutputStream(to)) {
            out.write(text.getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            Toast.makeText(this, "ERROR: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    /** The last session as one text. */
    private String lastSession() {
        String header = readAll("sesion.txt");
        // (addresses are named with this version's list of symbols: another version's are left as numbers)
        boolean same = header.startsWith("BT3 Android " + version() + "\n");
        StringBuilder s = new StringBuilder(header.isEmpty() ? "BT3 Android (sesión sin cabecera)\n" : header);
        section(s, "fallo", "bt3_crash.txt", same);
        section(s, "temperatura", "termico.txt", same);
        section(s, "registro", "game.log", same);
        return s.toString();
    }

    private void section(StringBuilder s, String title, String file, boolean name) {
        String text = readAll(file);
        if (!text.isEmpty()) {
            s.append("\n== ").append(title).append(" ==\n").append(name ? named(text) : text);
        }
    }

    private boolean hasLastSession() {
        return new File(getFilesDir(), "game.log").exists() || new File(getFilesDir(), "bt3_crash.txt").exists();
    }

    /** Moves the last session into the history, before a new one writes over it. */
    private void archive() {
        if (!hasLastSession()) {
            return;
        }
        File dir = new File(getFilesDir(), "historial");
        dir.mkdirs();
        File log = new File(getFilesDir(), "game.log");
        long when = log.exists() ? log.lastModified() : System.currentTimeMillis();
        write(new File(dir, "sesion-" + new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date(when)) + ".txt"),
                lastSession());
        for (String name : new String[] { "game.log", "bt3_crash.txt", "termico.txt", "sesion.txt" }) {
            new File(getFilesDir(), name).delete();
        }
        File[] old = history();
        for (int i = HISTORY; i < old.length; i++) {
            old[i].delete();
        }
    }

    /** The earlier sessions, the newest first. */
    private File[] history() {
        File[] files = new File(getFilesDir(), "historial").listFiles();
        if (files == null) {
            return new File[0];
        }
        Arrays.sort(files, (a, b) -> b.getName().compareTo(a.getName()));
        return files;
    }

    /** "02/01 14:05 · v0.15 · pelea 21.3 img/s": the speed is the average over the log's heavy 5-second spans. */
    private String summary(long when, String text) {
        StringBuilder s = new StringBuilder(new SimpleDateFormat("dd/MM HH:mm", Locale.US).format(new Date(when)));
        Matcher m = Pattern.compile("^BT3 Android ([0-9.]+)").matcher(text);
        if (m.find()) {
            s.append("  \u00B7  v").append(m.group(1));
        }
        Matcher rend = Pattern.compile("rend: ([0-9.,]+) img/s.*\\n.*\\n.*?(\\d+) dibujos").matcher(text);
        double sum = 0;
        int n = 0;
        while (rend.find()) {
            if (Integer.parseInt(rend.group(2)) >= 200) {
                sum += Double.parseDouble(rend.group(1).replace(',', '.'));
                n++;
            }
        }
        if (n > 0) {
            s.append("  \u00B7  pelea ").append(String.format(Locale.US, "%.1f", sum / n)).append(" img/s");
        }
        if (text.contains("\n== fallo ==\n")) {
            s.append("  \u00B7  con fallo");
        }
        return s.toString();
    }

    private void sessionMenu(String title, String text, File file) {
        String[] actions = file == null ? new String[] { "Compartir", "Guardar en Descargas", "Copiar" }
                : new String[] { "Compartir", "Guardar en Descargas", "Copiar", "Borrar" };
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle(title)
                .setItems(actions, (dialog, which) -> {
                    if (which == 0 || which == 1) {
                        exportLog(text, which == 0);
                    } else if (which == 2) {
                        // (a very long text does not fit in the clipboard: its end is what matters)
                        ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText(
                                "bt3", text.substring(Math.max(0, text.length() - 100000))));
                    } else {
                        file.delete();
                        show(tab);
                    }
                }).show();
    }

    /** Writes a session (or all of them) to Descargas/BT3, and offers to send the file. */
    private void exportLog(String text, boolean share) {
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
                out.write(text.getBytes(StandardCharsets.UTF_8));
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

    // ---- the widgets

    private TextView text(String s, int size, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        return t;
    }

    private RippleDrawable pressable(int color, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(radius));
        return new RippleDrawable(ColorStateList.valueOf(Color.argb(60, 255, 255, 255)), shape, null);
    }

    private void heading(String title) {
        TextView t = text(title, 28, Color.WHITE);
        t.setTypeface(Typeface.create("sans-serif-black", Typeface.NORMAL));
        page.addView(t);
    }

    /** Starts a card; what follows goes into it. */
    private void card(String title) {
        card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(14), dp(16), dp(16));
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(CARD);
        shape.setCornerRadius(dp(20));
        card.setBackground(shape);
        TextView t = text(title, 16, Color.WHITE);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        card.addView(t);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(14);
        page.addView(card, p);
    }

    private void note(String s) {
        TextView t = text(s, 13, SOFT);
        t.setPadding(0, dp(6), 0, 0);
        card.addView(t);
    }

    private void button(String label, boolean enabled, Runnable run) {
        TextView t = text(label, 15, enabled ? Color.WHITE : SOFT);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(12), dp(13), dp(12), dp(13));
        t.setBackground(pressable(FIELD, 14));
        t.setEnabled(enabled);
        t.setAlpha(enabled ? 1f : .5f);
        t.setOnClickListener(v -> run.run());
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(10);
        card.addView(t, p);
    }

    private interface Flip {
        void set(boolean on);
    }

    private void flip(String label, String help, boolean on, Flip set) {
        Switch s = new Switch(this);
        s.setText(label);
        s.setTextSize(15);
        s.setTextColor(Color.WHITE);
        s.setChecked(on);
        int[][] states = { { android.R.attr.state_checked }, {} };
        s.setThumbTintList(new ColorStateList(states, new int[] { ACCENT, Color.rgb(190, 195, 208) }));
        s.setTrackTintList(new ColorStateList(states, new int[] { ACCENT_2, SOFT }));
        s.setPadding(0, dp(12), 0, help == null ? dp(4) : 0);
        s.setOnCheckedChangeListener((v, now) -> set.set(now));
        card.addView(s, new LinearLayout.LayoutParams(-1, -2));
        if (help != null) {
            TextView t = text(help, 12, SOFT);
            card.addView(t);
        }
    }

    private void toggle(String label, String help, String key, int fallback) {
        flip(label, help, setting(key, fallback) != 0, on -> save(key, on ? 1 : 0));
    }

    private void choice(String label, String key, int fallback, int[] values, String[] names) {
        chips(label, values, names, setting(key, fallback), v -> {
            save(key, v);
            show(tab);
        });
    }

    /** One of a few, side by side (two to a row when there are more than three). */
    private void chips(String label, int[] values, String[] names, int now, Value set) {
        TextView title = text(label, 13, SOFT);
        title.setPadding(0, dp(12), 0, dp(6));
        card.addView(title);
        int per = values.length > 3 ? 2 : values.length;
        LinearLayout row = null;
        for (int i = 0; i < values.length; i++) {
            if (i % per == 0) {
                row = new LinearLayout(this);
                card.addView(row, new LinearLayout.LayoutParams(-1, -2));
            }
            int value = values[i];
            TextView t = text(names[i], 14, value == now ? BACK : Color.WHITE);
            t.setGravity(Gravity.CENTER);
            t.setPadding(dp(4), dp(11), dp(4), dp(11));
            t.setBackground(pressable(value == now ? ACCENT : FIELD, 12));
            t.setOnClickListener(v -> set.set(value));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1);
            p.setMargins(dp(3), dp(3), dp(3), dp(3));
            row.addView(t, p);
        }
    }

    private void slider(String label, String key, int fallback, int max) {
        seek(label, setting(key, fallback), 0, max, v -> save(key, v));
    }

    private interface Value {
        void set(int v);
    }

    private void seek(String label, int now, int min, int max, Value set) {
        TextView t = text(label + "  \u00B7  " + now, 14, Color.WHITE);
        t.setPadding(0, dp(12), 0, dp(4));
        card.addView(t);
        SeekBar bar = new SeekBar(this);
        bar.setMax(max - min);
        bar.setProgress(now - min);
        bar.setThumbTintList(ColorStateList.valueOf(ACCENT));
        bar.setProgressTintList(ColorStateList.valueOf(ACCENT));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar b, int v, boolean user) {
                t.setText(label + "  \u00B7  " + (v + min));
            }

            @Override
            public void onStartTrackingTouch(SeekBar b) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar b) {
                set.set(b.getProgress() + min);
            }
        });
        card.addView(bar, new LinearLayout.LayoutParams(-1, -2));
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

    // ---- the game

    private boolean installed() {
        return new File(getFilesDir(), "gamedata/.installed").isFile();
    }

    private void start(String mode) {
        try (InputStream in = getAssets().open("bt3.dat");
             OutputStream out = new FileOutputStream(new File(getFilesDir(), "bt3.dat"))) {
            copy(in, out);
            try (InputStream list = getAssets().open("bt3.mem");
                 OutputStream to = new FileOutputStream(new File(getFilesDir(), "bt3.mem"))) {
                copy(list, to);
            }
            unzip("res.zip", getFilesDir()); // fonts, translations, the online screens' pictures
        } catch (IOException e) {
            Toast.makeText(this, "ERROR: " + e.getMessage(), Toast.LENGTH_LONG).show();
            return;
        }
        archive();
        writeSessionHeader(mode);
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
        if (result != RESULT_OK || data == null) return;
        if (request == PICK_MOD_FILE || request == PICK_MOD_FOLDER) {
            Uri uri = data.getData();
            if (uri != null) startModImport(uri, request == PICK_MOD_FOLDER);
            return;
        }
        if (request != PICK_ISO || installing) return;
        Uri uri = data.getData();
        installing = true;
        show(0);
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
                show(0);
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
