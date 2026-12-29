package com.zalexdev.stryker.jarvis;

import android.app.Notification;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

/** Lee las notificaciones activas solo cuando el agente lo pide. */
public class JarvisNotifications extends NotificationListenerService {

    static volatile JarvisNotifications instance;

    @Override public void onListenerConnected() { instance = this; }
    @Override public void onListenerDisconnected() { instance = null; }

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
