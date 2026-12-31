package com.zalexdev.stryker.jarvis;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;

/** Pantalla propia de WhatsApp: chats y todos sus ajustes. Se abre desde su tarjeta. */
public class WhatsAppActivity extends Activity {

    private static final int BG = 0xFF0B141A, CARD = 0xFF1F2C34, GREEN = 0xFF00A884,
            TEXT = 0xFFE9EDEF, SOFT = 0xFF8696A0;

    private LinearLayout list;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        ScrollView scroll = new ScrollView(this);
        scroll.setFitsSystemWindows(true);
        scroll.setBackgroundColor(BG);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(16), dp(16), dp(16), dp(24));
        scroll.addView(list);
        setContentView(scroll);
    }

    @Override
    protected void onResume() {
        super.onResume();
        draw();
    }

    private void draw() {
        list.removeAllViews();
        SharedPreferences p = WhatsApp.prefs(this);
        boolean paused = System.currentTimeMillis() < p.getLong("paused", 0);
        boolean on = p.getBoolean("on", false);
        boolean access = access();

        TextView title = label("Ajustes de WhatsApp", 24, TEXT);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        list.addView(title);
        list.addView(label(!access ? "Falta el permiso de notificaciones" : !on ? "Apagado"
                : paused ? "En pausa" : p.getBoolean("auto", false) ? "Respondiendo solo" : "Preparando borradores",
                14, access && on && !paused ? GREEN : SOFT));

        if (!access) {
            row("Dar acceso a las notificaciones", "Activa «Stryker WhatsApp y Jarvis»",
                    v -> startActivity(new Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")));
        }
        section("Respuestas");
        toggle("Activar WhatsApp", "on");
        toggle("Responder automáticamente", "auto");
        toggle("Grupos (solo si escriben tu nombre)", "groups");
        row(paused ? "Reanudar" : "Pausar 1 hora", null, v -> {
            p.edit().putLong("paused", paused ? 0 : System.currentTimeMillis() + 3600000).apply();
            draw();
        });
        row("Horario", p.getInt("from", 0) + " a " + p.getInt("to", 24) + " h", v -> hours());
        row("Máximo de respuestas al día", String.valueOf(p.getInt("max", 30)), v -> limit());

        section("Cómo responde");
        row("Información del negocio", p.getString("business", "").isEmpty()
                        ? "Falta: servicios, precios, horarios y zonas" : "Guardada",
                v -> edit("Qué ofreces, precios, horarios, zonas", "business", "", true));
        row("Personalidad", "Patrón general para todos los chats",
                v -> edit("Personalidad", "style", WhatsApp.DEFAULT_STYLE, true));
        row("Tu nombre en grupos", p.getString("name", ""), v -> edit("Tu nombre en grupos", "name", "", false));
        row("Chats excluidos", "Un nombre por línea", v -> edit("Un nombre por línea", "excluded", "", true));

        section("Sistema");
        row("Cuenta de Cloudflare y modelo",
                WhatsApp.file(this, "token").isEmpty() ? "Sin configurar" : "Configurada", v -> account());
        row("Actividad", "Lo que hizo la IA", v -> new AlertDialog.Builder(this).setTitle("Actividad")
                .setMessage(p.getString("log", "Sin actividad.")).setPositiveButton("Cerrar", null)
                .setNegativeButton("Borrar", (d, w) -> p.edit().remove("log").apply()).show());
        row("Permiso de notificaciones", access ? "Concedido" : "Sin conceder",
                v -> startActivity(new Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")));
    }

    private boolean access() {
        String enabled = Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
        return enabled != null && enabled.contains(getPackageName() + "/");
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private TextView label(String value, int size, int color) {
        TextView t = new TextView(this);
        t.setText(value);
        t.setTextSize(size);
        t.setTextColor(color);
        return t;
    }

    private void section(String name) {
        TextView t = label(name, 13, GREEN);
        t.setPadding(dp(4), dp(20), 0, 0);
        list.addView(t);
    }

    private LinearLayout card() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(CARD);
        shape.setCornerRadius(dp(14));
        box.setBackground(shape);
        box.setPadding(dp(16), dp(14), dp(16), dp(14));
        LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(-1, -2);
        at.topMargin = dp(8);
        list.addView(box, at);
        return box;
    }

    private void row(String title, String detail, View.OnClickListener click) {
        LinearLayout box = card();
        box.addView(label(title, 16, TEXT));
        if (detail != null && !detail.isEmpty()) box.addView(label(detail, 13, SOFT));
        box.setOnClickListener(click);
    }

    private void toggle(String text, String key) {
        Switch s = new Switch(this);
        s.setText(text);
        s.setTextSize(16);
        s.setTextColor(TEXT);
        s.setChecked(WhatsApp.prefs(this).getBoolean(key, false));
        s.setOnCheckedChangeListener((v, on) -> {
            WhatsApp.prefs(this).edit().putBoolean(key, on).apply();
            list.post(this::draw);
        });
        card().addView(s, new LinearLayout.LayoutParams(-1, -2));
    }

    private void edit(String title, String key, String fallback, boolean long_) {
        EditText e = new EditText(this);
        if (long_) {
            e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
            e.setMinLines(3);
        } else {
            e.setSingleLine(true);
        }
        e.setText(WhatsApp.prefs(this).getString(key, fallback));
        new AlertDialog.Builder(this).setTitle(title).setView(e)
                .setPositiveButton("Guardar", (d, w) -> {
                    WhatsApp.prefs(this).edit().putString(key, e.getText().toString().trim()).apply();
                    draw();
                })
                .setNegativeButton("Cancelar", null).show();
    }

    private void limit() {
        String[] names = {"10", "30", "60", "100", "200"};
        new AlertDialog.Builder(this).setTitle("Máximo al día").setItems(names, (d, w) -> {
            WhatsApp.prefs(this).edit().putInt("max", Integer.parseInt(names[w])).apply();
            draw();
        }).show();
    }

    private void account() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        EditText account = field(box, "Account ID de Cloudflare", WhatsApp.file(this, "account"));
        EditText token = field(box, "Token de Cloudflare (Workers AI)", WhatsApp.file(this, "token"));
        token.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        EditText model = field(box, "Modelo (vacío: el de siempre)", WhatsApp.file(this, "model"));
        new AlertDialog.Builder(this).setTitle("IA de WhatsApp").setView(box)
                .setPositiveButton("Guardar", (d, w) -> {
                    save("account", account.getText().toString());
                    save("token", token.getText().toString());
                    save("model", model.getText().toString());
                    draw();
                })
                .setNegativeButton("Cancelar", null).show();
    }

    private EditText field(LinearLayout box, String hint, String value) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setSingleLine(true);
        e.setText(value);
        box.addView(e);
        return e;
    }

    private void save(String name, String value) {
        try (FileOutputStream out = new FileOutputStream(new File(getNoBackupFilesDir(), "wa_" + name))) {
            out.write(value.trim().getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            Toast.makeText(this, "No se pudo guardar", Toast.LENGTH_LONG).show();
        }
    }

    private void hours() {
        String[] names = new String[24];
        for (int i = 0; i < 24; i++) names[i] = i + " h";
        new AlertDialog.Builder(this).setTitle("Desde").setItems(names, (d, from) -> {
            String[] ends = new String[24];
            for (int i = 0; i < 24; i++) ends[i] = (i + 1) + " h";
            new AlertDialog.Builder(this).setTitle("Hasta").setItems(ends, (e, to) -> {
                WhatsApp.prefs(this).edit().putInt("from", from).putInt("to", to + 1).apply();
                draw();
            }).show();
        }).show();
    }
}
