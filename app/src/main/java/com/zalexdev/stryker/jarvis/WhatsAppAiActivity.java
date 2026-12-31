package com.zalexdev.stryker.jarvis;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** Proveedor, token y modelo de la IA de WhatsApp. */
public class WhatsAppAiActivity extends Activity {

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable auto = this::detect;
    private Spinner provider;
    private EditText token, account, base, model;
    private TextView accountLabel, baseLabel, status;
    private Button test;
    private String prefix;
    private List<String> models = new ArrayList<>();
    private int attempt;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        boolean telegram = getIntent().getBooleanExtra("telegram", false);
        prefix = telegram ? AiProvider.TELEGRAM : AiProvider.WHATSAPP;
        setTitle(telegram ? "IA de Telegram" : "IA de WhatsApp");
        AiProvider.Config cfg = AiProvider.load(this, prefix);
        ScrollView scroll = new ScrollView(this);
        scroll.setFitsSystemWindows(true);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        int pad = Math.round(16 * getResources().getDisplayMetrics().density);
        list.setPadding(pad, pad, pad, pad);
        scroll.addView(list);

        label(list, "Token (se detecta el proveedor y el modelo)");
        token = field(list, cfg.token);
        token.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        label(list, "Proveedor");
        provider = new Spinner(this);
        provider.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, AiProvider.NAMES));
        provider.setSelection(cfg.provider);
        list.addView(provider);
        accountLabel = label(list, "Account ID de Cloudflare");
        account = field(list, cfg.account);
        baseLabel = label(list, "URL base (ejemplo: https://servidor.com/v1)");
        base = field(list, cfg.base);
        label(list, "Modelo (puedes escribir cualquiera)");
        model = field(list, cfg.model);
        button(list, "Elegir de la lista", v -> choose());
        test = button(list, "Detectar y probar", v -> detect());
        status = label(list, "");
        button(list, "Guardar", v -> {
            AiProvider.save(this, prefix, current());
            finish();
        });
        setContentView(scroll);
        show();

        provider.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            private int before = cfg.provider;

            @Override
            public void onItemSelected(AdapterView<?> a, View v, int position, long id) {
                if (position == before) return;
                before = position;
                attempt++; // una prueba en curso era de otro proveedor
                test.setEnabled(true);
                model.setText("");
                models = new ArrayList<>();
                status.setText("");
                show();
            }

            @Override
            public void onNothingSelected(AdapterView<?> a) {
            }
        });
        token.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void afterTextChanged(Editable e) {
                main.removeCallbacks(auto);
                String value = e.toString().trim();
                if (value.length() < 20) return;
                int found = AiProvider.detect(value);
                // Con "Otro" no se cambia nada: el token solo va a la URL que escribiste.
                if (found < 0 || provider.getSelectedItemPosition() == AiProvider.CUSTOM) return;
                if (found != provider.getSelectedItemPosition()) provider.setSelection(found);
                main.postDelayed(auto, 800);
            }
        });
    }

    @Override
    protected void onDestroy() {
        main.removeCallbacks(auto);
        super.onDestroy();
    }

    private AiProvider.Config current() {
        AiProvider.Config cfg = new AiProvider.Config();
        cfg.provider = provider.getSelectedItemPosition();
        cfg.token = token.getText().toString().trim();
        cfg.account = account.getText().toString().trim();
        cfg.base = base.getText().toString().trim();
        cfg.model = model.getText().toString().trim();
        return cfg;
    }

    private void show() {
        int p = provider.getSelectedItemPosition();
        int cloud = p == AiProvider.CLOUDFLARE ? View.VISIBLE : View.GONE;
        accountLabel.setVisibility(cloud);
        account.setVisibility(cloud);
        int custom = p == AiProvider.CUSTOM ? View.VISIBLE : View.GONE;
        baseLabel.setVisibility(custom);
        base.setVisibility(custom);
    }

    private void detect() {
        AiProvider.Config cfg = current();
        if (cfg.token.isEmpty()) {
            status.setText("Pega primero el token.");
            return;
        }
        int mine = ++attempt;
        test.setEnabled(false);
        status.setText("Probando con " + AiProvider.NAMES[cfg.provider] + "…");
        new Thread(() -> {
            List<String> found = null;
            String error = null;
            try {
                found = AiProvider.detectModel(cfg);
            } catch (Exception e) {
                error = e.getMessage();
            }
            List<String> list = found;
            String why = error;
            main.post(() -> {
                if (mine != attempt || isFinishing() || isDestroyed()) return;
                test.setEnabled(true);
                if (why != null) {
                    status.setText("No funcionó: " + why);
                    return;
                }
                models = list;
                if (!cfg.model.isEmpty()) model.setText(cfg.model);
                else model.setText(AiProvider.CLOUDFLARE_MODEL);
                AiProvider.save(this, prefix, current());
                status.setText("Funciona. Guardado.");
            });
        }).start();
    }

    private void choose() {
        if (models.isEmpty()) {
            status.setText(provider.getSelectedItemPosition() == AiProvider.CLOUDFLARE
                    ? "En Cloudflare escribe el nombre del modelo." : "Toca primero «Detectar y probar».");
            return;
        }
        String[] names = models.toArray(new String[0]);
        new AlertDialog.Builder(this).setTitle("Modelos")
                .setItems(names, (d, w) -> model.setText(names[w])).show();
    }

    private TextView label(LinearLayout list, String value) {
        TextView t = new TextView(this);
        t.setText(value);
        t.setPadding(0, 24, 0, 4);
        list.addView(t);
        return t;
    }

    private EditText field(LinearLayout list, String value) {
        EditText e = new EditText(this);
        e.setSingleLine(true);
        e.setText(value);
        list.addView(e);
        return e;
    }

    private Button button(LinearLayout list, String text, View.OnClickListener click) {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setText(text);
        b.setOnClickListener(click);
        list.addView(b);
        return b;
    }
}
