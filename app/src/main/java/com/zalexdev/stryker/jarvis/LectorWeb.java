package com.zalexdev.stryker.jarvis;

import android.app.Activity;
import android.webkit.WebView;

import org.json.JSONObject;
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

    // Nunca toca pagos, compras ni borrados: mira el texto, el enlace y la dirección de la página.
    private static final String PROHIBIDO = "pay|pago|pagar|buy|comprar|purchase|checkout|billing|factur|"
            + "upgrade|subscri|suscri|credit|tarjeta|delete|remove|revoke|destroy|borrar|eliminar|revocar|"
            + "deactivate|desactivar|close account|cerrar cuenta";

    private static final String JS_TOCAR = "(function(q){var n=function(s){return (s||'').trim().replace(/\\s+/g,' ').toLowerCase()};"
            + "var m=/" + PROHIBIDO + "/i;if(m.test(location.pathname))return 'Bloqueado: página de pagos o borrado.';"
            + "var t=function(e){return n(e.innerText||e.getAttribute('aria-label')||e.placeholder||e.value)};"
            + "var a=[].filter.call(document.querySelectorAll('button,a,[role=button],[role=menuitem],input[type=submit],input[type=button],input[type=email],input[type=text],input[type=password]'),"
            + "function(e){return e.getClientRects().length>0&&!e.disabled});"
            + "var c=a.filter(function(e){return t(e)===n(q)});if(!c.length)c=a.filter(function(e){return t(e).indexOf(n(q))>=0});"
            + "if(!c.length)return 'No encontré ese botón.';if(c.length>1)return 'Hay '+c.length+' parecidos; di el texto exacto.';"
            + "var e=c[0];if(m.test([t(e),e.getAttribute('aria-label'),e.title,e.getAttribute('href')].join(' ')))return 'Bloqueado: no toco pagos ni borrados.';"
            + "e.scrollIntoView({block:'center'});if(e.tagName=='INPUT'&&e.type!='submit'&&e.type!='button'){e.focus();return 'Campo seleccionado.'}"
            + "e.click();return 'Toqué: '+t(e).slice(0,80)})";

    static String tocar(Activity activity, WebView web, String texto) {
        if (web == null) return "No hay ninguna página abierta en el panel.";
        if (texto.trim().isEmpty()) return "Falta el texto del botón.";
        return ejecutar(activity, web, JS_TOCAR + "(" + JSONObject.quote(texto) + ")");
    }

    /** Se llama desde el hilo de las herramientas, nunca desde el de la pantalla. */
    static String leer(Activity activity, WebView web) {
        if (web == null) return "No hay ninguna página abierta en el panel.";
        return ejecutar(activity, web, JS);
    }

    private static String ejecutar(Activity activity, WebView web, String js) {
        CountDownLatch listo = new CountDownLatch(1);
        String[] salida = {null};
        activity.runOnUiThread(() -> web.evaluateJavascript(js, r -> {
            salida[0] = r;
            listo.countDown();
        }));
        try {
            if (!listo.await(10, TimeUnit.SECONDS)) return "La página no respondió.";
            Object texto = new JSONTokener(salida[0]).nextValue();
            return texto instanceof String ? ocultar((String) texto) : "La página está vacía.";
        } catch (Exception e) {
            return "No pude usar la página.";
        }
    }
}
