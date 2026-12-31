package com.zalexdev.stryker.jarvis;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;

/** Ajustes → WhatsApp. */
public class WhatsAppActivity extends Activity {

    private LinearLayout list;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setTitle("WhatsApp");
        ScrollView scroll = new ScrollView(this);
        scroll.setFitsSystemWindows(true);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        int pad = Math.round(16 * getResources().getDisplayMetrics().density);
        list.setPadding(pad, pad, pad, pad);
        scroll.addView(list);
        setContentView(scroll);
        draw();
    }

    private void draw() {
        list.removeAllViews();
        SharedPreferences p = WhatsApp.prefs(this);
        boolean paused = System.currentTimeMillis() < p.getLong("paused", 0);
        toggle("Activar WhatsApp", "on");
        button("Chats (uno por cliente)", v -> startActivity(new android.content.Intent(this, WhatsAppChatsActivity.class)));
        toggle("Responder automáticamente", "auto");
        toggle("Grupos (solo si escriben tu nombre)", "groups");
        button(paused ? "Reanudar" : "Pausar 1 hora", v -> {
            p.edit().putLong("paused", paused ? 0 : System.currentTimeMillis() + 3600000).apply();
            draw();
        });
        button("Tu nombre en grupos", v -> edit("Tu nombre en grupos", "name", "", false));
        button("Personalidad", v -> edit("Personalidad", "style", WhatsApp.DEFAULT_STYLE, true));
        button("Chats excluidos", v -> edit("Un nombre por línea", "excluded", "", true));
        button("Horario: " + p.getInt("from", 0) + " a " + p.getInt("to", 24) + " h", v -> hours());
        button("Historial", v -> new AlertDialog.Builder(this).setTitle("Historial")
                .setMessage(p.getString("log", "Sin actividad.")).setPositiveButton("Cerrar", null)
                .setNegativeButton("Borrar", (d, w) -> p.edit().remove("log").apply()).show());
        button("Volver", v -> finish());
    }

    private void toggle(String text, String key) {
        boolean on = WhatsApp.prefs(this).getBoolean(key, false);
        button(text + ": " + (on ? "Sí" : "No"), v -> {
            WhatsApp.prefs(this).edit().putBoolean(key, !on).apply();
            draw();
        });
    }

    private void button(String text, View.OnClickListener click) {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setText(text);
        b.setOnClickListener(click);
        list.addView(b, new LinearLayout.LayoutParams(-1, -2));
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
                .setPositiveButton("Guardar", (d, w) ->
                        WhatsApp.prefs(this).edit().putString(key, e.getText().toString().trim()).apply())
                .setNegativeButton("Cancelar", null).show();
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
