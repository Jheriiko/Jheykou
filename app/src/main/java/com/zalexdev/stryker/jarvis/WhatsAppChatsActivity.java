package com.zalexdev.stryker.jarvis;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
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

/** Centro de trabajo de WhatsApp. Sin extra "id": lista de chats. Con "id": la conversación. */
public class WhatsAppChatsActivity extends Activity {

    private static final int BG = 0xFF0B141A, BAR = 0xFF1F2C34, GREEN = 0xFF00A884, MINE = 0xFF005C4B,
            TEXT = 0xFFE9EDEF, SOFT = 0xFF8696A0;
    private static final String[] MODES = {"", "auto", "borrador", "apagado"};
    private static final String[] MODE_NAMES = {"Como el ajuste general", "Responder solo", "Solo borrador", "No responder"};

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable refresh = new Runnable() {
        @Override
        public void run() {
            draw(false);
            main.postDelayed(this, 2000);
        }
    };
    private LinearLayout list;
    private ScrollView scroll;
    private TextView heading, status;
    private EditText input, search;
    private String id, shown = "";

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        String extra = getIntent().getStringExtra("id");
        id = extra != null && extra.matches("[0-9a-f]{40}") ? extra : null;

        LinearLayout root = column();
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

        LinearLayout bar = new LinearLayout(this);
        bar.setBackgroundColor(BAR);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(8), dp(8), dp(8), dp(8));
        if (id != null) bar.addView(tap("‹", 30, v -> finish()));
        LinearLayout titles = column();
        titles.setPadding(dp(8), 0, 0, 0);
        heading = label("WhatsApp", 20, TEXT);
        heading.setTypeface(Typeface.DEFAULT_BOLD);
        heading.setSingleLine(true);
        status = label("", 12, SOFT);
        titles.addView(heading);
        titles.addView(status);
        bar.addView(titles, new LinearLayout.LayoutParams(0, -2, 1));
        if (id == null) {
            bar.addView(tap("⚙", 24, v -> startActivity(new Intent(this, WhatsAppActivity.class))));
        } else {
            bar.addView(tap("↗", 24, v -> openWhatsApp("")));
            bar.addView(tap("⋮", 24, v -> menu()));
        }
        root.addView(bar);

        if (id == null) {
            search = box("Buscar chat");
            search.addTextChangedListener(new TextWatcher() {
                public void beforeTextChanged(CharSequence s, int a, int b, int c) {
                }

                public void onTextChanged(CharSequence s, int a, int b, int c) {
                    draw(true);
                }

                public void afterTextChanged(Editable e) {
                }
            });
            LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(-1, -2);
            at.setMargins(dp(10), dp(8), dp(10), dp(4));
            root.addView(search, at);
        }

        scroll = new ScrollView(this);
        list = column();
        list.setPadding(dp(8), dp(8), dp(8), dp(8));
        scroll.addView(list);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));

        if (id != null) {
            LinearLayout send = new LinearLayout(this);
            send.setGravity(Gravity.CENTER_VERTICAL);
            send.setPadding(dp(8), dp(6), dp(8), dp(6));
            send.addView(tap("✨", 24, v -> suggest()));
            input = box("Mensaje");
            input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                    | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
            input.setMaxLines(4);
            send.addView(input, new LinearLayout.LayoutParams(0, -2, 1));
            TextView go = tap("➤", 22, v -> reply());
            go.setTextColor(GREEN);
            send.addView(go);
            root.addView(send);
        }
        setContentView(root);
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
        if (id == null) chats(force);
        else chat(force);
    }

    private void chats(boolean force) {
        boolean on = WhatsApp.prefs(this).getBoolean("on", false);
        status.setText(on ? "Activo" : "Apagado · actívalo en ⚙");
        String query = search.getText().toString().trim().toLowerCase(Locale.ROOT);
        List<String> ids = ChatStore.list(this);
        StringBuilder now = new StringBuilder(query);
        for (String chat : ids) now.append(chat).append(ChatStore.info(this, chat).toString());
        if (!force && now.toString().equals(shown) && list.getChildCount() > 0) return;
        shown = now.toString();
        list.removeAllViews();
        for (String chat : ids) {
            JSONObject info = ChatStore.info(this, chat);
            String name = info.optString("chat", "Sin nombre");
            if (!name.toLowerCase(Locale.ROOT).contains(query)) continue;
            List<JSONObject> last = ChatStore.history(this, chat, 1);
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(4), dp(10), dp(4), dp(10));
            TextView avatar = label(name.isEmpty() ? "?" : name.substring(0, name.offsetByCodePoints(0, 1)), 20, Color.WHITE);
            avatar.setGravity(Gravity.CENTER);
            avatar.setBackground(round(MINE, 24));
            row.addView(avatar, new LinearLayout.LayoutParams(dp(48), dp(48)));
            LinearLayout middle = column();
            middle.setPadding(dp(12), 0, dp(8), 0);
            TextView who = label(name, 16, TEXT);
            who.setSingleLine(true);
            TextView preview = label(last.isEmpty() ? "" : last.get(0).optString("text").replace('\n', ' '), 14, SOFT);
            preview.setSingleLine(true);
            preview.setEllipsize(TextUtils.TruncateAt.END);
            middle.addView(who);
            middle.addView(preview);
            row.addView(middle, new LinearLayout.LayoutParams(0, -2, 1));
            int unread = info.optInt("unread");
            if (unread > 0) {
                TextView badge = label(String.valueOf(unread), 12, BG);
                badge.setPadding(dp(7), dp(2), dp(7), dp(2));
                badge.setBackground(round(GREEN, 12));
                row.addView(badge);
            }
            row.setOnClickListener(v -> startActivity(new Intent(this, WhatsAppChatsActivity.class).putExtra("id", chat)));
            list.addView(row);
        }
        if (list.getChildCount() == 0) {
            TextView empty = label(query.isEmpty()
                    ? "Aún no hay chats. Aparecen cuando llega un mensaje con WhatsApp activado." : "Sin resultados.", 14, SOFT);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(dp(24), dp(48), dp(24), 0);
            list.addView(empty);
        }
    }

    private void chat(boolean force) {
        JSONObject info = ChatStore.info(this, id);
        if (info.optInt("unread") > 0) ChatStore.set(this, id, "unread", 0);
        heading.setText(info.optString("chat", "Chat"));
        status.setText(MODE_NAMES[mode(info)]);
        List<JSONObject> history = ChatStore.history(this, id, 100);
        String now = history.size() + (history.isEmpty() ? "" : history.get(history.size() - 1).toString());
        if (!force && now.equals(shown)) return;
        shown = now;
        list.removeAllViews();
        SimpleDateFormat when = new SimpleDateFormat("dd/MM HH:mm", Locale.ROOT);
        for (JSONObject m : history) {
            String who = m.optString("who");
            boolean client = ChatStore.CLIENT.equals(who);
            LinearLayout bubble = column();
            bubble.setPadding(dp(10), dp(6), dp(10), dp(6));
            bubble.setBackground(round(client ? BAR : MINE, 10));
            TextView body = label(m.optString("text"), 15, TEXT);
            body.setTextIsSelectable(true);
            body.setMaxWidth(getResources().getDisplayMetrics().widthPixels * 3 / 4);
            bubble.addView(body);
            TextView time = label((ChatStore.AI.equals(who) ? "IA · " : "") + when.format(new Date(m.optLong("t"))), 11, SOFT);
            time.setGravity(Gravity.END);
            bubble.addView(time);
            LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(-2, -2);
            at.gravity = client ? Gravity.START : Gravity.END;
            at.topMargin = dp(4);
            list.addView(bubble, at);
        }
        scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
    }

    private static int mode(JSONObject info) {
        for (int i = 0; i < MODES.length; i++) if (MODES[i].equals(info.optString("mode"))) return i;
        return 0;
    }

    private void suggest() {
        Toast.makeText(this, "Redactando…", Toast.LENGTH_SHORT).show();
        WhatsApp.suggest(this, id, (answer, error) -> {
            if (isFinishing() || isDestroyed()) return;
            if (error != null) Toast.makeText(this, error, Toast.LENGTH_LONG).show();
            else input.setText(answer);
        });
    }

    private void reply() {
        String text = input.getText().toString().trim();
        if (text.isEmpty()) return;
        String error = WhatsApp.sendTo(this, id, text);
        if (error == null) {
            input.setText("");
            draw(true);
            return;
        }
        new AlertDialog.Builder(this).setMessage(error + "\n\n¿Abrir WhatsApp con el texto copiado?")
                .setPositiveButton("Abrir", (d, w) -> openWhatsApp(text))
                .setNegativeButton("Cancelar", null).show();
    }

    /** Abre el chat en el WhatsApp oficial; si no se conoce el número, abre la aplicación. */
    private void openWhatsApp(String text) {
        JSONObject info = ChatStore.info(this, id);
        String app = info.optString("app", "com.whatsapp"), phone = info.optString("phone");
        if (!text.isEmpty()) {
            getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("respuesta", text));
        } else if (WhatsApp.openChat(id)) {
            return;
        }
        Intent open = phone.isEmpty() ? getPackageManager().getLaunchIntentForPackage(app)
                : new Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/" + phone
                        + (text.isEmpty() ? "" : "?text=" + Uri.encode(text)))).setPackage(app);
        try {
            startActivity(open);
        } catch (RuntimeException e) {
            Toast.makeText(this, "No se pudo abrir WhatsApp", Toast.LENGTH_LONG).show();
        }
    }

    private void menu() {
        JSONObject info = ChatStore.info(this, id);
        String[] items = {"Modo de este chat", "Patrón de respuesta", "Notas del cliente", "Borrar chat"};
        new AlertDialog.Builder(this).setItems(items, (d, which) -> {
            if (which == 0) {
                new AlertDialog.Builder(this).setTitle("Modo de este chat")
                        .setSingleChoiceItems(MODE_NAMES, mode(info), (m, w) -> {
                            ChatStore.set(this, id, "mode", MODES[w]);
                            m.dismiss();
                        }).show();
            } else if (which == 1) {
                ask("Cómo responderle", info.optString("style"), t -> ChatStore.set(this, id, "style", t));
            } else if (which == 2) {
                ask("Datos que la IA debe tener en cuenta", info.optString("notes"),
                        t -> ChatStore.set(this, id, "notes", t));
            } else {
                new AlertDialog.Builder(this).setMessage("¿Borrar el historial y los ajustes de este chat?")
                        .setPositiveButton("Borrar", (x, y) -> {
                            ChatStore.delete(this, id);
                            finish();
                        }).setNegativeButton("Cancelar", null).show();
            }
        }).show();
    }

    private void ask(String title, String value, Consumer<String> save) {
        EditText e = new EditText(this);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        e.setMinLines(3);
        e.setText(value);
        new AlertDialog.Builder(this).setTitle(title).setView(e)
                .setPositiveButton("Guardar", (d, w) -> save.accept(e.getText().toString().trim()))
                .setNegativeButton("Cancelar", null).show();
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private TextView label(String value, int size, int color) {
        TextView t = new TextView(this);
        t.setText(value);
        t.setTextSize(size);
        t.setTextColor(color);
        return t;
    }

    private TextView tap(String value, int size, View.OnClickListener click) {
        TextView t = label(value, size, TEXT);
        t.setPadding(dp(12), dp(6), dp(12), dp(6));
        t.setOnClickListener(click);
        return t;
    }

    private EditText box(String hint) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setSingleLine(true);
        e.setTextColor(TEXT);
        e.setHintTextColor(SOFT);
        e.setBackground(round(BAR, 22));
        e.setPadding(dp(16), dp(10), dp(16), dp(10));
        return e;
    }

    private GradientDrawable round(int color, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(radius));
        return shape;
    }
}
