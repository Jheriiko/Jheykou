package com.zalexdev.stryker.jarvis;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Solo muestra el aviso: no ejecuta acciones sin que estés delante. */
public class JarvisReminder extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent intent) {
        if (Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) {
            Extras.restore(c);
            return;
        }
        String text = intent.getStringExtra("text");
        if (text == null) return;
        Tools.post(c, "⏰ " + text);
        Extras.fired(c, intent.getStringExtra("id"));
    }
}
