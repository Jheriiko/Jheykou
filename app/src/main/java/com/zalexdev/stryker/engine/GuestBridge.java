package com.zalexdev.stryker.engine;

import android.content.Context;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.Looper;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;

public class GuestBridge {

    private final Context context;
    private final WebView webView;
    private final Runnable onThemeChanged;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private MediaPlayer mediaPlayer;

    public GuestBridge(Context context, WebView webView) {
        this(context, webView, null);
    }

    public GuestBridge(Context context, WebView webView, Runnable onThemeChanged) {
        this.context = context.getApplicationContext();
        this.webView = webView;
        this.onThemeChanged = onThemeChanged;
    }

    private java.util.function.Consumer<String> toolOpener;

    public void setToolOpener(java.util.function.Consumer<String> opener) {
        this.toolOpener = opener;
    }

    @JavascriptInterface
    public void openTool(String id) {
        mainHandler.post(() -> {
            if (toolOpener != null) toolOpener.accept(id);
        });
    }

    @JavascriptInterface
    public String runCmd(String command) {
        try {
            GuestEngine guest = new com.zalexdev.stryker.utils.Core(context).guest();
            if (guest.statusBlocking() != GuestEngine.State.READY) {
                return "ERROR: Inicia la máquina virtual (START) e inténtalo de nuevo.";
            }
            return String.join("\n", guest.exec(command));
        } catch (Exception e) {
            return "ERROR: " + e.getMessage();
        }
    }

    @JavascriptInterface
    public String playAudio(String relativeOrFullPath) {
        try {
            String path = relativeOrFullPath.startsWith("/")
                    ? relativeOrFullPath
                    : "/sdcard/Stryker/" + relativeOrFullPath;
            File f = new File(path);
            if (!f.exists()) return "ERROR: No existe " + path;
            mainHandler.post(() -> {
                if (mediaPlayer != null) {
                    mediaPlayer.release();
                    mediaPlayer = null;
                }
                mediaPlayer = new MediaPlayer();
                try {
                    mediaPlayer.setDataSource(f.getAbsolutePath());
                    mediaPlayer.prepare();
                    mediaPlayer.start();
                } catch (Exception ignored) {}
            });
            return "OK: Reproduciendo " + f.getName();
        } catch (Exception e) {
            return "ERROR: " + e.getMessage();
        }
    }

    @JavascriptInterface
    public String setTheme(String bgHex, String toolbarHex, String textHex, String btnHex) {
        try {
            File dir = new File("/sdcard/Stryker/ui");
            if (!dir.exists()) dir.mkdirs();
            JSONObject obj = new JSONObject();
            obj.put("bg", bgHex);
            obj.put("toolbar", toolbarHex);
            obj.put("text", textHex);
            obj.put("btn", btnHex);
            try (FileOutputStream fos = new FileOutputStream(new File(dir, "tema.json"))) {
                fos.write(obj.toString(2).getBytes(StandardCharsets.UTF_8));
            }
            if (onThemeChanged != null) {
                mainHandler.post(onThemeChanged);
            }
            return "OK: Tema guardado y aplicado";
        } catch (Exception e) {
            return "ERROR: " + e.getMessage();
        }
    }

    @JavascriptInterface
    public String resetTheme() {
        try {
            File f = new File("/sdcard/Stryker/ui/tema.json");
            if (f.exists()) f.delete();
            if (onThemeChanged != null) {
                mainHandler.post(onThemeChanged);
            }
            return "OK: Tema restablecido (reinicia la app para el original exacto)";
        } catch (Exception e) {
            return "ERROR: " + e.getMessage();
        }
    }

    @JavascriptInterface
    public void reloadPanel() {
        mainHandler.post(() -> webView.loadUrl("file:///sdcard/Stryker/ui/index.html"));
    }
}
