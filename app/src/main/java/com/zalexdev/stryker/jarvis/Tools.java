package com.zalexdev.stryker.jarvis;

import android.util.Log;

import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.admin.DevicePolicyManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ResolveInfo;
import android.database.Cursor;
import android.hardware.camera2.CameraManager;
import android.location.Location;
import android.location.LocationManager;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Vibrator;
import android.provider.ContactsContract;
import android.telephony.SmsManager;

import com.zalexdev.stryker.MainActivity;
import com.zalexdev.stryker.R;
import com.zalexdev.stryker.engine.GuestEngine;
import com.zalexdev.stryker.engine.RootlessService;
import com.zalexdev.stryker.utils.Core;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Lista fija de herramientas. Las delicadas piden aprobación antes de ejecutarse. */
final class Tools {

    interface Ui {
        boolean approve(String question);
        void leaveScreen();
        boolean cancelled();
        default void progress(String line) {}
    }

    private static final String SCREENS = "wifi,lan,hs,arsenal,nuclei,geomac,metasploit,nmap,hid,"
            + "wordlists,macchanger,wpair,vnc,usb_arsenal,manager,logs";
    private static final String DENIED = "El usuario no lo aprobó.";

    private final Activity activity;
    private final Ui ui;

    Tools(Activity activity, Ui ui) {
        this.activity = activity;
        this.ui = ui;
    }

    private static JSONObject tool(String name, String description, String... params) throws Exception {
        JSONObject props = new JSONObject();
        JSONArray required = new JSONArray();
        for (String p : params) {
            props.put(p, new JSONObject().put("type", "string"));
            required.put(p);
        }
        return new JSONObject().put("type", "function").put("function", new JSONObject()
                .put("name", name).put("description", description)
                .put("parameters", new JSONObject().put("type", "object")
                        .put("properties", props).put("required", required)));
    }

    static JSONArray schema() throws Exception {
        return new JSONArray()
                .put(tool("open_app", "Abre una aplicación instalada por su nombre", "name"))
                .put(tool("open_screen", "Abre una pantalla de herramienta de la app. screen: " + SCREENS, "screen"))
                .put(tool("device_status", "Hora, batería y modelo del teléfono"))
                .put(tool("vm", "Máquina virtual Linux. action: status, start o stop", "action"))
                .put(tool("run_command", "Ejecuta un comando en la máquina virtual Linux. explicacion: frase corta en español de lo que vas a hacer", "command", "explicacion"))
                .put(tool("set_color", "Cambia un color de la pantalla principal. target: fondo, tarjeta, boton o texto. color: #RRGGBB", "target", "color"))
                .put(tool("torch", "Linterna. state: on u off", "state"))
                .put(tool("vibrate", "Hace vibrar el teléfono"))
                .put(tool("notify", "Muestra una notificación", "text"))
                .put(tool("copy_text", "Copia texto al portapapeles", "text"))
                .put(tool("read_clipboard", "Lee el portapapeles"))
                .put(tool("location", "Última ubicación conocida"))
                .put(tool("find_contact", "Busca contactos por nombre", "name"))
                .put(tool("call", "Llama a un número", "number"))
                .put(tool("send_sms", "Envía un SMS", "number", "text"))
                .put(tool("read_sms", "Lee los últimos SMS recibidos"))
                .put(tool("read_notifications", "Lee las notificaciones activas"))
                .put(tool("read_screen", "Mapa de la pantalla de la app de atrás, con un ID por elemento. Úsalo antes de tap_id o type_text y de nuevo tras cada cambio"))
                .put(tool("tap_id", "Toca el elemento con ese ID del último read_screen", "id"))
                .put(tool("type_text", "Escribe en el campo editable con ese ID del último read_screen", "id", "text"))
                .put(tool("scroll", "Desplaza la pantalla. direction: up o down", "direction"))
                .put(tool("tap", "Toca en la app de atrás el elemento con ese texto", "text"))
                .put(tool("press", "Botón del sistema. button: back o home", "button"))
                .put(tool("lock_screen", "Bloquea la pantalla"))
                .put(tool("wait_for", "Espera hasta 30 segundos a que aparezca un texto en la app de atrás y devuelve el mapa. Úsalo tras abrir o cambiar de pantalla", "text", "seconds"))
                .put(tool("long_press", "Mantiene pulsado el elemento con ese ID del último read_screen", "id"))
                .put(tool("swipe", "Desliza el dedo. direction: left, right, up o down", "direction"))
                .put(tool("routine", "Rutinas: varias acciones con una frase. accion: guardar, ver o borrar. Deja vacío lo que no uses", "accion", "nombre", "pasos"))
                .put(tool("reminder", "Avisos con notificación. accion: crear, ver o borrar (texto = ID). cuando: HH:mm en 24 horas o +minutos", "accion", "texto", "cuando"))
                .put(tool("remember", "Guarda un dato o preferencia del usuario", "fact"))
                .put(tool("leer_web", "Lee botones y texto de la página abierta con open_web, con las claves ocultas. No uses lynx ni w3m para esto"))
                .put(tool("tocar_web", "Toca un botón o enlace de la página abierta con open_web, por su texto exacto. No paga ni borra. Las contraseñas y captchas las pone el dueño", "texto"))
                .put(tool("crear_clave", "Con console.groq.com/keys abierto y la sesión iniciada, crea la clave de Groq y la guarda en los ajustes. Tú nunca ves la clave"))
                .put(tool("traer_descarga", "Copia un archivo de la carpeta Descargas del teléfono a /host/. Úsala antes de ejecutar un script descargado. nombre: nombre exacto", "nombre"))
                .put(tool("gestor_ia", "Cuentas y modelos de IA. accion: estado (ver cuáles sirven) o actualizar (buscar y probar modelos)", "accion"))
            .put(tool("open_in_panel", "Abre audio, video, imagen, PDF o texto en el panel fijo del chat. Para YouTube usa el enlace youtube.com o youtu.be, nunca googlevideo", "path"))
            .put(tool("my_rules", "Tus instrucciones de sistema (personalidad y reglas). Úsala cuando el usuario pida cambiarlas. accion: ver, reemplazar (buscar = fragmento exacto, texto = nuevo, vacío para quitar), agregar (texto), restaurar. Usa ver antes de reemplazar. Deja vacío lo que no uses", "accion", "buscar", "texto"))
            .put(tool("set_voice", "Consulta o cambia tu voz. motor: edge, android, nativo o comando. voz: voz de Edge, por ejemplo es-CO-GonzaloNeural o es-CO-SalomeNeural. paquete: motor Android instalado. Deja vacio lo que no cambies; todo vacio muestra lo actual", "motor", "voz", "paquete"))
            .put(tool("set_bg_output", "Activa o desactiva mostrar en vivo lo que se ejecuta en segundo plano (run_command). estado: on u off.", "estado"))
            .put(tool("open_auth", "Abre el asistente web con sesion persistente para iniciar sesion, resolver captchas/2FA o sacar tokens/API keys de proveedores IA o cualquier pagina (Facebook, Cloudflare, NVIDIA, etc.). provider: 0=Cloudflare, 1=Gemini, 2=OpenAI, 3=Anthropic, 4=Groq, 5=OpenRouter, 6=DeepSeek, 7=Mistral, 8=NVIDIA, 9=Cerebras, 10=xAI, 11=HuggingFace. Deja url vacio si usas provider.", "url", "provider"))
            .put(tool("cloudflare_accounts", "Gestiona las cuentas de Cloudflare Workers AI (/sdcard/Stryker/cuentas_cf.txt) con claves visibles y categorizacion automatica. action: estado, agregar, forzar, resetear.", "action", "nombre", "account_id", "token"))
        .put(tool("open_web", "Muestra una página web navegable dentro del panel del chat. Úsala para cualquier sitio web", "url"))
            .put(tool("play_youtube", "Busca en YouTube una canción o video y lo reproduce en el panel. Úsala siempre que el usuario pida poner, buscar o reproducir música o videos; no uses run_command para eso. busqueda: artista y título", "busqueda"))
            .put(tool("player_window", "Cambia el reproductor. orden: grande, pequeno, completo (todo el ancho), ancho N (220 a 400), alto N (110 a 500), mover X Y (mover 0 0 es arriba, mover 0 500 es abajo), flotar, anclar (volver al chat), cerrar", "orden"));
    }

    /**
     * Acceso a la memoria persistente de Jarvis.
     * Se almacena como JSON en SharedPreferences bajo la clave "memory".
     */
    static org.json.JSONObject memoryObj(Context c) {
        String json = c.getSharedPreferences("jarvis", Context.MODE_PRIVATE).getString("memory", "{}");
        try {
            return new org.json.JSONObject(json);
        } catch (org.json.JSONException e) {
            return fromText(json);
        }
    }

    /** Convierte la memoria guardada como texto ("- dato") al formato JSON. */
    private static org.json.JSONObject fromText(String text) {
        org.json.JSONObject obj = new org.json.JSONObject();
        int n = 0;
        for (String f : ("\n" + text).split("\n- ")) {
            String fact = f.trim().replaceFirst("^\\d{13}: ", "");
            if (fact.isEmpty()) continue;
            try { obj.put("antiguo" + (n++), fact); } catch (org.json.JSONException ignored) {}
        }
        return obj;
    }

    static void saveMemoryObj(Context c, org.json.JSONObject obj) {
        c.getSharedPreferences("jarvis", Context.MODE_PRIVATE)
                .edit()
                .putString("memory", obj.toString())
                .apply();
    }

    /** Compatibilidad con la UI anterior que mostraba la memoria como texto plano */
    static String memory(Context c) {
        org.json.JSONObject obj = memoryObj(c);
        StringBuilder sb = new StringBuilder();
        java.util.Iterator<String> keys = obj.keys();
        while (keys.hasNext()) {
            String k = keys.next();
            sb.append("- ").append(k).append(": ").append(obj.optString(k, ""));
            if (keys.hasNext()) sb.append("\n");
        }
        return sb.toString();
    }

    /** Oculta números de 4 a 8 cifras (códigos de verificación) antes de enviar texto a la nube. */
    static String hideCodes(String text) {
        // Primero los partidos en dos grupos (123 456, 1234-5678), sin tocar teléfonos de más grupos.
        return text.replaceAll("(?<!\\d)(?<!\\d[ -])\\d{3,4}[ -]\\d{3,4}(?![ -]?\\d)", "****")
                .replaceAll("(?<!\\d)\\d{4,8}(?!\\d)", "****");
    }

    String run(String name, JSONObject a) {
        try {
            switch (name) {
                case "open_app": return openApp(a.getString("name"));
                case "open_screen": return openScreen(a.getString("screen"));
                case "device_status": return status();
                case "vm": return vm(a.getString("action"));
                case "run_command": return command(a.getString("command"));
            case "leer_web":
                if (JarvisActivity.activeInstance == null) return "La interfaz de Jarvis no está abierta.";
                if (!ui.approve("¿Leer la página del panel y enviarla al modelo de IA?")) return DENIED;
                return JarvisActivity.activeInstance.leerPanel();
            case "tocar_web":
                if (JarvisActivity.activeInstance == null) return "La interfaz de Jarvis no está abierta.";
                if (!ui.approve("¿Tocar «" + a.getString("texto") + "» en la página del panel?")) return DENIED;
                return JarvisActivity.activeInstance.tocarPanel(a.getString("texto"));
            case "crear_clave":
                if (JarvisActivity.activeInstance == null) return "La interfaz de Jarvis no está abierta.";
                if (!ui.approve("¿Crear una clave de Groq y guardarla?")) return DENIED;
                return JarvisActivity.activeInstance.crearClavePanel();
            case "traer_descarga": {
                String nombre = new java.io.File(a.getString("nombre").trim()).getName();
                if (!ui.approve("¿Copiar «" + nombre + "» de Descargas a Stryker?")) return DENIED;
                java.io.File origen = new java.io.File(android.os.Environment.getExternalStoragePublicDirectory(
                        android.os.Environment.DIRECTORY_DOWNLOADS), nombre);
                if (!origen.isFile()) return "No encontré " + nombre + " en Descargas.";
                try (java.io.InputStream in = new java.io.FileInputStream(origen);
                     java.io.OutputStream out = new java.io.FileOutputStream(new java.io.File("/sdcard/Stryker", nombre))) {
                    byte[] buf = new byte[8192];
                    for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
                }
                return "Copiado a /host/" + nombre;
            }
            case "gestor_ia": return "actualizar".equals(a.optString("accion")) ? Gestor.actualizar(activity) : Gestor.estado(activity);
            case "set_voice": return Voz.set(activity, a.optString("motor"), a.optString("voz"), a.optString("paquete"));
            case "set_bg_output": { boolean on = "on".equalsIgnoreCase(a.optString("estado", "on").trim()); activity.getSharedPreferences("jarvis", Context.MODE_PRIVATE).edit().putBoolean("bg_output", on).apply(); return on ? "Salida en segundo plano ACTIVADA." : "Salida en segundo plano OCULTA."; }
                case "set_color": return setColor(a.getString("target"), a.getString("color"));
                case "torch": return torch("on".equals(a.getString("state")));
                case "vibrate":
                    ((Vibrator) activity.getSystemService(Context.VIBRATOR_SERVICE)).vibrate(400);
                    return "Hecho.";
                case "notify": post(activity, a.getString("text")); return "Hecho.";
                case "copy_text":
                    if (!ui.approve("¿Copiar al portapapeles?\n\n" + a.getString("text"))) return DENIED;
                    clipboard().setPrimaryClip(ClipData.newPlainText("Jarvis", a.getString("text")));
                    return "Copiado.";
                case "read_clipboard": {
                    if (!share("el portapapeles")) return DENIED;
                    ClipData clip = clipboard().getPrimaryClip();
                    return clip == null || clip.getItemCount() == 0 ? "Vacío."
                            : hideCodes(String.valueOf(clip.getItemAt(0).coerceToText(activity)));
                }
                case "location": return location();
                case "find_contact": return contact(a.getString("name"));
                case "call":
                    if (!ui.approve("¿Llamar a " + a.getString("number") + "?")) return DENIED;
                    activity.startActivity(new Intent(Intent.ACTION_CALL,
                            Uri.fromParts("tel", a.getString("number"), null)));
                    return "Llamando.";
                case "send_sms": return sms(a.getString("number"), a.getString("text"));
                case "read_sms": return readSms();
                case "read_notifications":
                    if (!share("tus notificaciones")) return DENIED;
                    return JarvisNotifications.instance == null
                            ? "Falta activar el acceso a notificaciones en Permisos."
                            : hideCodes(JarvisNotifications.instance.dump());
                case "read_screen":
                    if (JarvisAccessibility.instance == null) return "Falta activar Accesibilidad en Permisos.";
                    if (!share("el texto de la pantalla de atrás")) return DENIED;
                    ui.leaveScreen();
                    return JarvisAccessibility.instance.readScreen();
                case "tap":
                    if (JarvisAccessibility.instance == null) return "Falta activar Accesibilidad en Permisos.";
                    if (!ui.approve("¿Tocar «" + a.getString("text") + "» en la app de atrás?")) return DENIED;
                    // Con una página en el panel se toca ahí, sin mandar Jarvis al fondo
                    if (JarvisActivity.activeInstance != null) {
                        String enPanel = JarvisActivity.activeInstance.tocarPanel(a.getString("text"));
                        if (!enPanel.startsWith("No ")) return enPanel;
                    }
                    ui.leaveScreen();
                    return JarvisAccessibility.instance.tap(a.getString("text"));
                case "tap_id": {
                    if (JarvisAccessibility.instance == null) return "Falta activar Accesibilidad en Permisos.";
                    int id = a.getInt("id");
                    if (!ui.approve("¿Tocar " + JarvisAccessibility.instance.describe(id) + "?")) return DENIED;
                    ui.leaveScreen();
                    return JarvisAccessibility.instance.tap(id);
                }
                case "type_text": {
                    if (JarvisAccessibility.instance == null) return "Falta activar Accesibilidad en Permisos.";
                    int id = a.getInt("id");
                    String text = a.getString("text");
                    String shown = JarvisAccessibility.instance.isPassword(id) ? "••••" : text;
                    if (!ui.approve("¿Escribir «" + shown + "» en " + JarvisAccessibility.instance.describe(id) + "?")) return DENIED;
                    ui.leaveScreen();
                    return JarvisAccessibility.instance.typeText(id, text);
                }
                case "scroll":
                    if (JarvisAccessibility.instance == null) return "Falta activar Accesibilidad en Permisos.";
                    ui.leaveScreen();
                    return JarvisAccessibility.instance.scroll(a.getString("direction"));
                case "press":
                    if (JarvisAccessibility.instance == null) return "Falta activar Accesibilidad en Permisos.";
                    ui.leaveScreen();
                    JarvisAccessibility.instance.press("home".equals(a.getString("button")));
                    return "Hecho.";
                case "lock_screen": return lock();
                case "routine": return Extras.routine(activity, a.getString("accion"), a.optString("nombre"), a.optString("pasos"));
                case "reminder": return Extras.reminder(activity, a.getString("accion"), a.optString("texto"), a.optString("cuando"));
                case "wait_for":
                    if (JarvisAccessibility.instance == null) return "Falta activar Accesibilidad en Permisos.";
                    if (!share("el texto de la pantalla de atrás")) return DENIED;
                    ui.leaveScreen();
                    return JarvisAccessibility.instance.waitFor(a.getString("text"), a.optInt("seconds", 10), ui::cancelled);
                case "long_press": {
                    if (JarvisAccessibility.instance == null) return "Falta activar Accesibilidad en Permisos.";
                    int id = a.getInt("id");
                    if (!ui.approve("¿Mantener pulsado " + JarvisAccessibility.instance.describe(id) + "?")) return DENIED;
                    ui.leaveScreen();
                    return JarvisAccessibility.instance.longPress(id);
                }
                case "swipe":
                    if (JarvisAccessibility.instance == null) return "Falta activar Accesibilidad en Permisos.";
                    if (!ui.approve("¿Deslizar en la app de atrás?")) return DENIED;
                    ui.leaveScreen();
                    return JarvisAccessibility.instance.swipe(a.getString("direction"));
                case "open_in_panel": {
                String p = a.optString("path", "").trim();
                if (p.isEmpty()) return "Falta la ruta del archivo.";
                if (JarvisActivity.activeInstance == null) return "La interfaz de Jarvis no está abierta.";
                JarvisActivity.activeInstance.showInMediaPanel(p);
                return "Abierto en el panel multimedia: " + p;
            }
            case "play_youtube": return playYouTube(a.getString("busqueda"));
            case "player_window": {
                String order = a.getString("orden");
                JarvisActivity player = JarvisActivity.activeInstance;
                if (player == null) return "La interfaz de Jarvis no está abierta.";
                player.runOnUiThread(() -> player.playerWindow(order));
                return "Orden enviada al reproductor. Si no hay nada abierto en el panel, no cambia nada.";
            }
            case "my_rules": return editRules(a.getString("accion"), a.optString("buscar", ""), a.optString("texto", ""));
            case "cloudflare_accounts": {
                String act = a.optString("action", "estado").trim().toLowerCase();
                if (act.equals("agregar")) return CloudflareRotator.agregar(a.optString("nombre", "CF"), a.optString("account_id", ""), a.optString("token", ""));
                if (act.equals("forzar")) return CloudflareRotator.forzarCuenta(a.optString("nombre", ""));
                if (act.equals("resetear")) return CloudflareRotator.resetear();
                return CloudflareRotator.estado();
            }
            case "open_auth": {
                String url = a.optString("url", "").trim();
                int prov = a.optInt("provider", 8);
                android.content.Intent it = new android.content.Intent(activity, ProviderAuthActivity.class);
                if (!url.isEmpty()) {
                    if (!url.startsWith("http://") && !url.startsWith("https://")) url = "https://" + url;
                    it.putExtra("url", url);
                }
                it.putExtra("provider", prov);
                activity.startActivity(it);
                return "Abriendo asistente web con sesion persistente" + (url.isEmpty() ? " (proveedor " + prov + ")" : ": " + url);
            }
            case "open_web": {
                String url = a.getString("url").trim();
                if (!url.startsWith("http://") && !url.startsWith("https://")) url = "https://" + url;
                if (JarvisActivity.activeInstance == null) return "La interfaz de Jarvis no está abierta.";
                JarvisActivity.activeInstance.showWebInPanel(url);
                return "Cargando en el panel (no se ha comprobado que la página haya abierto): " + url;
            }
            case "remember": {
                    String fact = a.getString("fact");
                if (!ui.approve("¿Guardar en la memoria de Jarvis?\n\n" + fact)) return DENIED;
                    org.json.JSONObject obj = memoryObj(activity);
                    obj.put(String.valueOf(System.currentTimeMillis()), fact);
                    saveMemoryObj(activity, obj);
                    return "Guardado.";
                }
                case "recall": {
                    if (a.has("key")) {
                        String key = a.getString("key");
                        org.json.JSONObject obj = memoryObj(activity);
                        return obj.optString(key, "Clave no encontrada.");
                    }
                    org.json.JSONObject full = memoryObj(activity);
                    return full.toString(2);
                }
                default: return "Herramienta desconocida.";
            }
        } catch (SecurityException e) {
            return "Falta un permiso. Actívalo en el botón Permisos.";
        } catch (Exception e) {
            return "Error: " + e.getMessage();
        }

    }


    static String rules(Context c) {
        return c.getSharedPreferences("jarvis", Context.MODE_PRIVATE).getString("rules", JarvisActivity.DEFAULT_RULES);
    }

    private String editRules(String action, String find, String text) {
        String now = rules(activity);
        android.content.SharedPreferences p = activity.getSharedPreferences("jarvis", Context.MODE_PRIVATE);
        String next;
        String question;
        switch (action) {
            case "ver": return now;
            case "restaurar":
                if (!ui.approve("¿Restaurar las reglas originales?")) return DENIED;
                p.edit().remove("rules").apply();
                return "Restauradas. Se aplican desde el siguiente mensaje.";
            case "agregar":
                if (text.trim().isEmpty()) return "Falta el texto.";
                next = now + "\n" + text;
                question = "¿Agregar a las reglas de Jarvis?\n\n" + text;
                break;
            case "reemplazar":
                if (find.isEmpty() || !now.contains(find)) return "No encontré ese fragmento. Usa ver y copia el texto exacto.";
                next = now.replace(find, text);
                question = "¿Cambiar las reglas de Jarvis?\n\nANTES:\n" + find + "\n\nDESPUÉS:\n" + (text.isEmpty() ? "(se quita)" : text);
                break;
            default: return "Acciones: ver, reemplazar, agregar, restaurar.";
        }
        if (!ui.approve(question)) return DENIED;
        p.edit().putString("rules", next).apply();
        return "Guardado. Se aplica desde el siguiente mensaje.";
    }

    private String playYouTube(String query) {
        if (JarvisActivity.activeInstance == null) return "La interfaz de Jarvis no está abierta.";
        GuestEngine guest = new Core(activity).guest();
        if (guest.statusBlocking() != GuestEngine.State.READY) return "La máquina virtual no está iniciada.";
        String safe = "'" + ("ytsearch1:" + query).replace("'", "'\\''") + "'";
        for (String line : guest.exec("yt-dlp --flat-playlist --print url " + safe + " 2>/dev/null")) {
            String url = line.trim();
            if (url.startsWith("https://www.youtube.com/")) {
                JarvisActivity.activeInstance.showInMediaPanel(url);
                return "Abierto en el panel: " + url;
            }
        }
        return "No encontré el video. Revisa la conexión o que yt-dlp esté instalado.";
    }

    private boolean share(String what) {
        return ui.approve("Jarvis quiere leer " + what + " y enviarlo a Cloudflare. ¿Permitir?");
    }

    private ClipboardManager clipboard() {
        return (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
    }

    private String openApp(String name) {
        String wanted = name.toLowerCase(Locale.getDefault());
        Intent main = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> apps = activity.getPackageManager().queryIntentActivities(main, 0);
        ResolveInfo match = null;
        for (ResolveInfo info : apps) {
            String label = info.loadLabel(activity.getPackageManager()).toString().toLowerCase(Locale.getDefault());
            if (label.equals(wanted)) { match = info; break; }
            if (match == null && label.contains(wanted)) match = info;
        }
        if (match == null) return "No encontré esa app.";
        Intent open = activity.getPackageManager().getLaunchIntentForPackage(match.activityInfo.packageName);
        if (open == null) return "Esa app no se puede abrir.";
        activity.startActivity(open);
        return "Abierta.";
    }

    private String openScreen(String screen) {
        if (!("," + SCREENS + ",").contains("," + screen + ",")) return "Pantallas válidas: " + SCREENS;
        activity.startActivity(new Intent(activity, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP
                        | Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra("tool", screen));
        return "Pantalla abierta.";
    }

    private String status() {
        Intent battery = activity.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        int level = battery == null ? -1 : battery.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        return "Fecha: " + new Date() + ". Batería: " + level + "%. Modelo: " + Build.MODEL
                + ". Android " + Build.VERSION.RELEASE;
    }

    private String vm(String action) {
        if ("status".equals(action)) {
            return "Estado: " + new Core(activity).guest().statusBlocking();
        }
        boolean start = "start".equals(action);
        if (!start && !"stop".equals(action)) return "Usa status, start o stop.";
        if (!ui.approve(start ? "¿Iniciar la máquina virtual?" : "¿Detener la máquina virtual?")) return DENIED;
        if (start) {
            RootlessService.start(activity);
            return "Iniciando. Puede tardar.";
        }
        RootlessService.stop(activity);
        new Core(activity).guest().stop();
        return "Detenida.";
    }

    private String command(String command) {
        if (!ui.approve("¿Ejecutar este comando en Linux?\n\n" + command)) return DENIED;
        GuestEngine guest = new Core(activity).guest();
        if (guest.statusBlocking() != GuestEngine.State.READY) return "La máquina virtual no está iniciada.";
        boolean showLive = activity.getSharedPreferences("jarvis", Context.MODE_PRIVATE).getBoolean("bg_output", true);
        StringBuilder sb = new StringBuilder();
        com.zalexdev.stryker.engine.GuestExec.Session sess = null;
        try {
            sess = guest.openStream("{ " + command + "\n} 2>&1; echo \"[código $?]\"");
            java.io.BufferedReader br = new java.io.BufferedReader(new java.io.InputStreamReader(sess.input));
            String line;
            while ((line = br.readLine()) != null) {
                if (ui.cancelled()) { sb.append("\n[Cancelado]"); break; }
                sb.append(line).append("\n");
                if (showLive) ui.progress(line);
            }
        } catch (Exception e) {
            return "Error ejecutando comando: " + e.getMessage();
        } finally {
            if (sess != null) { try { sess.close(); } catch (Exception ignored) {} }
        }
        String out = sb.toString().trim();
        return out.isEmpty() ? "(sin salida)" : out;
    }

    private String setColor(String target, String color) throws Exception {
        if (!target.matches("fondo|tarjeta|boton|texto") || !color.matches("#[0-9a-fA-F]{6}")) {
            return "Valores no válidos.";
        }
        File share = new Core(activity).guest().shareDir();
        if (share == null) share = new File("/sdcard/Stryker");
        File dir = new File(share, "ui");
        dir.mkdirs();
        try (FileOutputStream out = new FileOutputStream(new File(dir, target))) {
            out.write(color.getBytes(StandardCharsets.UTF_8));
        }
        return "Color cambiado. Se ve al volver a la pantalla principal.";
    }

    private String torch(boolean on) throws Exception {
        CameraManager cameras = (CameraManager) activity.getSystemService(Context.CAMERA_SERVICE);
        for (String id : cameras.getCameraIdList()) {
            Boolean flash = cameras.getCameraCharacteristics(id)
                    .get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE);
            if (flash != null && flash) {
                cameras.setTorchMode(id, on);
                return "Hecho.";
            }
        }
        return "Este teléfono no tiene linterna.";
    }

    private String location() {
        if (!share("tu ubicación")) return DENIED;
        LocationManager manager = (LocationManager) activity.getSystemService(Context.LOCATION_SERVICE);
        Location best = null;
        for (String provider : manager.getProviders(true)) {
            Location l = manager.getLastKnownLocation(provider);
            if (l != null && (best == null || l.getTime() > best.getTime())) best = l;
        }
        if (best == null) return "Sin ubicación todavía.";
        String city = "";
        try {
            List<android.location.Address> found = new android.location.Geocoder(activity, new Locale("es", "CO"))
                    .getFromLocation(best.getLatitude(), best.getLongitude(), 1);
            if (found != null && !found.isEmpty()) {
                android.location.Address x = found.get(0);
                city = "Ciudad: " + x.getLocality() + ", " + x.getAdminArea() + ", " + x.getCountryName() + ". ";
            }
        } catch (java.io.IOException e) {
            Log.e("Tools", "Geocoder", e);
        }
        if (city.isEmpty()) city = "Ciudad no disponible: no la adivines. ";
        return city + "Coordenadas: " + best.getLatitude() + ", " + best.getLongitude()
                + " (" + new Date(best.getTime()) + ")";
    }

    private String contact(String name) {
        if (!share("contactos que coincidan con «" + name + "»")) return DENIED;
        StringBuilder out = new StringBuilder();
        try (Cursor c = activity.getContentResolver().query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                new String[]{ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                        ContactsContract.CommonDataKinds.Phone.NUMBER},
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " LIKE ?",
                new String[]{"%" + name + "%"}, null)) {
            for (int i = 0; c != null && i < 10 && c.moveToNext(); i++) {
                out.append(c.getString(0)).append(": ").append(c.getString(1)).append('\n');
            }
        }
        return out.length() == 0 ? "Sin resultados." : out.toString();
    }

    private String sms(String number, String text) {
        if (!ui.approve("¿Enviar SMS a " + number + "?\n\n" + text)) return DENIED;
        SmsManager manager = Build.VERSION.SDK_INT >= 31
                ? activity.getSystemService(SmsManager.class) : SmsManager.getDefault();
        manager.sendMultipartTextMessage(number, null, manager.divideMessage(text), null, null);
        return "Envío solicitado.";
    }

    private String readSms() {
        if (!share("tus últimos SMS")) return DENIED;
        StringBuilder out = new StringBuilder();
        try (Cursor c = activity.getContentResolver().query(Uri.parse("content://sms/inbox"),
                new String[]{"address", "body"}, null, null, "date DESC")) {
            for (int i = 0; c != null && i < 5 && c.moveToNext(); i++) {
                out.append(c.getString(0)).append(": ").append(c.getString(1)).append('\n');
            }
        }
        return out.length() == 0 ? "No hay SMS." : hideCodes(out.toString());
    }

    private String lock() {
        DevicePolicyManager policy = (DevicePolicyManager) activity.getSystemService(Context.DEVICE_POLICY_SERVICE);
        if (!ui.approve("¿Bloquear la pantalla?")) return DENIED;
        policy.lockNow();
        return "Bloqueada.";
    }

    static void post(Context c, String text) {
        NotificationManager manager = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        Notification.Builder builder;
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(new NotificationChannel("jarvis", "Jarvis",
                    NotificationManager.IMPORTANCE_HIGH));
            builder = new Notification.Builder(c, "jarvis");
        } else {
            builder = new Notification.Builder(c);
        }
        android.app.PendingIntent open = android.app.PendingIntent.getActivity(c, 0,
                new Intent(c, JarvisActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                android.app.PendingIntent.FLAG_IMMUTABLE | android.app.PendingIntent.FLAG_UPDATE_CURRENT);
        manager.notify(7711, builder.setSmallIcon(R.drawable.tune).setContentTitle("Jarvis")
                .setContentText(text).setContentIntent(open).setAutoCancel(true).build());
    }
}
