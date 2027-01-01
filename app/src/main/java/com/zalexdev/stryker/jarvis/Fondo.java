package com.zalexdev.stryker.jarvis;

import android.app.Activity;
import android.content.ContextWrapper;

import org.json.JSONObject;

import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;

/** Una tarea a la vez, con su propio agente, para dejar libre el chat. */
final class Fondo extends ContextWrapper implements Agent.Host, Tools.Ui {

    // No puede usar la pantalla ni el panel: esos quedan para el chat.
    private static final List<String> PERMITIDAS = Arrays.asList(
            "run_command", "vm", "device_status", "traer_descarga", "gestor_ia");

    private final Agent agente = new Agent();
    private final Tools tools;
    private final Consumer<String> aviso;
    private final Activity activity;
    private volatile boolean ocupado, detener;

    Fondo(Activity activity, Consumer<String> aviso) {
        super(activity);
        this.activity = activity;
        this.aviso = aviso;
        tools = new Tools(activity, this);
    }

    boolean ocupado() {
        return ocupado;
    }

    void iniciar(String account, String token, String model, String system, String tarea) {
        ocupado = true;
        detener = false;
        new Thread(() -> {
            agente.reset();
            agente.ask(this, account, token, model, system, tarea);
            ocupado = false;
        }).start();
    }

    void detener() {
        detener = true;
        agente.abort();
    }

    @Override public String runTool(String name, JSONObject args) {
        if (!PERMITIDAS.contains(name)) return "En segundo plano no puedes usar " + name + ".";
        return tools.run(name, args);
    }

    @Override public boolean cancelled() { return detener; }

    @Override public void say(String text) {
        aviso.accept("Tarea en segundo plano:\\n" + text);
        Tools.post(activity, "Terminó la tarea en segundo plano.");
    }

    @Override public void step(String text) { aviso.accept("Segundo plano: " + text); }

    @Override public String pending() { return null; }

    @Override public boolean approve(String question) { return !detener; }

    @Override public void leaveScreen() {}
public boolean confirm(String q) { return false; }
}
