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
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** La IA de WhatsApp: proveedor, token y modelo propios. Todos hablan el formato de OpenAI. */
final class AiProvider {

    static final String[] NAMES = {"Cloudflare Workers AI", "Google Gemini", "OpenAI", "Anthropic (Claude)", "Groq",
            "OpenRouter", "DeepSeek", "Mistral", "NVIDIA", "Cerebras", "xAI (Grok)", "Hugging Face",
            "FreeLLMAPI", "FreeRoute", "freellmpool", "freelm", "OmniRoute", "llmbuffet", "Together AI", "Fireworks AI", "SambaNova", "SiliconFlow", "Pollinations AI", "Cohere", "Otro (compatible con OpenAI)"};
    private static final String[] BASES = {"", "https://generativelanguage.googleapis.com/v1beta/openai",
            "https://api.openai.com/v1", "https://api.anthropic.com/v1", "https://api.groq.com/openai/v1",
            "https://openrouter.ai/api/v1", "https://api.deepseek.com/v1", "https://api.mistral.ai/v1",
            "https://integrate.api.nvidia.com/v1", "https://api.cerebras.ai/v1", "https://api.x.ai/v1",
            "https://router.huggingface.co/v1", "http://127.0.0.1:8000/v1", "http://127.0.0.1:8080/v1", "http://127.0.0.1:8001/v1", "http://127.0.0.1:8002/v1", "http://127.0.0.1:3000/v1", "http://127.0.0.1:8003/v1", "https://api.together.xyz/v1", "https://api.fireworks.ai/inference/v1", "https://api.sambanova.ai/v1", "https://api.siliconflow.com/v1", "https://text.pollinations.ai/openai", "https://api.cohere.ai/compatibility/v1", ""};
    static final int CLOUDFLARE = 0, CUSTOM = 24;
    static final String WHATSAPP = "wa_", TELEGRAM = "tg_";
    static final String CLOUDFLARE_MODEL = "@cf/openai/gpt-oss-120b";

    static final class Config {
        int provider;
        String token = "", base = "", model = "", account = "";
    }

    private AiProvider() {
    }

    /** Proveedor según el comienzo del token; -1 si no se puede saber. */
    static int detect(String token) {
        String[][] prefixes = {{"AIza", "1"}, {"AQ.", "1"}, {"sk-ant-", "3"}, {"sk-or-", "5"}, {"sk-", "2"},
                {"gsk_", "4"}, {"nvapi-", "8"}, {"csk-", "9"}, {"xai-", "10"}, {"hf_", "11"}, {"fw_", "19"}, {"tgp_", "18"}};
        for (String[] p : prefixes) if (token.startsWith(p[0])) return Integer.parseInt(p[1]);
        return -1;
    }

    static String base(int provider, String account, String custom) {
        if (provider == CLOUDFLARE) {
            // Antes se podía escribir la URL completa en el campo de la cuenta.
            if (account.startsWith("https://")) return account.replaceAll("/chat/completions/*$", "");
            return "https://api.cloudflare.com/client/v4/accounts/" + account + "/ai/v1";
        }
        return provider == CUSTOM ? custom.trim().replaceAll("/+$", "").replaceAll("/chat/completions$", "")
                : BASES[provider];
    }

    static synchronized Config load(Context c) {
        return load(c, WHATSAPP);
    }

    /** Cada tarjeta guarda su propio proveedor, token y modelo (prefijo wa_ o tg_). */
    static synchronized Config load(Context c, String pre) {
        // Una sola vez: WhatsApp copia lo que ya estaba en Jarvis; desde ahí son independientes.
        if (WHATSAPP.equals(pre) && read(c, "wa_provider").isEmpty()) {
            for (String name : new String[]{"account", "token", "model"}) {
                if (read(c, "wa_" + name).isEmpty()) write(c, "wa_" + name, read(c, "jarvis_" + name));
            }
            write(c, "wa_provider", String.valueOf(CLOUDFLARE));
        }
        Config cfg = new Config();
        try {
            cfg.provider = Integer.parseInt(read(c, pre + "provider"));
        } catch (NumberFormatException e) {
            cfg.provider = CLOUDFLARE;
        }
        if (cfg.provider < 0 || cfg.provider > CUSTOM) cfg.provider = CLOUDFLARE;
        cfg.token = read(c, pre + "token");
        cfg.base = read(c, pre + "base");
        cfg.model = read(c, pre + "model");
        cfg.account = read(c, pre + "account");
        return cfg;
    }

    static synchronized void save(Context c, String pre, Config cfg) {
        write(c, pre + "provider", String.valueOf(cfg.provider));
        write(c, pre + "token", cfg.token);
        write(c, pre + "base", cfg.base);
        write(c, pre + "model", cfg.model);
        write(c, pre + "account", cfg.account);
    }

    private static String read(Context c, String name) {
        File file = new File(c.getNoBackupFilesDir(), name);
        try (FileInputStream in = new FileInputStream(file)) {
            return new String(bytes(in), StandardCharsets.UTF_8).trim();
        } catch (IOException e) {
            return "";
        }
    }

    private static void write(Context c, String name, String value) {
        try (FileOutputStream out = new FileOutputStream(new File(c.getNoBackupFilesDir(), name))) {
            out.write(value.trim().getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            android.util.Log.w("Jarvis", "ia", e);
        }
    }

    private static byte[] bytes(InputStream in) throws IOException {
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        byte[] b = new byte[4096];
        for (int n; (n = in.read(b)) > 0; ) all.write(b, 0, n);
        return all.toByteArray();
    }

    static String http(String url, String token, JSONObject body) throws Exception {
        if (!url.startsWith("https://") && !url.startsWith("http://127.0.0.1") && !url.startsWith("http://localhost")) throw new IOException("La URL debe empezar por https:// (o http://localhost / 127.0.0.1)");
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        try {
            h.setConnectTimeout(20000);
            h.setReadTimeout(60000);
            if (!token.isEmpty()) h.setRequestProperty("Authorization", "Bearer " + token);
            if (url.startsWith("https://api.anthropic.com/")) {
                h.setRequestProperty("x-api-key", token);
                h.setRequestProperty("anthropic-version", "2023-06-01");
            }
            if (body != null) {
                h.setDoOutput(true);
                h.setRequestProperty("Content-Type", "application/json");
                try (OutputStream out = h.getOutputStream()) {
                    out.write(body.toString().getBytes(StandardCharsets.UTF_8));
                }
            }
            int code = h.getResponseCode();
            if (code >= 300) {
                String why = code == 401 || code == 403 ? "token rechazado"
                        : code == 404 ? "modelo o URL no encontrados"
                        : code == 429 ? "límite de uso alcanzado" : "error del proveedor";
                throw new IOException(why + " (" + code + ")");
            }
            try (InputStream in = h.getInputStream()) {
                return new String(bytes(in), StandardCharsets.UTF_8);
            }
        } finally {
            h.disconnect();
        }
    }

    /** Envía la conversación y devuelve solo el texto de la respuesta. */
    static String chat(Config cfg, JSONArray messages) throws Exception {
        String _b = base(cfg.provider, cfg.account, cfg.base);
        boolean _local = _b.startsWith("http://127.0.0.1") || _b.startsWith("http://localhost");
        if (cfg.token.isEmpty() && !_local) throw new IOException("falta el token de la IA (Ajustes de WhatsApp)");
        if (cfg.provider == CLOUDFLARE && cfg.account.isEmpty()) throw new IOException("falta el Account ID");
        String model = cfg.model.isEmpty() && cfg.provider == CLOUDFLARE ? CLOUDFLARE_MODEL : cfg.model;
        if (model.isEmpty()) throw new IOException("falta elegir el modelo");
        JSONObject body = new JSONObject().put("model", model).put("messages", messages);
        if (cfg.provider == CLOUDFLARE) body.put("max_tokens", 800);
        String all = cfg.provider == CLOUDFLARE ? CloudflareRotator.enviar(cfg, body) : http(base(cfg.provider, cfg.account, cfg.base) + "/chat/completions", cfg.token, body);
        JSONObject reply = new JSONObject(all).getJSONArray("choices").getJSONObject(0).getJSONObject("message");
        String text = reply.isNull("content") ? "" : reply.optString("content", "");
        return text.replaceAll("(?s)<think>.*?(</think>|$)", "").trim();
    }

    /** Modelos de conversación que ofrece el proveedor, los más recomendables primero. */
    static List<String> models(Config cfg) throws Exception {
        String all = http(base(cfg.provider, cfg.account, cfg.base) + "/models", cfg.token, null);
        JSONArray data = new JSONObject(all).getJSONArray("data");
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < data.length(); i++) {
            ids.add(data.getJSONObject(i).getString("id").replaceFirst("^models/", ""));
        }
        String[] preferred = {"flash(?!.*(lite|preview|exp))", "haiku", "gpt.*mini", "llama.*70b.*(instruct|versatile)",
                "deepseek-chat", "mistral-small", "sonnet", "gpt-oss", "llama.*(instruct|instant)", "qwen", "."};
        Pattern other = Pattern.compile("embed|rerank|vision|-vl|guard|reward|whisper|tts|safety|parse|clip|ocr|"
                + "translate|coder|code|diffusion|audio|dall|image|moderation|realtime|transcribe|search|davinci|"
                + "babbage|sora|veo|imagen|live");
        List<String> out = new ArrayList<>();
        for (String p : preferred) {
            for (String id : ids) {
                String low = id.toLowerCase(Locale.ROOT);
                if (!out.contains(id) && !other.matcher(low).find() && Pattern.compile(p).matcher(low).find()) {
                    out.add(id);
                }
            }
        }
        return out;
    }

    /** Busca un modelo que de verdad conteste y lo deja puesto en cfg. */
    static List<String> detectModel(Config cfg) throws Exception {
        JSONArray hello = new JSONArray().put(new JSONObject().put("role", "user").put("content", "Hola"));
        if (cfg.provider == CLOUDFLARE) {
            chat(cfg, hello);
            return new ArrayList<>();
        }
        List<String> found = models(cfg);
        if (found.isEmpty()) throw new IOException("el proveedor no ofrece modelos de conversación");
        List<String> attempts = new ArrayList<>(found.subList(0, Math.min(6, found.size())));
        if (!cfg.model.isEmpty() && found.contains(cfg.model)) attempts.add(0, cfg.model);
        Exception last = null;
        for (String model : attempts) {
            cfg.model = model;
            try {
                chat(cfg, hello);
                return found;
            } catch (Exception e) {
                last = e;
            }
        }
        cfg.model = "";
        throw last;
    }
}
