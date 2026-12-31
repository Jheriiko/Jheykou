package com.zalexdev.stryker.jarvis;

import android.content.Context;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;

/**
 * Simple persistent memory store for Jarvis.
 *
 * The store keeps an ordered list of facts (strings) in a JSON array saved
 * in the app's internal files directory as {@code jarvis_memory.json}.
 * It is thread‑safe and survives app restarts because the file is stored in
 * internal storage (private to the app).
 */
public class MemoryStore {
    private static final String TAG = "MemoryStore";
    private static final String FILE_NAME = "jarvis_memory.json";

    /**
     * Returns the full JSON array as a string. If the file does not exist an
     * empty array ("[]") is returned.
     */
    public static synchronized String getAll(Context ctx) {
        File f = new File(ctx.getFilesDir(), FILE_NAME);
        if (!f.exists()) {
            return "[]";
        }
        try (FileInputStream fis = new FileInputStream(f)) {
            byte[] data = new byte[(int) f.length()];
            int read = fis.read(data);
            if (read != data.length) {
                Log.w(TAG, "Incomplete read of memory file");
            }
            return new String(data);
        } catch (IOException e) {
            Log.e(TAG, "Error reading memory file", e);
            return "[]";
        }
    }

    /**
     * Appends a new fact to the memory store.
     */
    public static synchronized void addFact(Context ctx, String fact) {
        JSONArray arr = new JSONArray();
        try {
            String existing = getAll(ctx);
            arr = new JSONArray(existing);
        } catch (JSONException e) {
            Log.w(TAG, "Corrupted memory file, resetting", e);
            arr = new JSONArray();
        }
        arr.put(fact);
        writeArray(ctx, arr);
    }

    private static final int MAX_ENTRIES = 200;
    private static final int MAX_TEXT = 2000;
    /** Un solo hilo: los mensajes se guardan en orden y sin frenar la pantalla. */
    private static final java.util.concurrent.ExecutorService IO =
            java.util.concurrent.Executors.newSingleThreadExecutor();

    /** Guarda un mensaje del chat; solo se conservan los últimos MAX_ENTRIES. */
    public static void addChatEntry(Context ctx, String role, String content) {
        final Context app = ctx.getApplicationContext();
        final long now = System.currentTimeMillis();
        IO.execute(() -> append(app, now, role, content));
    }

    private static synchronized void append(Context ctx, long time, String role, String content) {
        JSONArray arr;
        try {
            arr = new JSONArray(getAll(ctx));
        } catch (JSONException e) {
            Log.w(TAG, "Corrupted memory file while adding chat entry, resetting", e);
            arr = new JSONArray();
        }
        try {
            String text = content.length() > MAX_TEXT ? content.substring(0, MAX_TEXT) + "…" : content;
            arr.put(new org.json.JSONObject().put("timestamp", time).put("role", role).put("content", text));
        } catch (JSONException e) {
            Log.e(TAG, "Failed to build chat entry JSON", e);
        }
        while (arr.length() > MAX_ENTRIES) arr.remove(0);
        writeArray(ctx, arr);
    }

    private static void writeArray(Context ctx, JSONArray arr) {
        File f = new File(ctx.getFilesDir(), FILE_NAME);
        try (FileOutputStream fos = new FileOutputStream(f, false)) {
            fos.write(arr.toString().getBytes());
        } catch (IOException e) {
            Log.e(TAG, "Error writing memory file", e);
        }
    }

    /** Devuelve los últimos mensajes guardados en formato legible para el prompt de Jarvis. */
    public static synchronized String getRecentChat(Context ctx, int limit) {
        try {
            JSONArray arr = new JSONArray(getAll(ctx));
            int start = Math.max(0, arr.length() - limit);
            StringBuilder sb = new StringBuilder();
            for (int i = start; i < arr.length(); i++) {
                org.json.JSONObject obj = arr.optJSONObject(i);
                if (obj != null && obj.has("role") && obj.has("content")) {
                    String r = obj.optString("role", "user").equals("user") ? "Usuario" : "Jarvis";
                    sb.append(r).append(": ").append(obj.optString("content", "")).append("\n");
                }
            }
            return sb.toString().trim();
        } catch (Throwable t) {
            return "";
        }
    }

}
