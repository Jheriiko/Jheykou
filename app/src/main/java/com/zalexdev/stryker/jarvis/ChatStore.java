package com.zalexdev.stryker.jarvis;

import android.content.Context;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Una carpeta por chat: info.json (datos y ajustes) e historial.jsonl. No entra en copias de seguridad. */
final class ChatStore {

    static final String CLIENT = "cliente", ME = "yo", AI = "ia";
    private static final int KEEP = 200;

    private ChatStore() {
    }

    static String id(String key) {
        try {
            StringBuilder out = new StringBuilder();
            for (byte b : MessageDigest.getInstance("SHA-1").digest(key.getBytes(StandardCharsets.UTF_8))) {
                out.append(String.format("%02x", b & 0xff));
            }
            return out.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static File root(Context c) {
        return new File(c.getNoBackupFilesDir(), "whatsapp_chats");
    }

    /** La carpeta de un chat: los de Telegram (tgN-...) van aparte, una raíz por cuenta. */
    private static File folder(Context c, String id) {
        return id.startsWith("tg") ? new File(telegramRoot(c, id.charAt(2) - '0'), id) : new File(root(c), id);
    }

    private static File telegramRoot(Context c, int account) {
        return new File(c.getNoBackupFilesDir(), "telegram_chats_" + account);
    }

    static synchronized JSONObject info(Context c, String id) {
        try {
            List<String> lines = read(new File(folder(c, id), "info.json"));
            return lines.isEmpty() ? new JSONObject() : new JSONObject(lines.get(0));
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    static synchronized void set(Context c, String id, String name, Object value) {
        try {
            JSONObject o = info(c, id).put(name, value);
            write(new File(folder(c, id), "info.json"), Collections.singletonList(o.toString()));
        } catch (Exception e) {
            android.util.Log.w("Jarvis", "chat", e);
        }
    }

    static synchronized void add(Context c, String id, String who, String text, long time) {
        try {
            File file = new File(folder(c, id), "historial.jsonl");
            List<String> lines = read(file);
            lines.add(new JSONObject().put("t", time).put("who", who).put("text", text).toString());
            if (lines.size() > KEEP) lines = lines.subList(lines.size() - KEEP, lines.size());
            write(file, lines);
            set(c, id, "updated", System.currentTimeMillis());
        } catch (Exception e) {
            android.util.Log.w("Jarvis", "chat", e);
        }
    }

    /** Los últimos mensajes de este chat, del más antiguo al más reciente. */
    static synchronized List<JSONObject> history(Context c, String id, int limit) {
        List<JSONObject> out = new ArrayList<>();
        try {
            List<String> lines = read(new File(folder(c, id), "historial.jsonl"));
            for (int i = Math.max(0, lines.size() - limit); i < lines.size(); i++) {
                out.add(new JSONObject(lines.get(i)));
            }
        } catch (Exception e) {
            android.util.Log.w("Jarvis", "chat", e);
        }
        return out;
    }

    /** Ids de los chats, el más reciente primero. */
    static synchronized List<String> list(Context c) {
        return sorted(c, root(c));
    }

    static synchronized List<String> telegram(Context c, int account) {
        return sorted(c, telegramRoot(c, account));
    }

    private static List<String> sorted(Context c, File dir) {
        List<String> ids = new ArrayList<>();
        String[] names = dir.list();
        if (names != null) Collections.addAll(ids, names);
        Collections.sort(ids, (a, b) -> Long.compare(info(c, b).optLong("updated"), info(c, a).optLong("updated")));
        return ids;
    }

    static synchronized void delete(Context c, String id) {
        File folder = folder(c, id);
        File[] files = folder.listFiles();
        if (files != null) for (File f : files) f.delete();
        folder.delete();
    }

    private static List<String> read(File file) throws IOException {
        List<String> out = new ArrayList<>();
        if (!file.exists()) return out;
        try (BufferedReader in = new BufferedReader(
                new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8))) {
            for (String line; (line = in.readLine()) != null; ) if (!line.isEmpty()) out.add(line);
        }
        return out;
    }

    private static void write(File file, List<String> lines) throws IOException {
        File folder = file.getParentFile();
        if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException("No se pudo crear la carpeta");
        File temp = new File(folder, file.getName() + ".tmp");
        try (OutputStream out = new FileOutputStream(temp)) {
            for (String line : lines) out.write((line + "\n").getBytes(StandardCharsets.UTF_8));
        }
        if (!temp.renameTo(file)) throw new IOException("No se pudo guardar");
    }
}
