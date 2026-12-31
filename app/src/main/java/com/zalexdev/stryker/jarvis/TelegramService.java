package com.zalexdev.stryker.jarvis;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;

import com.zalexdev.stryker.R;

/** Mantiene las cuentas de Telegram conectadas con la app cerrada. */
public class TelegramService extends Service {

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel(
                    "telegram_on", "Telegram conectado", NotificationManager.IMPORTANCE_MIN));
            b = new Notification.Builder(this, "telegram_on");
        } else {
            b = new Notification.Builder(this);
        }
        Notification n = b.setSmallIcon(R.drawable.ic_wa_card).setContentTitle("Telegram conectado").build();
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(4711, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(4711, n);
        }
        TelegramManager.startAll(this);
        return START_STICKY;
    }
}
