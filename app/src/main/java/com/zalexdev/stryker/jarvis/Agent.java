package com.zalexdev.stryker.jarvis;

import org.json.JSONArray;
import org.json.JSONException;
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
        /** Mensaje enviado por el usuario mientras Jarvis trabaja, o null. */
        String pending();
    }

    private static final int MAX_RESULT = 4000;

    private final JSONArray history = new JSONArray();
    private volatile HttpURLConnection current;
    private int rejected;

    /** Corta la petición en curso. Va en otro hilo: cerrar el socket es una operación de red. */
    void abort() {
        final HttpURLConnection c = current;
        if (c != null) new Thread(c::disconnect).start();
    }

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
            while (!host.cancelled()) {
                for (String more = host.pending(); more != null; more = host.pending()) {
                    history.put(new JSONObject().put("role", "user").put("content", more));
                }
                shrink();
                JSONArray messages = new JSONArray();
                messages.put(new JSONObject().put("role", "system").put("content", system));
                for (int i = 0; i < history.length(); i++) messages.put(history.get(i));
                JSONObject body = new JSONObject().put("model", model).put("messages", messages)
                        .put("tools", Tools.schema()).put("max_tokens", 3000);

                JSONObject choice = post(host, account, token, body).getJSONArray("choices").getJSONObject(0);
                JSONObject reply = choice.getJSONObject("message");
                rejected = 0;
                if (host.cancelled()) {
                    close("(Detenido por el usuario.)");
                    return;
                }
                String content = reply.isNull("content") ? "" : reply.optString("content", "");
                JSONArray calls = reply.optJSONArray("tool_calls");

                JSONObject stored = new JSONObject().put("role", "assistant").put("content", content);
                if (calls == null || calls.length() == 0) {
                    if (content.trim().isEmpty()) {
                        close("(Sin respuesta.)");
                        host.say("La IA no devolvió respuesta"
                                + ("length".equals(choice.optString("finish_reason")) ? " (se quedó sin espacio)" : "")
                                + ". No des la tarea por terminada.");
                        return;
                    }
                    history.put(stored);
                    host.say(content);
                    String more = host.pending();
                    if (more == null) return;
                    history.put(new JSONObject().put("role", "user").put("content", more));
                    continue;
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
                        try {
                            result = host.runTool(name, new JSONObject(raw.isEmpty() ? "{}" : raw));
                        } catch (JSONException e) {
                            result = "Error: argumentos no válidos.";
                        }
                    }
                    // Se conserva el principio y sobre todo el final, donde salen los errores.
                    if (result.length() > MAX_RESULT) {
                        result = result.substring(0, 1000) + "\n…\n" + result.substring(result.length() - 3000);
                    }
                    history.put(new JSONObject().put("role", "tool")
                            .put("tool_call_id", call.optString("id")).put("content", result));
                }
            }
            close("(Detenido por el usuario.)");
        } catch (Exception e) {
            if (host.cancelled()) {
                close("(Detenido por el usuario.)");
                return;
            }
            String message = String.valueOf(e.getMessage());
            boolean bad = message.startsWith("Cloudflare 400") || message.startsWith("Cloudflare 413");
            // Si Cloudflare rechaza dos veces seguidas, el problema puede ser el propio historial.
            if (bad && ++rejected >= 2) {
                rejected = 0;
                reset();
                host.say("Error: " + message + "\nBorré la conversación para poder seguir.");
                return;
            }
            close("(Se interrumpió por un error.)");
            host.say("Error: " + message);
        }
    }

    /** En tareas largas recorta los resultados viejos para no llenar la memoria del modelo. */
    private void shrink() throws JSONException {
        for (int i = 0; i < history.length() - 8; i++) {
            JSONObject m = history.getJSONObject(i);
            String content = m.optString("content", "");
            if ("tool".equals(m.optString("role")) && content.length() > 300) {
                m.put("content", content.substring(0, 300) + "…");
            }
        }
    }

    /** Cierra el turno para que el historial siga siendo válido sin borrarlo. */
    private void close(String note) {
        try {
            history.put(new JSONObject().put("role", "assistant").put("content", note));
        } catch (JSONException e) {
            reset();
        }
    }

    private JSONObject post(Host host, String account, String token, JSONObject body) throws Exception {
        android.content.Context ctx = (host instanceof android.content.Context) ? (android.content.Context) host : null;
        if (ctx != null) {
            AiProvider.Config primary = AiProvider.load(ctx, "jarvis_");
            if (primary.token == null || primary.token.isEmpty()) primary.token = token;
            if (primary.account == null || primary.account.isEmpty()) primary.account = account;
            if (primary.model == null || primary.model.isEmpty()) primary.model = body.optString("model", "");
            java.util.List<AiProvider.Config> list = new java.util.ArrayList<>();
            list.add(primary);
            org.json.JSONArray extra = Failover.loadProfiles(ctx);
            for (int i = 0; i < extra.length(); i++) {
                org.json.JSONObject obj = extra.optJSONObject(i);
                if (obj == null) continue;
                AiProvider.Config c = new AiProvider.Config();
                c.provider = obj.optInt("provider", 0);
                c.account = obj.optString("account", "");
                c.base = obj.optString("base", "");
                c.token = obj.optString("token", "");
                c.model = obj.optString("model", "");
                if (!c.token.isEmpty() || c.provider == AiProvider.CUSTOM) list.add(c);
            }
            Exception last = null;
            for (AiProvider.Config cfg : list) {
                try {
                    String bUrl = AiProvider.base(cfg.provider, cfg.account, cfg.base) + "/chat/completions";
                    JSONObject reqBody = new JSONObject(body.toString());
                    if (cfg.model != null && !cfg.model.isEmpty()) reqBody.put("model", cfg.model);
                    return postUrl(host, bUrl, cfg.token, reqBody);
                } catch (Exception e) {
                    last = e;
                    if (host.cancelled()) throw e;
                }
            }
            if (last != null) throw last;
        }
        String fallbackUrl = account.trim().startsWith("http") ? account.trim() : "https://api.cloudflare.com/client/v4/accounts/" + account.trim() + "/ai/v1/chat/completions";
        return postUrl(host, fallbackUrl, token, body);
    }

    private JSONObject postUrl(Host host, String rawUrl, String token, JSONObject body) throws Exception {
        URL url = new URL(rawUrl);
        HttpURLConnection c = (HttpURLConnection) url.openConnection();
        current = c;
        try {
            if (host.cancelled()) throw new Exception("Detenido.");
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
            current = null;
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
