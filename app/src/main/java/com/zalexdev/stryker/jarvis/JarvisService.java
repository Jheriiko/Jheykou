package com.zalexdev.stryker.jarvis;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;

import com.zalexdev.stryker.R;

/** Mantiene a Jarvis trabajando en segundo plano y muestra qué está haciendo. */
public class JarvisService extends Service {

    private PowerManager.WakeLock lock;

    static void update(Context c, String text) {
        Intent i = new Intent(c, JarvisService.class).putExtra("text", text);
        try {
            c.startService(i);
        } catch (Exception ignored) {
            // Sin notificación Jarvis sigue trabajando.
        }
    }

    static void stop(Context c) {
        // Pasa por onStartCommand para no parar el servicio antes de que llame a startForeground.
        try {
            c.startService(new Intent(c, JarvisService.class).putExtra("stop", true));
        } catch (Exception e) {
            c.stopService(new Intent(c, JarvisService.class));
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        Notification.Builder builder;
        if (Build.VERSION.SDK_INT >= 26) {
            getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel(
                    "jarvis_trabajo", "Jarvis trabajando", NotificationManager.IMPORTANCE_LOW));
            builder = new Notification.Builder(this, "jarvis_trabajo");
        } else {
            builder = new Notification.Builder(this);
        }
        PendingIntent open = PendingIntent.getActivity(this, 0,
                new Intent(this, JarvisActivity.class),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        String text = intent == null ? null : intent.getStringExtra("text");
        if (text == null) text = "Trabajando…";
        try { startForeground(7712, builder.setSmallIcon(R.drawable.tune).setContentTitle("Jarvis")
                .setContentText(text).setContentIntent(open).setOngoing(true).build()); } catch (Exception e) { try (java.io.PrintWriter w = new java.io.PrintWriter("/sdcard/Stryker/jarvis-segundo-plano.txt")) { e.printStackTrace(w); } catch (Exception ignored) {} }
        if (lock == null) {
            lock = ((PowerManager) getSystemService(POWER_SERVICE))
                    .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "jeykou:jarvis");
            lock.acquire(60 * 60 * 1000L);
        }
        if (intent != null && intent.getBooleanExtra("stop", false)) {
            stopForeground(true);
            stopSelf();
        }
        return START_NOT_STICKY;
    }

    @Override
    public void onDestroy() {
        if (lock != null && lock.isHeld()) lock.release();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
