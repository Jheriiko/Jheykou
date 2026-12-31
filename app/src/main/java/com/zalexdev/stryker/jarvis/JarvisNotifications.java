package com.zalexdev.stryker.jarvis;

import android.app.Notification;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

/** Lee notificaciones para el agente y para los borradores de WhatsApp. */
public class JarvisNotifications extends NotificationListenerService {

    static volatile JarvisNotifications instance;

    @Override public void onListenerConnected() {
        instance = this;
        try {
            for (StatusBarNotification n : getActiveNotifications()) WhatsApp.remember(this, n);
        } catch (RuntimeException e) {
            android.util.Log.w("Jarvis", "WhatsApp", e);
        }
    }
    @Override public void onListenerDisconnected() { instance = null; }

    @Override public void onNotificationPosted(StatusBarNotification posted) {
        try {
            WhatsApp.onPosted(this, posted);
        } catch (RuntimeException e) {
            android.util.Log.w("Jarvis", "WhatsApp", e);
        }
    }

    String dump() {
        StringBuilder out = new StringBuilder();
        for (StatusBarNotification n : getActiveNotifications()) {
            CharSequence title = n.getNotification().extras.getCharSequence(Notification.EXTRA_TITLE);
            CharSequence text = n.getNotification().extras.getCharSequence(Notification.EXTRA_TEXT);
            if (title != null || text != null) out.append(title).append(": ").append(text).append('\n');
        }
        return out.length() == 0 ? "No hay notificaciones." : out.toString();
    }
}
