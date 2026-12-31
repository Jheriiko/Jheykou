package com.zalexdev.stryker.jarvis;

import android.content.Context;
import android.content.Intent;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicBoolean;

/** Voz desde la burbuja sin abrir Jarvis: tarjeta flotante que no quita el teclado. */
final class BubbleVoice {

    private static final Handler main = new Handler(Looper.getMainLooper());
    private static Context context;
    private static LinearLayout card;
    private static TextView status, body;
    private static LinearLayout question;
    private static SpeechRecognizer ears;

    private static final Runnable hideLater = BubbleVoice::hide;

    private BubbleVoice() {
    }

    static void tap(Context c, boolean working) {
        context = c;
        JarvisActivity a = JarvisActivity.activeInstance;
        if (working && a != null) {
            a.stopFromButton();
            return;
        }
        if (ears != null) {
            hide();
            return;
        }
        if (a == null || !SpeechRecognizer.isRecognitionAvailable(c)
                || c.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            open(true);
            return;
        }
        show();
        listen();
    }

    private static void open(boolean listen) {
        Intent i = new Intent(context, JarvisActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (listen) i.putExtra("listen", true);
        context.startActivity(i);
    }

    private static void listen() {
        status.setText("Escuchando…");
        body.setText("");
        ears = SpeechRecognizer.createSpeechRecognizer(context);
        ears.setRecognitionListener(new RecognitionListener() {
            @Override public void onReadyForSpeech(Bundle b) {}
            @Override public void onBeginningOfSpeech() {}
            @Override public void onRmsChanged(float level) {}
            @Override public void onBufferReceived(byte[] b) {}
            @Override public void onEndOfSpeech() {}
            @Override public void onEvent(int type, Bundle b) {}
            @Override public void onPartialResults(Bundle b) {
                String text = first(b);
                if (card != null && !text.isEmpty()) body.setText(text);
            }
            @Override public void onError(int error) {
                release();
                if (card == null) return;
                status.setText("No pude escuchar (error " + error + ")");
                later(5000);
            }
            @Override public void onResults(Bundle b) {
                String text = first(b);
                release();
                JarvisActivity a = JarvisActivity.activeInstance;
                if (card == null || a == null || text.isEmpty()) {
                    hide();
                    return;
                }
                body.setText(text);
                status.setText("Pensando…");
                a.fromBubble(text);
            }
        });
        ears.startListening(new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-CO")
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true));
    }

    private static String first(Bundle b) {
        ArrayList<String> all = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        return all == null || all.isEmpty() ? "" : all.get(0);
    }

    private static void release() {
        if (ears != null) ears.destroy();
        ears = null;
    }

    static void status(String text) {
        main.post(() -> {
            if (card == null || ears != null) return;
            status.setText(text);
            if (text.startsWith("Listo")) later(12000);
            else main.removeCallbacks(hideLater);
        });
    }

    static void answer(String text) {
        main.post(() -> {
            if (card != null) body.setText(text);
        });
    }

    static void ask(String text, AtomicBoolean yes, CountDownLatch latch) {
        main.post(() -> {
            if (card == null) return;
            main.removeCallbacks(hideLater);
            body.setMaxLines(12);
            body.setText(text);
            question.removeAllViews();
            question.setVisibility(View.VISIBLE);
            question.addView(button("No", () -> reply(latch)));
            TextView allow = button("Permitir", () -> {
                yes.set(true);
                reply(latch);
            });
            allow.setFilterTouchesWhenObscured(true);
            question.addView(allow);
        });
    }

    private static void reply(CountDownLatch latch) {
        question.setVisibility(View.GONE);
        latch.countDown();
    }

    private static void later(long ms) {
        main.removeCallbacks(hideLater);
        main.postDelayed(hideLater, ms);
    }

    private static int dp(int v) {
        return Math.round(v * context.getResources().getDisplayMetrics().density);
    }

    private static TextView label(int size, int color) {
        TextView t = new TextView(context);
        t.setTextSize(size);
        t.setTextColor(color);
        return t;
    }

    private static TextView button(String text, Runnable action) {
        TextView t = label(14, 0xFFE06BFF);
        t.setText(text);
        t.setPadding(0, dp(10), dp(24), dp(4));
        t.setOnClickListener(v -> action.run());
        return t;
    }

    private static void show() {
        main.removeCallbacks(hideLater);
        if (card != null) return;
        card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(14), dp(12), dp(14), dp(10));
        GradientDrawable d = new GradientDrawable();
        d.setColor(0xF0140B24);
        d.setCornerRadius(dp(18));
        d.setStroke(dp(1), 0xFF6A3CFF);
        card.setBackground(d);
        status = label(12, 0xFF8FA1C2);
        body = label(15, 0xFFEAF2FF);
        body.setMaxLines(6);
        body.setEllipsize(android.text.TextUtils.TruncateAt.END);
        question = new LinearLayout(context);
        question.setVisibility(View.GONE);
        LinearLayout bar = new LinearLayout(context);
        bar.addView(button("Detener", () -> {
            JarvisActivity a = JarvisActivity.activeInstance;
            if (a != null) a.stopFromButton();
            hide();
        }));
        bar.addView(button("Abrir chat", () -> {
            hide();
            open(false);
        }));
        bar.addView(button("Cerrar", BubbleVoice::hide));
        card.addView(status);
        card.addView(body);
        card.addView(question);
        card.addView(bar);
        WindowManager.LayoutParams at = new WindowManager.LayoutParams(
                context.getResources().getDisplayMetrics().widthPixels - dp(24), -2,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT);
        at.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        at.y = dp(40);
        ((WindowManager) context.getSystemService(Context.WINDOW_SERVICE)).addView(card, at);
    }

    static void hide() {
        main.removeCallbacks(hideLater);
        release();
        if (card == null) return;
        ((WindowManager) context.getSystemService(Context.WINDOW_SERVICE)).removeView(card);
        card = null;
    }
}
