package com.zalexdev.stryker.jarvis;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/** Vigilante de cambio automatico entre proveedores y proxies locales (sin gastar cuota de IA). */
final class Failover {

    private static final String FILE_NAME = "jarvis_failover_profiles.json";
    private static final long COOLDOWN_MS = 15 * 60 * 1000L; // 15 min de enfriamiento tras 429/caida
    private static final Map<String, Long> cooldownUntil = new HashMap<>();

    private Failover() {
    }

    static synchronized JSONArray loadProfiles(Context c) {
        File file = new File(c.getNoBackupFilesDir(), FILE_NAME);
        if (!file.exists()) return new JSONArray();
        try (FileInputStream in = new FileInputStream(file)) {
            ByteArrayOutputStream all = new ByteArrayOutputStream();
            byte[] b = new byte[4096];
            for (int n; (n = in.read(b)) > 0; ) all.write(b, 0, n);
            return new JSONArray(new String(all.toByteArray(), StandardCharsets.UTF_8));
        } catch (Exception e) {
            return new JSONArray();
        }
    }

    static synchronized void saveProfiles(Context c, JSONArray profiles) {
        try (FileOutputStream out = new FileOutputStream(new File(c.getNoBackupFilesDir(), FILE_NAME))) {
            out.write(profiles.toString().getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            android.util.Log.w("Jarvis", "failover save", e);
        }
    }

    /** Ejecuta chat intentando el perfil principal y rotando por los perfiles de respaldo. */
    static String chatWithFailover(Context c, AiProvider.Config primary, JSONArray messages) throws Exception {
        JSONArray profiles = loadProfiles(c);
        Exception last = null;

        // 1) Intentar el perfil principal si no esta en enfriamiento
        String primaryKey = keyOf(primary);
        if (!isCooling(primaryKey)) {
            try {
                return AiProvider.chat(primary, messages);
            } catch (Exception e) {
                last = e;
                if (shouldSwitch(e)) markCooldown(primaryKey);
                else throw e;
            }
        }

        // 2) Rotar por la lista de perfiles guardados (FreeLLMAPI, FreeRoute, freellmpool, freelm, OmniRoute, llmbuffet, etc.)
        for (int i = 0; i < profiles.length(); i++) {
            JSONObject obj = profiles.optJSONObject(i);
            if (obj == null || !obj.optBoolean("enabled", true)) continue;
            AiProvider.Config cfg = fromJson(obj);
            String k = keyOf(cfg);
            if (k.equals(primaryKey) || isCooling(k)) continue;
            try {
                return AiProvider.chat(cfg, messages);
            } catch (Exception e) {
                last = e;
                if (shouldSwitch(e)) markCooldown(k);
            }
        }

        throw last != null ? last : new IOException("Todos los proveedores estan en enfriamiento o sin configurar");
    }

    private static AiProvider.Config fromJson(JSONObject obj) {
        AiProvider.Config cfg = new AiProvider.Config();
        cfg.provider = obj.optInt("provider", AiProvider.CUSTOM);
        cfg.base = obj.optString("base", "");
        cfg.token = obj.optString("token", "");
        cfg.model = obj.optString("model", "");
        cfg.account = obj.optString("account", "");
        return cfg;
    }

    private static String keyOf(AiProvider.Config cfg) {
        return cfg.provider + "|" + cfg.base + "|" + cfg.model;
    }

    private static boolean isCooling(String key) {
        Long until = cooldownUntil.get(key);
        return until != null && System.currentTimeMillis() < until;
    }

    private static void markCooldown(String key) {
        cooldownUntil.put(key, System.currentTimeMillis() + COOLDOWN_MS);
    }

    private static boolean shouldSwitch(Exception e) {
        String msg = e.getMessage() == null ? "" : e.getMessage().toLowerCase();
        return msg.contains("429") || msg.contains("límite") || msg.contains("limite")
                || msg.contains("402") || msg.contains("500") || msg.contains("502")
                || msg.contains("503") || msg.contains("504") || msg.contains("timeout")
                || msg.contains("connection") || msg.contains("refused");
    }
}
