package com.zalexdev.stryker.jarvis;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/** Sin extra "id": lista de chats. Con "id": un chat, con su historial y sus ajustes. */
public class WhatsAppChatsActivity extends Activity {

    private static final String[] MODES = {"", "auto", "borrador", "apagado"};
    private static final String[] MODE_NAMES = {"Como el ajuste general", "Responder solo", "Solo borrador", "No responder"};

    private LinearLayout list;
    private String id;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        id = getIntent().getStringExtra("id");
        ScrollView scroll = new ScrollView(this);
        scroll.setFitsSystemWindows(true);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        int pad = Math.round(16 * getResources().getDisplayMetrics().density);
        list.setPadding(pad, pad, pad, pad);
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
        if (id == null) chats();
        else chat();
    }

    private void chats() {
        setTitle("Chats");
        button("Actualizar", v -> draw());
        List<String> ids = ChatStore.list(this);
        if (ids.isEmpty()) text("Aún no hay chats. Aparecen cuando llega un mensaje con WhatsApp activado.");
        for (String chat : ids) {
            JSONObject info = ChatStore.info(this, chat);
            List<JSONObject> last = ChatStore.history(this, chat, 1);
            String preview = last.isEmpty() ? "" : last.get(0).optString("text");
            if (preview.length() > 60) preview = preview.substring(0, 60) + "…";
            button(info.optString("chat", "Sin nombre") + "\n" + preview,
                    v -> startActivity(new Intent(this, WhatsAppChatsActivity.class).putExtra("id", chat)));
        }
    }

    private void chat() {
        JSONObject info = ChatStore.info(this, id);
        setTitle(info.optString("chat", "Chat"));
        int mode = 0;
        for (int i = 0; i < MODES.length; i++) if (MODES[i].equals(info.optString("mode"))) mode = i;
        button("Modo: " + MODE_NAMES[mode], v -> new AlertDialog.Builder(this).setTitle("Modo de este chat")
                .setItems(MODE_NAMES, (d, w) -> {
                    ChatStore.set(this, id, "mode", MODES[w]);
                    draw();
                }).show());
        button("Patrón de respuesta de este chat", v -> ask("Cómo responderle", info.optString("style"),
                t -> ChatStore.set(this, id, "style", t)));
        button("Notas del cliente", v -> ask("Datos que la IA debe tener en cuenta", info.optString("notes"),
                t -> ChatStore.set(this, id, "notes", t)));
        button("Sugerir respuesta", v -> {
            Toast.makeText(this, "Redactando…", Toast.LENGTH_SHORT).show();
            WhatsApp.suggest(this, id, (answer, error) -> {
                if (isFinishing() || isDestroyed()) return;
                if (error != null) Toast.makeText(this, error, Toast.LENGTH_LONG).show();
                else reply(answer);
            });
        });
        button("Responder", v -> reply(""));
        button("Actualizar", v -> draw());
        button("Borrar este chat", v -> new AlertDialog.Builder(this).setMessage("¿Borrar el historial y los ajustes?")
                .setPositiveButton("Borrar", (d, w) -> {
                    ChatStore.delete(this, id);
                    finish();
                }).setNegativeButton("Cancelar", null).show());
        SimpleDateFormat when = new SimpleDateFormat("dd/MM HH:mm", Locale.ROOT);
        for (JSONObject m : ChatStore.history(this, id, 50)) {
            String who = m.optString("who");
            String label = ChatStore.CLIENT.equals(who) ? info.optString("chat") : ChatStore.AI.equals(who) ? "IA" : "Tú";
            text(label + " · " + when.format(new Date(m.optLong("t"))) + "\n" + m.optString("text"));
        }
    }

    private void reply(String draft) {
        ask("Responder", draft, t -> {
            if (t.isEmpty()) return;
            String error = WhatsApp.sendTo(this, id, t);
            if (error != null) Toast.makeText(this, error, Toast.LENGTH_LONG).show();
        });
    }

    private void ask(String title, String value, Consumer<String> save) {
        EditText e = new EditText(this);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        e.setMinLines(3);
        e.setText(value);
        new AlertDialog.Builder(this).setTitle(title).setView(e)
                .setPositiveButton("Responder".equals(title) ? "Enviar" : "Guardar", (d, w) -> {
                    save.accept(e.getText().toString().trim());
                    draw();
                }).setNegativeButton("Cancelar", null).show();
    }

    private void text(String value) {
        TextView t = new TextView(this);
        t.setText(value);
        t.setTextSize(15);
        t.setPadding(0, 16, 0, 16);
        t.setTextIsSelectable(true);
        list.addView(t);
    }

    private void button(String value, View.OnClickListener click) {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setText(value);
        b.setOnClickListener(click);
        list.addView(b, new LinearLayout.LayoutParams(-1, -2));
    }
}
