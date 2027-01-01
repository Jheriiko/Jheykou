package com.zalexdev.stryker.jarvis;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Gestor de cuentas de IA: recuerda cuál sirve, cuál no tiene cuota y cuándo reintentar. */
final class Gestor {

    private static final String OK = "ok", SIN_CUOTA = "cuota", CLAVE = "clave", ERROR = "error";
    private static final long MIN = 60 * 1000L;
    private static final Pattern CODE = Pattern.compile("(?:\\(|^Cloudflare )([45]\\d\\d)");
    private static ScheduledExecutorService vigia;

    private static final Object PRUEBAS = new Object();

    private Gestor() {
    }

    /** Cuentas utilizables ahora: primero la principal y luego las de respaldo. */
    static List<AiProvider.Config> candidatos(Context c, AiProvider.Config principal) throws IOException {
        vigilar(c);
        List<AiProvider.Config> listos = new ArrayList<>(), dudosos = new ArrayList<>();
        List<String> vistos = new ArrayList<>();
        long proximo = Long.MAX_VALUE;
        List<AiProvider.Config> todas = respaldos(c);
        todas.add(0, principal);
        // La más capaz primero; en empate se respeta el orden original.
        todas.sort((a, b) -> puntos(elegido(c, b)) - puntos(elegido(c, a)));
        for (AiProvider.Config cfg : todas) {
            String k = clave(cfg);
            if (!completa(cfg) || vistos.contains(k)) continue;
            vistos.add(k);
            long hasta = prefs(c).getLong(k + "hasta", 0);
            if (System.currentTimeMillis() >= hasta) {
                listos.add(cfg);
            } else {
                proximo = Math.min(proximo, hasta);
                if (ERROR.equals(prefs(c).getString(k + "estado", ""))) dudosos.add(cfg);
            }
        }
        // Un fallo de red no debe dejarnos sin nada que probar.
        if (listos.isEmpty()) listos = dudosos;
        if (listos.isEmpty()) {
            if (proximo == Long.MAX_VALUE) throw new IOException("No hay cuentas de IA configuradas.");
            long falta = (proximo - System.currentTimeMillis()) / MIN + 1;
            throw new IOException("Ninguna cuenta disponible. Reintento en " + falta + " min.");
        }
        return listos;
    }

    /** Modelo válido para esa cuenta; si no tiene, lo detecta una vez y lo recuerda. */
    static String modelo(Context c, AiProvider.Config cfg) throws Exception {
        String mejor = elegido(c, cfg);
        if (!mejor.isEmpty()) return mejor;
        if (cfg.provider == AiProvider.CLOUDFLARE) return AiProvider.CLOUDFLARE_MODEL;
        String k = clave(cfg);
        String guardado = prefs(c).getString(k + "modelo", "");
        if (guardado.isEmpty()) {
            AiProvider.Config copia = copiar(cfg);
            AiProvider.detectModel(copia);
            guardado = copia.model;
            prefs(c).edit().putString(k + "modelo", guardado).apply();
        }
        return guardado;
    }

    static void funciono(Context c, AiProvider.Config cfg) {
        String k = clave(cfg);
        prefs(c).edit().putString(k + "estado", OK).remove(k + "hasta").remove(k + "fallos").apply();
    }

    static void fallo(Context c, AiProvider.Config cfg, Exception e) {
        String k = clave(cfg);
        Matcher m = CODE.matcher(String.valueOf(e.getMessage()));
        int code = m.find() ? Integer.parseInt(m.group(1)) : 0;
        // 400 y 413 suelen ser culpa de la petición, no de la cuenta.
        if (code == 400 || code == 413) return;
        int fallos = prefs(c).getInt(k + "fallos", 0);
        String estado = ERROR;
        long espera = 2 * MIN;
        if (code == 429 || code == 402) {
            estado = SIN_CUOTA;
            espera = Math.min(15 * MIN << Math.min(fallos, 5), 6 * 60 * MIN);
        } else if (code == 401 || code == 403) {
            estado = CLAVE;
            espera = 24 * 60 * MIN;
        } else if (code == 404) {
            espera = 30 * MIN;
            prefs(c).edit().remove(k + "modelo").remove(k + "elegido").apply();
        }
        prefs(c).edit().putString(k + "estado", estado).putInt(k + "fallos", fallos + 1)
                .putLong(k + "hasta", System.currentTimeMillis() + espera).apply();
        android.util.Log.i("Jarvis", "gestor: " + AiProvider.NAMES[cfg.provider] + " -> " + estado);
    }

    /** Cada 15 minutos, mientras la app viva, vuelve a probar las cuentas cuya espera terminó. */
    private static synchronized void vigilar(Context c) {
        if (vigia != null) return;
        Context app = c.getApplicationContext();
        vigia = Executors.newSingleThreadScheduledExecutor();
        vigia.scheduleWithFixedDelay(() -> {
            try {
                revisar(app);
                if (System.currentTimeMillis() - prefs(app).getLong("actualizado", 0) > 24 * 60 * MIN) actualizar(app);
            } catch (Exception e) {
                android.util.Log.w("Jarvis", "gestor", e);
            }
        }, 1, 15, TimeUnit.MINUTES);
    }

    private static void revisar(Context c) {
        for (AiProvider.Config cfg : respaldos(c)) {
            String k = clave(cfg);
            if (!completa(cfg) || OK.equals(prefs(c).getString(k + "estado", OK))
                    || System.currentTimeMillis() < prefs(c).getLong(k + "hasta", 0)) continue;
            try {
                AiProvider.Config prueba = copiar(cfg);
                prueba.model = modelo(c, cfg);
                AiProvider.chat(prueba, new JSONArray().put(new JSONObject().put("role", "user").put("content", "ok")));
                funciono(c, cfg);
            } catch (Exception e) {
                fallo(c, cfg, e);
            }
        }
    }

    private static String elegido(Context c, AiProvider.Config cfg) {
        String mejor = prefs(c).getString(clave(cfg) + "elegido", "");
        return mejor.isEmpty() ? cfg.model : mejor;
    }

    /** Orientación por el nombre: no mide la inteligencia real. */
    private static int puntos(String modelo) {
        String m = modelo.toLowerCase(Locale.ROOT);
        String[] niveles = {"opus|gpt-5|gemini.*pro|405b|671b|grok-4", "sonnet|deepseek|gpt-4|120b|large|qwen.*(235b|max)",
                "70b|flash|qwen|gpt-oss|kimi|glm", "mistral|llama|gemma"};
        for (int i = 0; i < niveles.length; i++) {
            if (Pattern.compile(niveles[i]).matcher(m).find()) {
                return Pattern.compile("mini|nano|lite|small|instant|[^0-9][1-9]b").matcher(m).find() ? 1 : 10 - i * 2;
            }
        }
        return 0;
    }

    /** Pide la lista de modelos de cada cuenta, los prueba con una herramienta y guarda el mejor. */
    static String actualizar(Context c) {
        // Candado propio: no debe frenar el chat mientras prueba modelos.
        synchronized (PRUEBAS) {
        StringBuilder informe = new StringBuilder();
        List<AiProvider.Config> todas = respaldos(c);
        todas.add(0, AiProvider.load(c, "jarvis_"));
        List<String> vistos = new ArrayList<>();
        for (AiProvider.Config cfg : todas) {
            String k = clave(cfg);
            if (!completa(cfg) || vistos.contains(k)) continue;
            vistos.add(k);
            informe.append(AiProvider.NAMES[cfg.provider]).append(": ");
            if (cfg.provider == AiProvider.CLOUDFLARE) {
                informe.append("mantengo su modelo.\n");
                continue;
            }
            try {
                List<String> modelos = new ArrayList<>(AiProvider.models(cfg));
                // En OpenRouter solo los gratuitos.
                if (cfg.provider == 5) modelos.removeIf(id -> !id.endsWith(":free"));
                modelos.sort((a, b) -> puntos(b) - puntos(a));
                String encontrado = "";
                Exception ultimo = null;
                for (int i = 0; i < Math.min(4, modelos.size()) && encontrado.isEmpty(); i++) {
                    try {
                        if (usaHerramientas(cfg, modelos.get(i))) encontrado = modelos.get(i);
                    } catch (Exception e) {
                        ultimo = e;
                        String m = String.valueOf(e.getMessage());
                        if (m.contains("(429)") || m.contains("(401)") || m.contains("(402)") || m.contains("(403)")) break;
                    }
                }
                if (!encontrado.isEmpty()) {
                    prefs(c).edit().putString(k + "elegido", encontrado).apply();
                    funciono(c, cfg);
                    informe.append(encontrado).append('\n');
                } else {
                    if (ultimo != null) fallo(c, cfg, ultimo);
                    informe.append("ningún modelo pasó la prueba")
                            .append(ultimo == null ? "" : " (" + ultimo.getMessage() + ")").append('\n');
                }
            } catch (Exception e) {
                fallo(c, cfg, e);
                informe.append(e.getMessage()).append('\n');
            }
        }
        prefs(c).edit().putLong("actualizado", System.currentTimeMillis()).apply();
        return informe.length() == 0 ? "No hay cuentas configuradas." : informe.toString();
        }
    }

    private static boolean usaHerramientas(AiProvider.Config cfg, String modelo) throws Exception {
        JSONObject funcion = new JSONObject().put("name", "hora").put("description", "Devuelve la hora actual")
                .put("parameters", new JSONObject().put("type", "object").put("properties", new JSONObject()));
        JSONObject body = new JSONObject().put("model", modelo)
                .put("messages", new JSONArray().put(new JSONObject().put("role", "user")
                        .put("content", "Usa la herramienta hora.")))
                .put("tools", new JSONArray().put(new JSONObject().put("type", "function").put("function", funcion)));
        String all = AiProvider.http(AiProvider.base(cfg.provider, cfg.account, cfg.base) + "/chat/completions",
                cfg.token, body);
        JSONArray calls = new JSONObject(all).getJSONArray("choices").getJSONObject(0)
                .getJSONObject("message").optJSONArray("tool_calls");
        return calls != null && calls.length() > 0;
    }

    /** Estado de cada cuenta, sin mostrar claves. */
    static String estado(Context c) {
        StringBuilder out = new StringBuilder();
        List<AiProvider.Config> todas = respaldos(c);
        todas.add(0, AiProvider.load(c, "jarvis_"));
        for (AiProvider.Config cfg : todas) {
            if (!completa(cfg)) continue;
            long falta = (prefs(c).getLong(clave(cfg) + "hasta", 0) - System.currentTimeMillis()) / MIN;
            out.append(AiProvider.NAMES[cfg.provider]).append(" · ").append(elegido(c, cfg)).append(" · ")
                    .append(prefs(c).getString(clave(cfg) + "estado", "sin probar"))
                    .append(falta > 0 ? " (reintento en " + falta + " min)" : "").append('\n');
        }
        return out.length() == 0 ? "No hay cuentas configuradas." : out.toString();
    }

    private static List<AiProvider.Config> respaldos(Context c) {
        List<AiProvider.Config> list = new ArrayList<>();
        JSONArray profiles = Failover.loadProfiles(c);
        for (int i = 0; i < profiles.length(); i++) {
            JSONObject o = profiles.optJSONObject(i);
            if (o == null || !o.optBoolean("enabled", true)) continue;
            AiProvider.Config cfg = new AiProvider.Config();
            cfg.provider = o.optInt("provider", AiProvider.CUSTOM);
            if (cfg.provider < 0 || cfg.provider > AiProvider.CUSTOM) continue;
            cfg.base = o.optString("base", "");
            cfg.token = o.optString("token", "");
            cfg.model = o.optString("model", "");
            cfg.account = o.optString("account", "");
            list.add(cfg);
        }
        return list;
    }

    private static boolean completa(AiProvider.Config cfg) {
        if (cfg.provider == AiProvider.CUSTOM) return !cfg.base.isEmpty();
        if (cfg.provider == AiProvider.CLOUDFLARE && cfg.account.isEmpty()) return false;
        return !cfg.token.isEmpty();
    }

    private static AiProvider.Config copiar(AiProvider.Config a) {
        AiProvider.Config b = new AiProvider.Config();
        b.provider = a.provider;
        b.token = a.token;
        b.base = a.base;
        b.model = a.model;
        b.account = a.account;
        return b;
    }

    /** No guarda el token: solo su huella, para distinguir cuentas del mismo proveedor. */
    private static String clave(AiProvider.Config cfg) {
        return cfg.provider + "|" + cfg.base + "|" + cfg.model + "|" + cfg.account + "|" + cfg.token.hashCode() + "|";
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("jarvis_gestor", Context.MODE_PRIVATE);
    }
}
