package com.zalexdev.stryker.jarvis;

import android.annotation.SuppressLint;
import android.content.Context;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

/** Pantalla de Jarvis hecha con archivos editables en ui/jarvis. Sin acceso a la red. */
@SuppressLint("ViewConstructor")
final class WebScreen extends WebView {

    interface Actions {
        void ready();
        void send(String text);
        void listenNow();
        void stopNow();
        void typing();
        void tap(int index);
        void player();
        void open(String tab);
        boolean animations();
    }

    static final String[] FILES = {"index.html", "estilo.css", "fondo.js", "app.js", "pagina.js"};

    /** Copia el diseño de fábrica. overwrite guarda antes los archivos actuales como .bak */
    static void install(Context c, File dir, boolean overwrite) {
        dir.mkdirs();
        for (String name : FILES) {
            File out = new File(dir, name);
            if (out.exists() && !overwrite) continue;
            if (out.exists()) out.renameTo(new File(dir, name + ".bak"));
            try (InputStream in = c.getAssets().open("jarvis_ui/" + name);
                 OutputStream o = new FileOutputStream(out)) {
                byte[] b = new byte[4096];
                int n;
                while ((n = in.read(b)) > 0) o.write(b, 0, n);
            } catch (Exception ignored) {}
        }
    }

    /** Cambia cuando se edita, crea o borra cualquier archivo del diseño. */
    static long stamp(File dir) {
        File[] files = dir.listFiles();
        if (files == null) return 0;
        long s = files.length;
        for (File f : files) s = s * 31 + f.lastModified() + f.length();
        return s;
    }

    private Actions owner;

    /** Android lo llama cuando se abre el teclado sobre un campo de la página. */
    @Override
    public android.view.inputmethod.InputConnection onCreateInputConnection(android.view.inputmethod.EditorInfo info) {
        android.view.inputmethod.InputConnection c = super.onCreateInputConnection(info);
        if (c != null && owner != null) post(owner::typing);
        return c;
    }

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    WebScreen(Context c, File dir, final Actions actions) {
        super(c);
        owner = actions;
        setBackgroundColor(0xFF0A0614);
        getSettings().setJavaScriptEnabled(true);
        getSettings().setAllowFileAccess(true);
        getSettings().setBlockNetworkLoads(true);
        setWebViewClient(new WebViewClient() {
            @SuppressWarnings("deprecation")
            @Override public boolean shouldOverrideUrlLoading(WebView v, String url) {
                return true;
            }
        });
        addJavascriptInterface(new Object() {
            @JavascriptInterface public void tocar(int i) { post(() -> actions.tap(i)); }
            @JavascriptInterface public void reproductor() { post(actions::player); }
            @JavascriptInterface public void lista() { post(actions::ready); }
            @JavascriptInterface public void enviar(String t) { post(() -> actions.send(t)); }
            @JavascriptInterface public void escuchar() { post(actions::listenNow); }
            @JavascriptInterface public void detener() { post(actions::stopNow); }
            @JavascriptInterface public void abrir(String tab) { post(() -> actions.open(tab)); }
            @JavascriptInterface public boolean animaciones() { return actions.animations(); }
        }, "Jarvis");
        loadUrl(android.net.Uri.fromFile(new File(dir, "index.html")).toString());
    }

    void call(String function, Object... args) {
        StringBuilder js = new StringBuilder("window.").append(function).append("&&").append(function).append('(');
        for (int i = 0; i < args.length; i++) {
            if (i > 0) js.append(',');
            js.append(args[i] instanceof String ? JSONObject.quote((String) args[i]) : String.valueOf(args[i]));
        }
        evaluateJavascript(js.append(')').toString(), null);
    }
}
