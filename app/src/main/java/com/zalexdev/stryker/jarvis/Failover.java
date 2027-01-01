package com.zalexdev.stryker.jarvis;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.text.InputType;
import android.widget.EditText;

import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Vigilante de cuotas: cambia de proveedor por código, sin gastar IA. */
final class Failover {

    private static final String FILE = "jheykou_proveedores";
    private static final String TEMPLATE = "# nombre | url | clave | modelo\n"
            + "# Orden = prioridad. Las líneas sin clave o modelo se ignoran.\n"
            + "Gemini | https://generativelanguage.googleapis.com/v1beta/openai | | \n"
            + "OpenRouter | https://openrouter.ai/api/v1 | | \n"
            + "NVIDIA | https://integrate.api.nvidia.com/v1 | | \n"
            + "Cerebras | https://api.cerebras.ai/v1 | | \n"
            + "Groq | https://api.groq.com/openai/v1 | | openai/gpt-oss-120b\n"
            + "# FreeLLMAPI u otro: nombre | http://127.0.0.1:3001/v1 | clave | modelo\n";

    /** Hasta cuándo se salta cada proveedor. */
    private static final Map<String, Long> resting = new HashMap<>();

    private static final class Profile {
        final String name, url, key, model;

        Profile(String name, String url, String key, String model) {
            this.name = name;
            this.url = url;
            this.key = key;
            this.model = model;
        }

        String id() {
            return url + "|" + key + "|" + model;
        }
    }

    /** "proveedores" abre el editor. No pasa por la IA ni por el historial. */
    static boolean command(Agent.Host host, String text) {
        if (!text.trim().equalsIgnoreCase("proveedores") || !(host instanceof Activity)) return false;
        Activity a = (Activity) host;
        a.runOnUiThread(() -> {
            EditText box = new EditText(a);
            box.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                    | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
            box.setHorizontallyScrolling(true);
            String saved = read(a);
            box.setText(saved.isEmpty() ? TEMPLATE : saved);
            new AlertDialog.Builder(a).setTitle("Proveedores de respaldo").setView(box)
                    .setPositiveButton("Guardar", (d, w) -> {
                        write(a, box.getText().toString());
                        resting.clear();
                    })
                    .setNegativeButton("Cancelar", null).show();
        });
        host.say("Abrí la lista de proveedores. El de Ajustes sigue siendo el primero.");
        return true;
    }

    /** Prueba los proveedores en orden hasta que uno conteste. */
    static JSONObject call(Agent agent, Agent.Host host, String account, String token, String model,
                           JSONObject body) throws Exception {
        List<Profile> all = new ArrayList<>();
        String first = account.trim();
        all.add(new Profile("Principal", first.startsWith("http") ? first
                : "https://api.cloudflare.com/client/v4/accounts/" + first + "/ai/v1/chat/completions", token, model));
        if (host instanceof Context) all.addAll(parse(read((Context) host)));

        // Si todos están descansando, se intenta con todos otra vez.
        List<Profile> ready = new ArrayList<>();
        for (Profile p : all) {
            Long until = resting.get(p.id());
            if (until == null || System.currentTimeMillis() >= until) ready.add(p);
        }
        if (ready.isEmpty()) ready = all;

        Exception last = null;
        for (Profile p : ready) {
            if (host.cancelled()) break;
            if (last != null) host.step("Cambiando a " + p.name);
            try {
                JSONObject reply = agent.post(host, p.url, p.key, body.put("model", p.model));
                reply.getJSONArray("choices").getJSONObject(0).getJSONObject("message");
                return reply;
            } catch (Exception e) {
                if (host.cancelled()) throw e;
                last = e;
                long rest = rest(String.valueOf(e.getMessage()));
                if (rest > 0) resting.put(p.id(), System.currentTimeMillis() + rest);
            }
        }
        if (last == null) throw new IOException("Detenido.");
        throw last;
    }

    /** Minutos de descanso según el error, en milisegundos. */
    static long rest(String error) {
        long minute = 60_000L;
        if (error.startsWith("Cloudflare 429")) return 15 * minute;
        if (error.matches("(?s)Cloudflare 40[1-4].*")) return 360 * minute;
        // 400 y 413 suelen ser de esta petición (muy grande), no del proveedor.
        if (error.startsWith("Cloudflare 400") || error.startsWith("Cloudflare 413")) return 0;
        return 2 * minute;
    }

    private static List<Profile> parse(String text) {
        List<Profile> out = new ArrayList<>();
        for (String line : text.split("\n")) {
            if (line.trim().startsWith("#")) continue;
            String[] f = line.split("\\|", -1);
            if (f.length != 4) continue;
            String url = f[1].trim().replaceAll("/+$", "").replaceAll("/chat/completions$", "");
            String key = f[2].trim(), model = f[3].trim();
            if (!url.startsWith("http") || key.isEmpty() || model.isEmpty()) continue;
            out.add(new Profile(f[0].trim(), url + "/chat/completions", key, model));
        }
        return out;
    }

    private static String read(Context c) {
        File file = new File(c.getNoBackupFilesDir(), FILE);
        try (FileInputStream in = new FileInputStream(file)) {
            byte[] data = new byte[(int) file.length()];
            int n = 0, r;
            while (n < data.length && (r = in.read(data, n, data.length - n)) > 0) n += r;
            return new String(data, 0, n, StandardCharsets.UTF_8);
        } catch (IOException e) {
            return "";
        }
    }

    private static void write(Context c, String text) {
        try (FileOutputStream out = new FileOutputStream(new File(c.getNoBackupFilesDir(), FILE))) {
            out.write(text.getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            android.util.Log.w("Jheykou", "proveedores", e);
        }
    }
}
