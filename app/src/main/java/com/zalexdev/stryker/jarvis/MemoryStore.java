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

    private static void writeArray(Context ctx, JSONArray arr) {
        File f = new File(ctx.getFilesDir(), FILE_NAME);
        try (FileOutputStream fos = new FileOutputStream(f, false)) {
            fos.write(arr.toString().getBytes());
        } catch (IOException e) {
            Log.e(TAG, "Error writing memory file", e);
        }
    }
}
