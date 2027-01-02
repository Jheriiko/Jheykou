package com.zalexdev.stryker.jarvis;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import org.json.JSONArray;
import org.json.JSONObject;

public class CloudflareRotator {
    public static final String RUTA_CUENTAS = "/sdcard/Stryker/cuentas_cf.txt";
    public static final String RUTA_ESTADO = "/sdcard/Stryker/estado_cf.txt";
    private static long ultimaModificacion = -1;
    private static LocalDate fechaActual = LocalDate.now();
    private static int indiceActual = 0;
    private static final List<Cuenta> cuentas = new ArrayList<>();

    public static class Cuenta {
        public final String nombre;
        public final String accountId;
        public final String apiToken;
        public LocalDate agotadaEl = null;
        public String ultimoTest = "Sin probar";

        public Cuenta(String nombre, String accountId, String apiToken) {
            this.nombre = nombre;
            this.accountId = accountId;
            this.apiToken = apiToken;
        }
    }

    private static synchronized void recargarSiCambio() {
        LocalDate hoy = LocalDate.now();
        if (!hoy.equals(fechaActual)) {
            fechaActual = hoy;
            for (Cuenta c : cuentas) c.agotadaEl = null;
            indiceActual = 0;
        }

        File f = new File(RUTA_CUENTAS);
        if (!f.exists()) return;

        long mod = f.lastModified();
        if (mod == ultimaModificacion && !cuentas.isEmpty()) return;

        ultimaModificacion = mod;
        List<Cuenta> nuevas = new ArrayList<>();
        try (BufferedReader br = new BufferedReader(new FileReader(f))) {
            String line;
            int n = 1;
            while ((line = br.readLine()) != null) {
                line = line.trim();
                if (line.isEmpty() || line.startsWith("#")) continue;
                String[] parts = line.split(",");
                if (parts.length == 2) {
                    nuevas.add(new Cuenta("CF-" + n++, parts[0].trim(), parts[1].trim()));
                } else if (parts.length >= 3) {
                    nuevas.add(new Cuenta(parts[0].trim(), parts[1].trim(), parts[2].trim()));
                }
            }
        } catch (IOException ignored) {
        }

        cuentas.clear();
        cuentas.addAll(nuevas);
        if (indiceActual >= cuentas.size()) indiceActual = 0;
    }

    private static void guardarArchivo() throws IOException {
        File f = new File(RUTA_CUENTAS);
        File parent = f.getParentFile();
        if (parent != null && !parent.exists()) parent.mkdirs();
        try (BufferedWriter bw = new BufferedWriter(new FileWriter(f, false))) {
            for (int i = 0; i < cuentas.size(); i++) {
                Cuenta c = cuentas.get(i);
                bw.write(c.nombre.trim() + "," + c.accountId.trim() + "," + c.apiToken.trim());
                if (i < cuentas.size() - 1) bw.newLine();
            }
        }
        ultimaModificacion = f.lastModified();
        guardarEstado();
    }

    private static boolean esLimiteCuota(String msg) {
        if (msg == null) return false;
        String m = msg.toLowerCase();
        return m.contains("429") || m.contains("rate limit") || m.contains("quota")
                || m.contains("neurons") || m.contains("limit exceeded") || m.contains("exhausted");
    }

    private static void guardarEstado() {
        try (BufferedWriter bw = new BufferedWriter(new FileWriter(RUTA_ESTADO, false))) {
            bw.write(estado());
        } catch (IOException ignored) {
        }
    }

    public static synchronized List<Cuenta> listar() {
        recargarSiCambio();
        return new ArrayList<>(cuentas);
    }

    public static synchronized int getIndiceActual() {
        recargarSiCambio();
        return indiceActual;
    }

    public static String probarCuenta(Cuenta c, String modelo) {
        if (c == null) return "ERROR: cuenta nula";
        String acc = c.accountId == null ? "" : c.accountId.trim();
        String tok = c.apiToken == null ? "" : c.apiToken.trim();
        if (acc.isEmpty() || acc.contains("PEGA_AQUI")) {
            c.ultimoTest = "FALTA ACCOUNT ID";
            return c.ultimoTest;
        }
        if (tok.isEmpty() || tok.contains("PEGA_AQUI")) {
            c.ultimoTest = "FALTA TOKEN";
            return c.ultimoTest;
        }

        String modelUse = (modelo == null || modelo.trim().isEmpty())
                ? "@cf/meta/llama-3.1-8b-instruct" : modelo.trim();
        long t0 = System.currentTimeMillis();
        try {
            JSONObject body = new JSONObject();
            body.put("model", modelUse);
            JSONArray msgs = new JSONArray();
            msgs.put(new JSONObject().put("role", "user").put("content", "ok"));
            body.put("messages", msgs);
            body.put("max_tokens", 5);
            String url = AiProvider.base(AiProvider.CLOUDFLARE, acc, "") + "/chat/completions";
            AiProvider.http(url, tok, body);
            long ms = System.currentTimeMillis() - t0;
            c.agotadaEl = null;
            c.ultimoTest = "DISPONIBLE (" + ms + " ms)";
            return c.ultimoTest;
        } catch (Exception e) {
            String msg = e.getMessage() == null ? "error desconocido" : e.getMessage();
            if (esLimiteCuota(msg)) {
                c.agotadaEl = LocalDate.now();
                c.ultimoTest = "SIN CUOTA (429)";
            } else if (msg.contains("401") || msg.contains("403")) {
                c.ultimoTest = "CLAVE INVALIDA";
            } else {
                String corto = msg.length() > 38 ? msg.substring(0, 38) + "..." : msg;
                c.ultimoTest = "ERROR: " + corto;
            }
            return c.ultimoTest;
        }
    }

    public static String enviar(AiProvider.Config cfg, JSONObject body) throws Exception {
        recargarSiCambio();
        if (cuentas.isEmpty()) {
            String url = AiProvider.base(cfg.provider, cfg.account, cfg.base) + "/chat/completions";
            return AiProvider.http(url, cfg.token, body);
        }

        LocalDate hoy = LocalDate.now();
        Exception ultimoError = null;
        int total = cuentas.size();

        for (int i = 0; i < total; i++) {
            int idx = (indiceActual + i) % total;
            Cuenta c = cuentas.get(idx);
            if (hoy.equals(c.agotadaEl)) continue;

            try {
                String url = AiProvider.base(AiProvider.CLOUDFLARE, c.accountId, cfg.base) + "/chat/completions";
                String resp = AiProvider.http(url, c.apiToken, body);
                indiceActual = idx;
                guardarEstado();
                return resp;
            } catch (Exception e) {
                ultimoError = e;
                if (esLimiteCuota(e.getMessage())) {
                    c.agotadaEl = hoy;
                    guardarEstado();
                    continue;
                }
                throw e;
            }
        }

        if (ultimoError != null) throw ultimoError;
        throw new IOException("Todas las cuentas de Cloudflare en " + RUTA_CUENTAS + " agotaron su cuota diaria.");
    }

    public static synchronized String estado() {
        recargarSiCambio();
        if (cuentas.isEmpty()) {
            return "No hay cuentas cargadas en " + RUTA_CUENTAS;
        }
        LocalDate hoy = LocalDate.now();
        StringBuilder sb = new StringBuilder();
        sb.append("Cuentas Cloudflare (").append(cuentas.size()).append("):\n");
        for (int i = 0; i < cuentas.size(); i++) {
            Cuenta c = cuentas.get(i);
            String st = hoy.equals(c.agotadaEl) ? "AGOTADA" : (i == indiceActual ? "ACTIVA" : "DISPONIBLE");
            sb.append(i + 1).append(". ").append(c.nombre)
              .append(" [").append(st).append("] - ").append(c.ultimoTest).append("\n")
              .append("   Account ID: ").append(c.accountId).append("\n")
              .append("   Token: ").append(c.apiToken).append("\n");
        }
        return sb.toString().trim();
    }

    public static synchronized String agregar(String nombre, String accountId, String apiToken) {
        try {
            recargarSiCambio();
            String n = nombre.trim().isEmpty() ? ("CF-" + (cuentas.size() + 1)) : nombre.trim();
            cuentas.add(new Cuenta(n, accountId.trim(), apiToken.trim()));
            guardarArchivo();
            return "Cuenta agregada: " + n + " (total: " + cuentas.size() + ")";
        } catch (IOException e) {
            return "Error al guardar cuenta: " + e.getMessage();
        }
    }

    public static synchronized String editar(int idx, String nombre, String accountId, String apiToken) {
        try {
            recargarSiCambio();
            if (idx < 0 || idx >= cuentas.size()) return "Indice invalido";
            String n = nombre.trim().isEmpty() ? cuentas.get(idx).nombre : nombre.trim();
            cuentas.set(idx, new Cuenta(n, accountId.trim(), apiToken.trim()));
            guardarArchivo();
            return "Cuenta actualizada: " + n;
        } catch (IOException e) {
            return "Error al editar cuenta: " + e.getMessage();
        }
    }

    public static synchronized String eliminar(int idx) {
        try {
            recargarSiCambio();
            if (idx < 0 || idx >= cuentas.size()) return "Indice invalido";
            String n = cuentas.get(idx).nombre;
            cuentas.remove(idx);
            if (indiceActual >= cuentas.size()) indiceActual = 0;
            guardarArchivo();
            return "Cuenta eliminada: " + n;
        } catch (IOException e) {
            return "Error al eliminar cuenta: " + e.getMessage();
        }
    }

    public static synchronized String forzarCuenta(String nombre) {
        recargarSiCambio();
        for (int i = 0; i < cuentas.size(); i++) {
            if (cuentas.get(i).nombre.equalsIgnoreCase(nombre.trim())) {
                indiceActual = i;
                cuentas.get(i).agotadaEl = null;
                guardarEstado();
                return "Cuenta activa cambiada a: " + cuentas.get(i).nombre;
            }
        }
        return "No se encontró la cuenta: " + nombre;
    }

    public static synchronized String resetear() {
        recargarSiCambio();
        for (Cuenta c : cuentas) {
            c.agotadaEl = null;
            c.ultimoTest = "Sin probar";
        }
        indiceActual = 0;
        guardarEstado();
        return "Rotación reiniciada. Todas las cuentas (" + cuentas.size() + ") quedaron disponibles.";
    }

    public static String[] autodetectarYGuardarPorToken(String apiToken, String nombreOpcional) {
        String tok = apiToken == null ? "" : apiToken.trim();
        if (tok.isEmpty() || tok.length() < 20) {
            return new String[]{"ERROR", "Token demasiado corto o vacio"};
        }
        try {
            java.net.URL url = new java.net.URL("https://api.cloudflare.com/client/v4/accounts");
            java.net.HttpURLConnection conn = (java.net.HttpURLConnection) url.openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(10000);
            conn.setRequestProperty("Authorization", "Bearer " + tok);
            conn.setRequestProperty("Content-Type", "application/json");
            int code = conn.getResponseCode();
            java.io.InputStream is = (code >= 200 && code < 300) ? conn.getInputStream() : conn.getErrorStream();
            java.io.BufferedReader br = new java.io.BufferedReader(new java.io.InputStreamReader(is));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) sb.append(line);
            br.close();
            if (code < 200 || code >= 300) {
                return new String[]{"ERROR", "Token invalido o sin permisos (HTTP " + code + ")"};
            }
            JSONObject json = new JSONObject(sb.toString());
            if (!json.optBoolean("success", false)) {
                return new String[]{"ERROR", "Cloudflare rechazo el token"};
            }
            JSONArray result = json.optJSONArray("result");
            if (result == null || result.length() == 0) {
                return new String[]{"ERROR", "El token no tiene cuentas asociadas"};
            }
            JSONObject acc = result.getJSONObject(0);
            String accId = acc.optString("id", "").trim();
            String accName = acc.optString("name", "").trim();
            if (accId.isEmpty()) {
                return new String[]{"ERROR", "No se pudo leer el Account ID"};
            }
            String nombreFinal = (nombreOpcional != null && !nombreOpcional.trim().isEmpty())
                    ? nombreOpcional.trim()
                    : (accName.isEmpty() ? ("CF-" + (cuentas.size() + 1)) : accName);
            String msg = agregar(nombreFinal, accId, tok);
            return new String[]{"OK", msg, nombreFinal, accId};
        } catch (Exception e) {
            return new String[]{"ERROR", "Error de red: " + (e.getMessage() == null ? "sin detalle" : e.getMessage())};
        }
    }
}
