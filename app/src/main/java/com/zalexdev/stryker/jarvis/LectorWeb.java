package com.zalexdev.stryker.jarvis;

import android.app.Activity;
import android.webkit.WebView;

import org.json.JSONArray;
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

    // Un paso por llamada: devuelve "K:clave", "F:motivo" o "" para seguir esperando. Crea una sola vez.
    private static final String JS_CLAVE = "(function(){if(location.host!='console.groq.com')return 'F:Abre console.groq.com/keys e inicia sesión.';"
            + "var s=document.body.innerText+' '+[].map.call(document.querySelectorAll('input,textarea'),function(e){return e.value}).join(' ');"
            + "var k=s.match(/gsk_[A-Za-z0-9]{30,}/);if(k)return 'K:'+k[0];"
            + "var b=function(r,x){return [].filter.call(r.querySelectorAll('button'),function(e){return e.getClientRects().length>0&&!e.disabled&&x.test(e.innerText.trim())})[0]};"
            + "var d=document.querySelector('[role=dialog]');"
            + "if(!d){var a=b(document,/^create api key$/i);if(a&&!window.jvAbrio){window.jvAbrio=1;a.click()}return ''}"
            + "var i=d.querySelector('input:not([type=hidden])');"
            + "if(i&&!i.value){Object.getOwnPropertyDescriptor(HTMLInputElement.prototype,'value').set.call(i,'Jarvis');"
            + "i.dispatchEvent(new Event('input',{bubbles:true}));return ''}"
            + "var c=b(d,/^(submit|create|create api key)$/i);if(c&&!window.jvEnvio){window.jvEnvio=1;c.click()}return ''})()";

    /** Crea la clave de Groq y la guarda como cuenta de respaldo. La clave nunca sale de aquí. */
    static String crearClave(Activity activity, WebView web) {
        if (web == null) return "No hay ninguna página abierta en el panel.";
        JSONArray cuentas = Failover.loadProfiles(activity);
        for (int i = 0; i < cuentas.length(); i++) {
            JSONObject o = cuentas.optJSONObject(i);
            if (o != null && o.optInt("provider") == 4 && o.optBoolean("enabled", true) && !o.optString("token").isEmpty()) {
                return "Ya hay una clave de Groq guardada. No creé otra.";
            }
        }
        try {
            for (int intento = 0; intento < 30; intento++) {
                String r = ejecutarSinOcultar(activity, web, JS_CLAVE);
                if (r.startsWith("F:")) return r.substring(2);
                if (r.startsWith("K:")) {
                    cuentas.put(new JSONObject().put("provider", 4).put("token", r.substring(2))
                            .put("base", "").put("model", "").put("account", "").put("enabled", true));
                    Failover.saveProfiles(activity, cuentas);
                    return "Clave de Groq creada y guardada.\n" + Gestor.actualizar(activity);
                }
                Thread.sleep(2000);
            }
        } catch (Exception e) {
            return "No pude crear la clave.";
        }
        return "No apareció la clave. Completa la verificación o pulsa Submit en la página y repite la orden.";
    }

    /** Se llama desde el hilo de las herramientas, nunca desde el de la pantalla. */
    static String leer(Activity activity, WebView web) {
        if (web == null) return "No hay ninguna página abierta en el panel.";
        return ejecutar(activity, web, JS);
    }

    private static String ejecutar(Activity activity, WebView web, String js) {
        return ocultar(ejecutarSinOcultar(activity, web, js));
    }

    private static String ejecutarSinOcultar(Activity activity, WebView web, String js) {
        CountDownLatch listo = new CountDownLatch(1);
        String[] salida = {null};
        activity.runOnUiThread(() -> web.evaluateJavascript(js, r -> {
            salida[0] = r;
            listo.countDown();
        }));
        try {
            if (!listo.await(10, TimeUnit.SECONDS)) return "La página no respondió.";
            Object texto = new JSONTokener(salida[0]).nextValue();
            return texto instanceof String ? (String) texto : "La página está vacía.";
        } catch (Exception e) {
            return "No pude usar la página.";
        }
    }
}
