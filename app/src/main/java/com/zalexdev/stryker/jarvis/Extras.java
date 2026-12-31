package com.zalexdev.stryker.jarvis;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Iterator;
import java.util.Locale;

/** Historial de acciones, rutinas y recordatorios. */
final class Extras {

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("jarvis", Context.MODE_PRIVATE);
    }

    // --- Historial ---

    private static File file(Context c) {
        return new File(c.getFilesDir(), "jarvis_historial.txt");
    }

    static synchronized String history(Context c) {
        try {
            // readAllBytes pide API 26.
            java.io.RandomAccessFile f = new java.io.RandomAccessFile(file(c), "r");
            byte[] b = new byte[(int) f.length()];
            f.readFully(b);
            f.close();
            return new String(b, StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "";
        }
    }

    static synchronized void log(Context c, String line) {
        String all = history(c) + new SimpleDateFormat("dd/MM HH:mm:ss", Locale.US).format(new Date())
                + "  " + line.replace('\n', ' ') + "\n";
        if (all.length() > 20000) all = all.substring(all.indexOf('\n', all.length() - 15000) + 1);
        try (FileOutputStream out = new FileOutputStream(file(c))) {
            out.write(all.getBytes(StandardCharsets.UTF_8));
        } catch (Exception ignored) {}
    }

    static synchronized void clearHistory(Context c) {
        file(c).delete();
    }

    // --- Rutinas ---

    static String routines(Context c) {
        return prefs(c).getString("routines", "{}");
    }

    static synchronized String routine(Context c, String action, String name, String steps) throws Exception {
        JSONObject all = new JSONObject(routines(c));
        String key = name.trim().toLowerCase(Locale.getDefault());
        if ("ver".equals(action)) return all.length() == 0 ? "No hay rutinas." : all.toString();
        if (key.isEmpty()) return "Falta el nombre.";
        if ("guardar".equals(action)) {
            if (steps.trim().isEmpty()) return "Faltan los pasos.";
            all.put(key, steps);
        } else if ("borrar".equals(action)) {
            if (all.remove(key) == null) return "No existe esa rutina.";
        } else return "Usa guardar, ver o borrar.";
        prefs(c).edit().putString("routines", all.toString()).apply();
        return "Hecho.";
    }

    // --- Recordatorios ---

    private static JSONObject reminders(Context c) throws Exception {
        return new JSONObject(prefs(c).getString("reminders", "{}"));
    }

    private static PendingIntent alarm(Context c, String id, String text) {
        Intent i = new Intent(c, JarvisReminder.class).setData(Uri.parse("jarvis://aviso/" + id))
                .putExtra("id", id).putExtra("text", text);
        return PendingIntent.getBroadcast(c, 0, i,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private static void schedule(Context c, String id, long at, String text) {
        AlarmManager m = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        try {
            m.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, alarm(c, id, text));
        } catch (SecurityException e) {
            m.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, alarm(c, id, text));
        }
    }

    /** cuando: "HH:mm" (la próxima vez que sea esa hora) o "+N" minutos. */
    private static long parse(String when) {
        String w = when.trim();
        if (w.startsWith("+")) return System.currentTimeMillis() + Long.parseLong(w.substring(1).trim()) * 60000L;
        String[] p = w.split(":");
        int h = Integer.parseInt(p[0].trim()), min = Integer.parseInt(p[1].trim());
        if (h < 0 || h > 23 || min < 0 || min > 59) throw new IllegalArgumentException();
        Calendar t = Calendar.getInstance();
        t.set(Calendar.HOUR_OF_DAY, h);
        t.set(Calendar.MINUTE, min);
        t.set(Calendar.SECOND, 0);
        if (t.getTimeInMillis() <= System.currentTimeMillis()) t.add(Calendar.DATE, 1);
        return t.getTimeInMillis();
    }

    static synchronized String reminder(Context c, String action, String text, String when) throws Exception {
        JSONObject all = reminders(c);
        SimpleDateFormat f = new SimpleDateFormat("dd/MM HH:mm", Locale.US);
        if ("ver".equals(action)) {
            StringBuilder out = new StringBuilder();
            for (Iterator<String> k = all.keys(); k.hasNext(); ) {
                String id = k.next();
                JSONArray r = all.getJSONArray(id);
                out.append(id).append(": ").append(f.format(new Date(r.getLong(0))))
                        .append(' ').append(r.getString(1)).append('\n');
            }
            return out.length() == 0 ? "No hay recordatorios." : out.toString();
        }
        String result;
        if ("borrar".equals(action)) {
            String id = text.trim();
            if (all.remove(id) == null) return "No existe. Usa ver para saber el ID.";
            ((AlarmManager) c.getSystemService(Context.ALARM_SERVICE)).cancel(alarm(c, id, ""));
            result = "Borrado.";
        } else if ("crear".equals(action)) {
            long at;
            try { at = parse(when); } catch (Exception e) { return "Hora no válida: usa HH:mm o +minutos."; }
            String id = String.valueOf(System.currentTimeMillis() % 100000000L);
            all.put(id, new JSONArray().put(at).put(text));
            schedule(c, id, at, text);
            result = "Te aviso el " + f.format(new Date(at)) + ".";
        } else return "Usa crear, ver o borrar.";
        prefs(c).edit().putString("reminders", all.toString()).apply();
        return result;
    }

    static synchronized void fired(Context c, String id) {
        try {
            JSONObject all = reminders(c);
            all.remove(id);
            prefs(c).edit().putString("reminders", all.toString()).apply();
        } catch (Exception ignored) {}
    }

    /** Al reiniciar el teléfono Android borra las alarmas. */
    static synchronized void restore(Context c) {
        try {
            JSONObject all = reminders(c);
            for (Iterator<String> k = all.keys(); k.hasNext(); ) {
                String id = k.next();
                JSONArray r = all.getJSONArray(id);
                schedule(c, id, Math.max(r.getLong(0), System.currentTimeMillis() + 5000), r.getString(1));
            }
        } catch (Exception ignored) {}
    }
}
