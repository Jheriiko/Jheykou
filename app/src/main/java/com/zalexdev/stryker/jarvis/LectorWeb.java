package com.zalexdev.stryker.jarvis;

import android.app.Activity;
import android.webkit.WebView;

import org.json.JSONTokener;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/** Lee el panel web sin tocar nada y oculta claves y correos antes de dárselo al modelo. */
final class LectorWeb {

    // No lee el contenido de los campos: solo su tipo y texto de ayuda.
    private static final String JS = "(function(){var v=function(e){return e.getClientRects().length>0};"
            + "var b=[].filter.call(document.querySelectorAll('button,a,[role=button],input,select'),v).slice(0,60)"
            + ".map(function(e){var t=e.tagName=='INPUT'||e.tagName=='SELECT'?'campo '+(e.type||'')+' '+(e.placeholder||'')"
            + ":(e.innerText||e.getAttribute('aria-label')||'');return t.trim().replace(/\\s+/g,' ').slice(0,80)})"
            + ".filter(Boolean);return 'Página: '+location.host+location.pathname+'\\nBotones y campos:\\n- '"
            + "+b.join('\\n- ')+'\\nTexto:\\n'+(document.body?document.body.innerText:'').slice(0,2500)})()";

    private static final Pattern CLAVE = Pattern.compile(
            "(?:gsk_|sk-|nvapi-|csk-|xai-|hf_|AIza|AQ\\.)[A-Za-z0-9_\\-.*…]+"
                    + "|\\b(?=[A-Za-z0-9_\\-]*\\d)(?=[A-Za-z0-9_\\-]*[A-Za-z])[A-Za-z0-9_\\-]{24,}");
    private static final Pattern CORREO = Pattern.compile("[\\w.+-]+@[\\w-]+\\.[\\w.-]+");

    private LectorWeb() {
    }

    static String ocultar(String texto) {
        return CORREO.matcher(CLAVE.matcher(texto).replaceAll("[CLAVE OCULTA]")).replaceAll("[CORREO]");
    }

    /** Se llama desde el hilo de las herramientas, nunca desde el de la pantalla. */
    static String leer(Activity activity, WebView web) {
        if (web == null) return "No hay ninguna página abierta en el panel.";
        CountDownLatch listo = new CountDownLatch(1);
        String[] salida = {null};
        activity.runOnUiThread(() -> web.evaluateJavascript(JS, r -> {
            salida[0] = r;
            listo.countDown();
        }));
        try {
            if (!listo.await(10, TimeUnit.SECONDS)) return "La página no respondió.";
            Object texto = new JSONTokener(salida[0]).nextValue();
            return texto instanceof String ? ocultar((String) texto) : "La página está vacía.";
        } catch (Exception e) {
            return "No pude leer la página.";
        }
    }
}
