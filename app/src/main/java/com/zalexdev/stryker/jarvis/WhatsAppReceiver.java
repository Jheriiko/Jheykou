package com.zalexdev.stryker.jarvis;

import android.app.RemoteInput;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;

/** Botones del borrador. No está exportado: solo lo llaman nuestras notificaciones. */
public class WhatsAppReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent intent) {
        int id = intent.getIntExtra("id", 0);
        synchronized (WhatsApp.class) {
            WhatsApp.Draft d = WhatsApp.drafts.get(id);
            if (WhatsApp.DROP.equals(intent.getAction())) {
                if (d != null) WhatsApp.log(c, d.chat, "descartado");
                WhatsApp.cancel(c, id);
                return;
            }
            if (d == null) {
                WhatsApp.info(c, id, "Jarvis", "El borrador caducó. Contesta desde WhatsApp.");
                return;
            }
            String text = d.text;
            if (WhatsApp.EDIT.equals(intent.getAction())) {
                Bundle typed = RemoteInput.getResultsFromIntent(intent);
                CharSequence s = typed == null ? null : typed.getCharSequence(WhatsApp.INPUT);
                text = s == null ? "" : s.toString().trim();
            }
            if (text.isEmpty()) return;
            try {
                Intent fill = new Intent();
                Bundle values = new Bundle();
                for (RemoteInput input : d.inputs) values.putCharSequence(input.getResultKey(), text);
                RemoteInput.addResultsToIntent(d.inputs, fill, values);
                d.reply.send(c, 0, fill);
                WhatsApp.log(c, d.chat, "enviado: " + text);
                WhatsApp.cancel(c, id);
            } catch (Exception e) {
                WhatsApp.info(c, id, d.chat, "No se pudo enviar. Contesta desde WhatsApp.");
            }
        }
    }
}
