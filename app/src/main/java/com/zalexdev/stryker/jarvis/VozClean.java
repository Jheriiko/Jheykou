package com.zalexdev.stryker.jarvis;

/** Helper class to clean TTS text from technical symbols. */
final class VozClean {
    static String cleanText(String in) {
        if (in == null) return "";
        // Eliminar bloques de código delimitados por triple backticks.
        String out = in.replaceAll("(?s)```.*?```", "");
        // Eliminar backticks simples.
        out = out.replaceAll("`", "");
        // Reemplazar separadores de rutas por espacio.
        out = out.replaceAll("[\\/\\\\]", " ");
        // Eliminar símbolos no alfanuméricos que no sean puntuación básica.
        out = out.replaceAll("[^\\p{L}\\p{N}\\s,.!?]", "");
        return out.trim();
    }
}
