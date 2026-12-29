package com.zalexdev.stryker.jarvis;

import android.app.Activity;
import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.PermissionInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/** Panel para conceder, con tu confirmación en Android, cada permiso de la app. */
public class PermissionsActivity extends Activity {

    private static final String BACKGROUND = "android.permission.ACCESS_BACKGROUND_LOCATION";
    private LinearLayout box;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setTitle("Permisos de Jarvis");
        box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = Math.round(12 * getResources().getDisplayMetrics().density);
        box.setPadding(pad, pad, pad, pad);
        ScrollView scroll = new ScrollView(this);
        scroll.setFitsSystemWindows(true);
        scroll.addView(box);
        setContentView(scroll);
    }

    @Override
    protected void onResume() {
        super.onResume();
        draw();
    }

    /** Permisos declarados que Android permite pedir con un cuadro de diálogo. */
    private List<String> missing() {
        List<String> out = new ArrayList<>();
        try {
            PackageInfo info = getPackageManager().getPackageInfo(getPackageName(), PackageManager.GET_PERMISSIONS);
            for (String name : info.requestedPermissions) {
                try {
                    PermissionInfo p = getPackageManager().getPermissionInfo(name, 0);
                    boolean dangerous = (p.protectionLevel & PermissionInfo.PROTECTION_MASK_BASE)
                            == PermissionInfo.PROTECTION_DANGEROUS;
                    if (dangerous && checkSelfPermission(name) != PackageManager.PERMISSION_GRANTED) out.add(name);
                } catch (PackageManager.NameNotFoundException ignored) {}
            }
        } catch (PackageManager.NameNotFoundException ignored) {}
        return out;
    }

    private void draw() {
        box.removeAllViews();
        List<String> missing = missing();
        TextView text = new TextView(this);
        StringBuilder s = new StringBuilder(missing.isEmpty() ? "Permisos normales: todos concedidos."
                : "Faltan " + missing.size() + " permisos:");
        for (String m : missing) s.append("\n• ").append(m.substring(m.lastIndexOf('.') + 1));
        text.setText(s);
        box.addView(text);

        add("1. Pedir permisos (cámara, SMS, contactos…)", () -> {
            List<String> ask = missing();
            ask.remove(BACKGROUND);
            if (ask.isEmpty()) Toast.makeText(this, "Ya están concedidos", Toast.LENGTH_SHORT).show();
            else requestPermissions(ask.toArray(new String[0]), 1);
        });
        if (Build.VERSION.SDK_INT >= 29) {
            add("2. Ubicación en segundo plano", () -> requestPermissions(new String[]{BACKGROUND}, 2));
        }
        Uri app = Uri.parse("package:" + getPackageName());
        open("Accesibilidad (leer y tocar la pantalla)", new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
        open("Leer notificaciones", new Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"));
        open("Mostrarse sobre otras apps", new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, app));
        open("Modificar ajustes del sistema", new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, app));
        open("Datos de uso de apps", new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS));
        if (Build.VERSION.SDK_INT >= 30) {
            open("Todos los archivos", new Intent("android.settings.MANAGE_APP_ALL_FILES_ACCESS_PERMISSION", app));
        }
        if (Build.VERSION.SDK_INT >= 31) {
            open("Alarmas exactas", new Intent("android.settings.REQUEST_SCHEDULE_EXACT_ALARM", app));
        }
        open("Batería sin restricciones", new Intent("android.settings.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS", app));
        open("Instalar apps", new Intent("android.settings.MANAGE_UNKNOWN_APP_SOURCES", app));
        open("Administrador del dispositivo (bloquear)", new Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
                .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, new ComponentName(this, JarvisAdmin.class)));
        open("Ficha de la app (ajustes restringidos)",
                new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, app));
    }

    private void open(String label, Intent intent) {
        add(label, () -> {
            try {
                startActivity(intent);
            } catch (Exception e) {
                Toast.makeText(this, "Tu Android no tiene esta pantalla", Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void add(String label, Runnable action) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setOnClickListener(v -> action.run());
        box.addView(b);
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] names, int[] results) {
        draw();
    }
}
