package com.zalexdev.stryker.jarvis;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/** Bucle del agente: pregunta a la IA, ejecuta herramientas y repite. */
final class Agent {

    interface Host {
        String runTool(String name, JSONObject args);
        boolean cancelled();
        void say(String text);
        void step(String text);
    }

    private static final int MAX_STEPS = 8;
    private static final int MAX_RESULT = 4000;

    private final JSONArray history = new JSONArray();

    void reset() {
        while (history.length() > 0) history.remove(0);
    }

    void ask(Host host, String account, String token, String model, String system, String text) {
        try {
            // Conserva la charla corta para no gastar la cuota diaria.
            while (history.length() > 24) history.remove(0);
            while (history.length() > 0 && !"user".equals(history.getJSONObject(0).optString("role"))) {
                history.remove(0);
            }
            history.put(new JSONObject().put("role", "user").put("content", text));
            for (int step = 0; step < MAX_STEPS && !host.cancelled(); step++) {
                JSONArray messages = new JSONArray();
                messages.put(new JSONObject().put("role", "system").put("content", system));
                for (int i = 0; i < history.length(); i++) messages.put(history.get(i));
                JSONObject body = new JSONObject().put("model", model).put("messages", messages)
                        .put("tools", Tools.schema()).put("max_tokens", 1200);

                JSONObject reply = post(account, token, body).getJSONArray("choices")
                        .getJSONObject(0).getJSONObject("message");
                if (host.cancelled()) return;
                String content = reply.isNull("content") ? "" : reply.optString("content", "");
                JSONArray calls = reply.optJSONArray("tool_calls");

                JSONObject stored = new JSONObject().put("role", "assistant").put("content", content);
                if (calls == null || calls.length() == 0) {
                    history.put(stored);
                    host.say(content.isEmpty() ? "Listo." : content);
                    return;
                }
                history.put(stored.put("tool_calls", calls));
                for (int i = 0; i < calls.length(); i++) {
                    JSONObject call = calls.getJSONObject(i);
                    JSONObject function = call.getJSONObject("function");
                    String name = function.getString("name");
                    String result;
                    if (host.cancelled()) {
                        result = "Cancelado por el usuario.";
                    } else {
                        host.step(name);
                        String raw = function.optString("arguments", "{}");
                        result = host.runTool(name, new JSONObject(raw.isEmpty() ? "{}" : raw));
                    }
                    if (result.length() > MAX_RESULT) result = result.substring(0, MAX_RESULT) + "…";
                    history.put(new JSONObject().put("role", "tool")
                            .put("tool_call_id", call.optString("id")).put("content", result));
                }
            }
            if (!host.cancelled()) host.say("Llegué al máximo de pasos. Dime si continúo.");
        } catch (Exception e) {
            // Un historial a medias rompería la siguiente petición.
            reset();
            host.say("Error: " + e.getMessage());
        }
    }

    private static JSONObject post(String account, String token, JSONObject body) throws Exception {
        URL url = new URL("https://api.cloudflare.com/client/v4/accounts/" + account + "/ai/v1/chat/completions");
        HttpURLConnection c = (HttpURLConnection) url.openConnection();
        try {
            c.setRequestMethod("POST");
            c.setConnectTimeout(20000);
            c.setReadTimeout(90000);
            c.setDoOutput(true);
            c.setRequestProperty("Authorization", "Bearer " + token);
            c.setRequestProperty("Content-Type", "application/json");
            try (OutputStream out = c.getOutputStream()) {
                out.write(body.toString().getBytes(StandardCharsets.UTF_8));
            }
            int code = c.getResponseCode();
            String text = read(code < 400 ? c.getInputStream() : c.getErrorStream());
            if (code >= 400) {
                throw new Exception("Cloudflare " + code + ": " + text.substring(0, Math.min(300, text.length())));
            }
            return new JSONObject(text);
        } finally {
            c.disconnect();
        }
    }

    private static String read(InputStream in) throws Exception {
        if (in == null) return "";
        try (InputStream stream = in) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] b = new byte[4096];
            int n;
            while ((n = stream.read(b)) > 0) out.write(b, 0, n);
            return out.toString("UTF-8");
        }
    }
}
