package com.zalexdev.stryker.jarvis;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ResolveInfo;
import android.media.MediaPlayer;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;

import com.zalexdev.stryker.utils.Core;

import org.json.JSONObject;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Voz configurable en /host/jarvis/voz.json (se relee en cada uso). */
final class Voz {

    private static final ExecutorService worker = Executors.newSingleThreadExecutor();
    private static volatile int turn;
    private static volatile boolean preparing;
    private static MediaPlayer player;
    private static TextToSpeech other;
    private static String otherName = "";

    private Voz() {
    }

    private static File dir(Context c) {
        File share = null;
        try {
            share = new Core((Activity) c).guest().shareDir();
        } catch (Exception ignored) {
        }
        if (share == null) share = new File("/sdcard/Stryker");
        return new File(share, "jarvis");
    }

    private static JSONObject config(Context c) {
        try {
            File f = new File("/sdcard/Stryker/jarvis/voz.json");
            if (c instanceof Activity) f = new File(dir(c), "voz.json");
            return new JSONObject(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    static String language(Context c) {
        return config(c).optString("idioma", "es-ES");
    }

    static SpeechRecognizer recognizer(Context c) {
        String wanted = config(c).optString("escucha", "com.google.android.tts");
        List<ResolveInfo> found = c.getPackageManager().queryIntentServices(
                new Intent("android.speech.RecognitionService").setPackage(wanted), 0);
        if (wanted.isEmpty() || found.isEmpty()) return SpeechRecognizer.createSpeechRecognizer(c);
        return SpeechRecognizer.createSpeechRecognizer(c,
                new ComponentName(wanted, found.get(0).serviceInfo.name));
    }

    static boolean speaking() {
        try {
            return preparing || (player != null && player.isPlaying()) || (other != null && other.isSpeaking());
        } catch (IllegalStateException e) {
            return false;
        }
    }

    static synchronized void stop() {
        turn++;
        preparing = false;
        if (player != null) {
            player.release();
            player = null;
        }
        if (other != null) other.stop();
    }

    static void say(Activity a, TextToSpeech normal, String text) {
    // Limpieza automática del texto antes de enviarlo a cualquier motor TTS.
    String cleaned = VozClean.cleanText(text);
    text = cleaned;
        stop();
        if (normal != null) normal.stop();
        JSONObject cfg = config(a);
        String engine = cfg.optString("motor", "android");
        if ("android".equals(engine)) {
            android(a, normal, cfg.optString("paquete", ""), text);
            return;
        }
        final int mine = turn;
        preparing = true;
        worker.execute(() -> {
            try {
                File d = dir(a);
                d.mkdirs();
                File out = new File(d, "voz.mp3");
                out.delete();
                String cleaned = VozClean.cleanText(text);
        Files.write(new File(d, "texto.txt").toPath(), cleaned.getBytes(StandardCharsets.UTF_8));
                String voice = cfg.optString("voz", "es-CO-GonzaloNeural");
                if (!voice.matches("[A-Za-z-]+")) voice = "es-CO-SalomeNeural";
                // El comando propio vive dentro de Debian, donde otras apps no pueden cambiarlo.
                String command = "comando".equals(engine)
                        ? "bash /root/jarvis/voz.sh /host/jarvis/texto.txt /host/jarvis/voz.mp3"
                        : "edge-tts --voice " + voice + " --file /host/jarvis/texto.txt --write-media /host/jarvis/voz.mp3";
                new Core(a).guest().exec("timeout 40 " + command + " 2>&1");
                if (mine != turn) return;
                if (out.length() == 0) throw new IllegalStateException("sin audio");
                play(out, mine);
            } catch (Exception e) {
                if (mine == turn) a.runOnUiThread(() -> android(a, normal, "", text));
            } finally {
                if (mine == turn) preparing = false;
            }
        });
    }

    private static synchronized void play(File f, int mine) throws Exception {
        if (mine != turn) return;
        player = new MediaPlayer();
        player.setDataSource(f.getAbsolutePath());
        player.prepare();
        player.start();
    }

    private static boolean otherReady;

    private static void android(Activity a, TextToSpeech normal, String engine, String text) {
        if (engine.isEmpty()) {
            if (normal != null) normal.speak(text, TextToSpeech.QUEUE_FLUSH, null, "jarvis");
            return;
        }
        if (other != null && otherReady && engine.equals(otherName)) {
            other.speak(text, TextToSpeech.QUEUE_FLUSH, null, "jarvis");
            return;
        }
        if (other != null) other.shutdown();
        otherReady = false;
        otherName = engine;
        final int mine = turn;
        other = new TextToSpeech(a.getApplicationContext(), status -> {
            if (mine != turn || other == null) return;
            if (status != TextToSpeech.SUCCESS) {
                other.shutdown();
                other = null;
                if (normal != null) normal.speak(text, TextToSpeech.QUEUE_FLUSH, null, "jarvis");
                return;
            }
            otherReady = true;
            other.setLanguage(new Locale("es", "CO"));
            other.speak(text, TextToSpeech.QUEUE_FLUSH, null, "jarvis");
        }, engine);
    }
}
