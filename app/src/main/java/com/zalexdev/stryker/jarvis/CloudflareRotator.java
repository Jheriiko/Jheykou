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

        if (!nuevas.isEmpty()) {
            cuentas.clear();
            cuentas.addAll(nuevas);
            if (indiceActual >= cuentas.size()) indiceActual = 0;
        }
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
              .append(" [").append(st).append("]\n")
              .append("   Account ID: ").append(c.accountId).append("\n")
              .append("   Token: ").append(c.apiToken).append("\n");
        }
        return sb.toString().trim();
    }

    public static synchronized String agregar(String nombre, String accountId, String apiToken) {
        try {
            File f = new File(RUTA_CUENTAS);
            File parent = f.getParentFile();
            if (parent != null && !parent.exists()) parent.mkdirs();
            try (BufferedWriter bw = new BufferedWriter(new FileWriter(f, true))) {
                bw.newLine();
                bw.write(nombre.trim() + "," + accountId.trim() + "," + apiToken.trim());
            }
            ultimaModificacion = -1;
            recargarSiCambio();
            guardarEstado();
            return "Cuenta agregada: " + nombre.trim() + " (total: " + cuentas.size() + ")";
        } catch (IOException e) {
            return "Error al guardar cuenta: " + e.getMessage();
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
        for (Cuenta c : cuentas) c.agotadaEl = null;
        indiceActual = 0;
        guardarEstado();
        return "Rotación reiniciada. Todas las cuentas (" + cuentas.size() + ") quedaron disponibles.";
    }
}
