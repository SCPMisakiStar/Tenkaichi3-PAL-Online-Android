package org.bt3.android;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.ParcelFileDescriptor;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.chaquo.python.Python;
import com.chaquo.python.android.AndroidPlatform;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

public class MainActivity extends Activity {
    private static final int PICK_ISO = 1;
    private final Handler ui = new Handler();
    private final StringBuilder status = new StringBuilder();
    private TextView text;
    private Button pick, play, demo;
    private boolean installing;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(32, 48, 32, 32);
        pick = button(page, "1. Elegir mi ISO (SLES-54945)");
        play = button(page, "2. Jugar");
        demo = button(page, "3. Pelea de demostracion");
        text = new TextView(this);
        text.setTextIsSelectable(true);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(text);
        page.addView(scroll);
        setContentView(page);

        pick.setOnClickListener(v -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("*/*");
            startActivityForResult(i, PICK_ISO);
        });
        play.setOnClickListener(v -> start("jugar"));
        demo.setOnClickListener(v -> start("demo"));
        play.setEnabled(installed());
        demo.setEnabled(installed());
        line(installed() ? "Datos instalados."
                : "Libre: " + (getFilesDir().getUsableSpace() >> 20) + " MB. Hacen falta unos 4500 MB.");
    }

    private Button button(LinearLayout page, String label) {
        Button b = new Button(this);
        b.setText(label);
        page.addView(b);
        return b;
    }

    private boolean installed() {
        return new File(getFilesDir(), "gamedata/.installed").exists();
    }

    /** Also called by the installer (python), from its thread. */
    public void line(String s) {
        ui.post(() -> {
            status.append(s).append('\n');
            text.setText(status);
        });
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        if (request == PICK_ISO && result == RESULT_OK && data != null && !installing) {
            install(data.getData());
        }
    }

    private void install(Uri uri) {
        installing = true;
        pick.setEnabled(false);
        play.setEnabled(false);
        demo.setEnabled(false);
        line("Instalando. Deja la app abierta; puede tardar varios minutos.");
        new Thread(() -> {
            try (ParcelFileDescriptor iso = getContentResolver().openFileDescriptor(uri, "r")) {
                File repo = new File(getFilesDir(), "repo");
                unzip("repo.zip", repo);
                if (!Python.isStarted()) {
                    Python.start(new AndroidPlatform(getApplicationContext()));
                }
                Python.getInstance().getModule("setup_android").callAttr("run", iso.getFd(),
                        repo.getAbsolutePath(), getFilesDir().getAbsolutePath(), this);
                line("Instalado. Pulsa el boton 2.");
            } catch (Throwable e) {
                line("ERROR: " + e.getMessage());
            }
            ui.post(() -> {
                installing = false;
                pick.setEnabled(true);
                play.setEnabled(installed());
                demo.setEnabled(installed());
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

    private void start(String mode) {
        try (InputStream in = getAssets().open("bt3.dat");
             OutputStream out = new FileOutputStream(new File(getFilesDir(), "bt3.dat"))) {
            copy(in, out);
            unzip("res.zip", getFilesDir()); // fonts, translations, the online screens' pictures
        } catch (IOException e) {
            line("ERROR: " + e.getMessage());
            return;
        }
        new File(getFilesDir(), "game.log").delete();
        new File(getFilesDir(), "bt3_crash.txt").delete();
        startActivity(new Intent(this, GameActivity.class).putExtra("mode", mode));
    }

    /** Back from the game (it ended, or it failed): what it wrote. */
    @Override
    protected void onResume() {
        super.onResume();
        String log = read("game.log");
        if (!log.isEmpty() && !installing) {
            text.setText("BT3 Android, prueba 4 - ultima partida:\n" + named(log));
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

    private String read(String name) {
        File f = new File(getFilesDir(), name);
        byte[] b = new byte[(int) Math.min(f.length(), 6000)];
        try (FileInputStream in = new FileInputStream(f)) {
            in.skip(f.length() - b.length);
            int n = in.read(b);
            return n > 0 ? new String(b, 0, n) : "";
        } catch (IOException e) {
            return "";
        }
    }
}
