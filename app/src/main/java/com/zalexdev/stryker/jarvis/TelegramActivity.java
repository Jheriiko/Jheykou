package com.zalexdev.stryker.jarvis;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.util.List;
import java.util.function.Consumer;

/** Tarjeta de Telegram. Sin extra "id": las tres cuentas. Con "id": una conversación. */
public class TelegramActivity extends Activity {

    private static final int BG = 0xFF0E1621, CARD = 0xFF182533, BLUE = 0xFF3390EC, MINE = 0xFF2B5278,
            TEXT = 0xFFF5F5F5, SOFT = 0xFF8A9BA8;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable refresh = new Runnable() {
        @Override
        public void run() {
            draw(false);
            main.postDelayed(this, 1500);
        }
    };
    private LinearLayout list;
    private ScrollView scroll;
    private EditText input;
    private String id, shown = "";
    private int account;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        String extra = getIntent().getStringExtra("id");
        id = extra != null && extra.matches("tg[0-2]--?\\d+") ? extra : null;
        account = id != null ? id.charAt(2) - '0' : state != null ? state.getInt("account") : 0;

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                Insets i = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.ime());
                v.setPadding(i.left, i.top, i.right, i.bottom);
            } else {
                v.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                        insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            }
            return insets;
        });
        scroll = new ScrollView(this);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(14), dp(10), dp(14), dp(20));
        scroll.addView(list);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        if (id != null) {
            LinearLayout bar = new LinearLayout(this);
            bar.setPadding(dp(8), dp(6), dp(8), dp(6));
            input = new EditText(this);
            input.setHint("Mensaje");
            input.setTextColor(TEXT);
            input.setHintTextColor(SOFT);
            input.setMaxLines(4);
            bar.addView(input, new LinearLayout.LayoutParams(0, -2, 1));
            Button go = new Button(this);
            go.setText("➤");
            go.setOnClickListener(v -> {
                String text = input.getText().toString().trim();
                if (text.isEmpty()) return;
                if (TelegramManager.send(this, account, Long.parseLong(id.substring(4)), text, false)) {
                    input.setText("");
                    draw(true);
                } else {
                    toast("La cuenta no está conectada.");
                }
            });
            bar.addView(go, new LinearLayout.LayoutParams(dp(64), -2));
            root.addView(bar);
        }
        setContentView(root);
        startService();
    }

    private void startService() {
        for (int i = 0; i < TelegramManager.ACCOUNTS; i++) {
            if (TelegramManager.configured(this, i) && TelegramManager.prefs(this, i).getBoolean("enabled", false)) {
                Intent service = new Intent(this, TelegramService.class);
                if (Build.VERSION.SDK_INT >= 26) startForegroundService(service);
                else startService(service);
                return;
            }
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        out.putInt("account", account);
        super.onSaveInstanceState(out);
    }

    @Override
    protected void onResume() {
        super.onResume();
        shown = "";
        main.post(refresh);
    }

    @Override
    protected void onPause() {
        main.removeCallbacks(refresh);
        super.onPause();
    }

    private void draw(boolean force) {
        if (id != null) conversation(force);
        else home(force);
    }

    private void home(boolean force) {
        TelegramManager.Account a = TelegramManager.account(account);
        List<String> chats = ChatStore.telegram(this, account);
        StringBuilder now = new StringBuilder(account + a.step + a.error);
        for (String chat : chats) now.append(chat).append(ChatStore.info(this, chat).toString());
        // Solo se redibuja si algo cambió, para no borrar lo que estás escribiendo.
        if (!force && now.toString().equals(shown)) return;
        shown = now.toString();
        list.removeAllViews();
        SharedPreferences p = TelegramManager.prefs(this, account);
        text("Telegram", 26, TEXT);

        LinearLayout tabs = new LinearLayout(this);
        for (int i = 0; i < TelegramManager.ACCOUNTS; i++) {
            int index = i;
            Button b = new Button(this);
            b.setAllCaps(false);
            b.setText(TelegramManager.prefs(this, i).getString("name", "Cuenta " + (i + 1)));
            b.setTextColor(i == account ? Color.WHITE : SOFT);
            b.setBackground(round(i == account ? BLUE : CARD));
            b.setOnClickListener(v -> {
                account = index;
                draw(true);
            });
            LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(0, -2, 1);
            at.setMargins(dp(3), dp(8), dp(3), dp(8));
            tabs.addView(b, at);
        }
        list.addView(tabs);

        login(a, p);
        if (!a.error.isEmpty()) text("Error: " + a.error, 14, 0xFFFF7777);

        Switch auto = new Switch(this);
        auto.setText("Responder automáticamente");
        auto.setTextColor(TEXT);
        auto.setTextSize(16);
        auto.setChecked(p.getBoolean("auto", false));
        auto.setOnCheckedChangeListener((v, on) -> p.edit().putBoolean("auto", on).apply());
        auto.setPadding(dp(8), dp(14), dp(8), dp(14));
        list.addView(auto);

        row("Nombre de esta cuenta", () -> ask("Nombre", p.getString("name", ""),
                t -> p.edit().putString("name", t.isEmpty() ? "Cuenta " + (account + 1) : t).apply()));
        row("Información del negocio", () -> ask("Servicios, precios, horarios y zonas", p.getString("business", ""),
                t -> p.edit().putString("business", t).apply()));
        row("Personalidad", () -> ask("Cómo debe responder", p.getString("style", WhatsApp.DEFAULT_STYLE),
                t -> p.edit().putString("style", t).apply()));
        row("Máximo de respuestas al día: " + p.getInt("max", 30), () -> {
            String[] values = {"10", "30", "60", "100"};
            new AlertDialog.Builder(this).setItems(values, (d, w) -> {
                p.edit().putInt("max", Integer.parseInt(values[w])).apply();
                draw(true);
            }).show();
        });
        AiProvider.Config ai = AiProvider.load(this, AiProvider.TELEGRAM);
        row("IA: " + (ai.token.isEmpty() ? "sin configurar" : AiProvider.NAMES[ai.provider]),
                () -> startActivity(new Intent(this, WhatsAppAiActivity.class).putExtra("telegram", true)));

        text("Chats", 14, BLUE);
        for (String chat : chats) {
            JSONObject info = ChatStore.info(this, chat);
            int unread = info.optInt("unread");
            row(info.optString("chat", "Sin nombre") + (unread > 0 ? "  (" + unread + ")" : ""),
                    () -> startActivity(new Intent(this, TelegramActivity.class).putExtra("id", chat)));
        }
        if (chats.isEmpty()) text("Aparecen cuando alguien te escribe por privado.", 14, SOFT);
    }

    private void login(TelegramManager.Account a, SharedPreferences p) {
        switch (a.step) {
            case "off":
                EditText apiId = field("API ID (my.telegram.org)",
                        p.getInt("api_id", 0) == 0 ? "" : String.valueOf(p.getInt("api_id", 0)), InputType.TYPE_CLASS_NUMBER);
                EditText hash = field("API Hash", p.getString("api_hash", ""),
                        InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
                button("Conectar", () -> {
                    int number;
                    try {
                        number = Integer.parseInt(apiId.getText().toString().trim());
                    } catch (NumberFormatException e) {
                        toast("El API ID son solo números.");
                        return;
                    }
                    p.edit().putInt("api_id", number).putString("api_hash", hash.getText().toString().trim())
                            .putBoolean("enabled", true).apply();
                    TelegramManager.start(this, account);
                    startService();
                });
                break;
            case "phone":
                EditText phone = field("Número con indicativo (+57…)", "", InputType.TYPE_CLASS_PHONE);
                button("Enviar número", () -> TelegramManager.sendPhone(account, phone.getText().toString().trim()));
                button("Cambiar API ID o Hash", () -> TelegramManager.logOut(this, account));
                break;
            case "code":
                EditText code = field("Código que te envió Telegram", "", InputType.TYPE_CLASS_NUMBER);
                button("Verificar código", () -> TelegramManager.sendCode(account, code.getText().toString().trim()));
                button("Cancelar", () -> TelegramManager.logOut(this, account));
                break;
            case "password":
                EditText password = field("Contraseña de dos pasos" + (a.hint.isEmpty() ? "" : " · pista: " + a.hint), "",
                        InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
                button("Entrar", () -> TelegramManager.sendPassword(account, password.getText().toString()));
                button("Cancelar", () -> TelegramManager.logOut(this, account));
                break;
            case "ready":
                text("● Conectada", 16, 0xFF5CD16F);
                button("Cerrar sesión", () -> new AlertDialog.Builder(this).setMessage("¿Cerrar esta sesión?")
                        .setPositiveButton("Cerrar sesión", (d, w) -> TelegramManager.logOut(this, account))
                        .setNegativeButton("Cancelar", null).show());
                break;
            default:
                text("Conectando…", 16, SOFT);
                if (!a.error.isEmpty()) {
                    button("Corregir API ID o Hash", () -> {
                        p.edit().putBoolean("enabled", false).apply();
                        TelegramManager.request(account, new org.drinkless.tdlib.TdApi.Close());
                    });
                }
        }
    }

    private void conversation(boolean force) {
        JSONObject info = ChatStore.info(this, id);
        if (info.optInt("unread") > 0) ChatStore.set(this, id, "unread", 0);
        List<JSONObject> history = ChatStore.history(this, id, 100);
        boolean off = "apagado".equals(info.optString("mode"));
        String now = off + ":" + history.size() + (history.isEmpty() ? "" : history.get(history.size() - 1).toString());
        if (!force && now.equals(shown)) return;
        shown = now;
        list.removeAllViews();
        text("‹  " + info.optString("chat", "Chat"), 20, TEXT);
        list.getChildAt(0).setOnClickListener(v -> finish());
        row(off ? "IA apagada en este chat (tocar para encender)" : "IA encendida en este chat (tocar para apagar)", () -> {
            ChatStore.set(this, id, "mode", off ? "" : "apagado");
            draw(true);
        });
        row("Patrón de respuesta", () -> ask("Cómo responderle", info.optString("style"),
                t -> ChatStore.set(this, id, "style", t)));
        row("Notas del cliente", () -> ask("Datos que la IA debe tener en cuenta", info.optString("notes"),
                t -> ChatStore.set(this, id, "notes", t)));
        for (JSONObject m : history) {
            boolean client = ChatStore.CLIENT.equals(m.optString("who"));
            TextView t = new TextView(this);
            t.setText((ChatStore.AI.equals(m.optString("who")) ? "IA · " : "") + m.optString("text"));
            t.setTextColor(TEXT);
            t.setTextSize(15);
            t.setTextIsSelectable(true);
            t.setPadding(dp(12), dp(8), dp(12), dp(8));
            t.setBackground(round(client ? CARD : MINE));
            t.setMaxWidth(getResources().getDisplayMetrics().widthPixels * 3 / 4);
            LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(-2, -2);
            at.gravity = client ? Gravity.START : Gravity.END;
            at.topMargin = dp(5);
            list.addView(t, at);
        }
        scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
    }

    private void ask(String title, String value, Consumer<String> save) {
        EditText e = new EditText(this);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        e.setMinLines(3);
        e.setText(value);
        new AlertDialog.Builder(this).setTitle(title).setView(e)
                .setPositiveButton("Guardar", (d, w) -> {
                    save.accept(e.getText().toString().trim());
                    draw(true);
                }).setNegativeButton("Cancelar", null).show();
    }

    private void toast(String value) {
        Toast.makeText(this, value, Toast.LENGTH_LONG).show();
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private GradientDrawable round(int color) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(12));
        return shape;
    }

    private void text(String value, int size, int color) {
        TextView t = new TextView(this);
        t.setText(value);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setPadding(dp(4), dp(8), dp(4), dp(8));
        list.addView(t);
    }

    private void row(String value, Runnable click) {
        TextView t = new TextView(this);
        t.setText(value);
        t.setTextSize(15);
        t.setTextColor(TEXT);
        t.setPadding(dp(14), dp(14), dp(14), dp(14));
        t.setBackground(round(CARD));
        t.setOnClickListener(v -> click.run());
        LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(-1, -2);
        at.topMargin = dp(8);
        list.addView(t, at);
    }

    private EditText field(String hint, String value, int type) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setInputType(type);
        e.setText(value);
        e.setTextColor(TEXT);
        e.setHintTextColor(SOFT);
        list.addView(e);
        return e;
    }

    private void button(String value, Runnable click) {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setText(value);
        b.setOnClickListener(v -> click.run());
        list.addView(b);
    }
}
