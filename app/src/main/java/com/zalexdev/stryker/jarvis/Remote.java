package com.zalexdev.stryker.jarvis;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.widget.Toast;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.ConcurrentLinkedQueue;

/** Órdenes por WhatsApp: solo de autorizados y empezando por la palabra clave. La revisa el código, no la IA. */
final class Remote {

    private static final ConcurrentLinkedQueue<String> orders = new ConcurrentLinkedQueue<>();

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("jarvis_remote", Context.MODE_PRIVATE);
    }

    static String next() {
        return orders.poll();
    }

    private static boolean isConfig(String text) {
        String t = text.trim().toLowerCase(Locale.ROOT);
        return t.startsWith("clave externa") || t.startsWith("autorizar ") || t.equals("restaurar reglas");
    }

    /** Comandos escritos en la app. No pasan por la IA ni por el historial. */
    static boolean configure(Context c, String text) {
        String t = text.trim(), low = t.toLowerCase(Locale.ROOT), done;
        if (low.startsWith("clave externa ")) {
            prefs(c).edit().putString("key", t.substring(14).trim()).apply();
            done = "Palabra clave guardada";
        } else if (low.startsWith("autorizar ")) {
            prefs(c).edit().putString("who", t.substring(10).trim()).apply();
            done = "Contacto autorizado guardado";
        } else return false;
        Toast.makeText(c, done, Toast.LENGTH_LONG).show();
        return true;
    }

    private static boolean authorized(Context c, String chat, String id) {
        for (String one : prefs(c).getString("who", "").split(",")) {
            String w = one.trim();
            if (w.isEmpty()) continue;
            String digits = w.replaceAll("[+\\s-]", "");
            if (digits.matches("\\d{10,15}")) {
                if (id != null && id.endsWith("@s.whatsapp.net") && id.substring(0, id.indexOf('@')).endsWith(digits)) return true;
            } else if (w.equalsIgnoreCase(chat.trim())) return true;
        }
        return false;
    }

    /** true si algún mensaje nuevo era una orden válida. */
    static boolean take(Context c, String chat, String shortcut, List<Bundle> news) {
        String key = prefs(c).getString("key", "");
        if (key.length() < 4 || !authorized(c, chat, shortcut)) return false;
        boolean found = false;
        for (Bundle m : news) {
            String body = String.valueOf(m.getCharSequence("text")).trim();
            if (System.currentTimeMillis() - m.getLong("time") > 2 * 60 * 1000) continue;
            if (!body.regionMatches(true, 0, key, 0, key.length())) continue;
            String order = body.substring(key.length()).replaceFirst("^[\\s,:.]+", "");
            if (order.isEmpty() || isConfig(order)) continue;
            orders.add(order);
            found = true;
        }
        if (found) {
            JarvisActivity open = JarvisActivity.activeInstance;
            if (open != null) open.runOnUiThread(open::runRemote);
            else c.startActivity(new Intent(c, JarvisActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        }
        return found;
    }
}
