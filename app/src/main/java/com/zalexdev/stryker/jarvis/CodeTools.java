package com.zalexdev.stryker.jarvis;

import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;

/** Herramientas de código. Se ejecutan en Linux a través de run_command. */
final class CodeTools {

    static final String RULES = "\n\nAl programar o depurar: 1) busca y lee el código con search_code y read_lines; "
            + "2) reproduce el error antes de cambiar nada; 3) cambia lo mínimo con edit_code; "
            + "4) ejecuta la prueba o compilación. No digas que está resuelto sin mostrar la salida que lo demuestra. "
            + "Si no puedes probarlo, dilo.";

    private static final String SCRIPT = String.join("\n",
            "import sys, base64, subprocess",
            "op, *a = [base64.b64decode(x).decode() for x in sys.argv[1:]]",
            "if op == 'search_code':",
            "    r = subprocess.run(['grep', '-rnI', '--exclude-dir=.git', '--exclude-dir=build', '-e', a[0], '--', a[1]], capture_output=True, text=True, errors='replace')",
            "    lines = r.stdout.splitlines()",
            "    print('\\n'.join(l[:200] for l in lines[:80]) or r.stderr or 'Sin coincidencias.')",
            "    if len(lines) > 80: print('Hay %d coincidencias; afina la búsqueda.' % len(lines))",
            "elif op == 'read_lines':",
            "    lines = open(a[0], errors='replace').read().splitlines()",
            "    first = max(int(a[1] or 1), 1)",
            "    last = min(int(a[2] or first + 149), len(lines))",
            "    for n in range(first, last + 1): print(n, lines[n - 1])",
            "    print('Total: %d líneas' % len(lines))",
            "else:",
            "    s = open(a[0], encoding='utf-8', newline='').read()",
            "    n = s.count(a[1]) if a[1] else 0",
            "    if n != 1: sys.exit('Sin cambios: el texto aparece %d veces y debe aparecer una.' % n)",
            "    open(a[0], 'w', encoding='utf-8', newline='').write(s.replace(a[1], a[2]))",
            "    print('Editado.')");

    static JSONArray addTo(JSONArray tools) throws JSONException {
        return tools
                .put(tool("search_code", "Busca un patrón en los archivos de una carpeta", "patron", "ruta"))
                .put(tool("read_lines", "Lee un archivo por rango de líneas", "ruta", "desde", "hasta"))
                .put(tool("edit_code", "Reemplaza un fragmento exacto que aparezca una sola vez", "ruta", "viejo", "nuevo"));
    }

    /** null si la herramienta no es de código. */
    static String run(Agent.Host host, String name, JSONObject a) throws JSONException {
        String[] args;
        switch (name) {
            case "search_code": args = new String[]{a.getString("patron"), a.getString("ruta")}; break;
            case "read_lines": args = new String[]{a.getString("ruta"), a.optString("desde"), a.optString("hasta")}; break;
            case "edit_code": args = new String[]{a.getString("ruta"), a.getString("viejo"), a.getString("nuevo")}; break;
            default: return null;
        }
        StringBuilder cmd = new StringBuilder("echo ").append(encode(SCRIPT))
                .append(" | base64 -d | python3 - ").append(encode(name));
        for (String arg : args) cmd.append(" '").append(encode(arg)).append('\'');
        return host.runTool("run_command", new JSONObject().put("command", cmd.toString()));
    }

    private static String encode(String s) {
        return Base64.encodeToString(s.getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP);
    }

    private static JSONObject tool(String name, String description, String... params) throws JSONException {
        JSONObject properties = new JSONObject();
        JSONArray required = new JSONArray();
        for (String p : params) {
            properties.put(p, new JSONObject().put("type", "string"));
            required.put(p);
        }
        return new JSONObject().put("type", "function").put("function", new JSONObject()
                .put("name", name).put("description", description)
                .put("parameters", new JSONObject().put("type", "object")
                        .put("properties", properties).put("required", required)));
    }
}
