package com.zalexdev.stryker.jarvis;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Color;
import android.os.Bundle;
import android.webkit.CookieManager;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

/** Navegador asistido para proveedores IA y cualquier pagina web (Facebook, etc.) con sesiones persistentes. */
public class ProviderAuthActivity extends Activity {

    private WebView web;

    private static String loginUrlFor(int provider) {
        switch (provider) {
            case 0: return "https://dash.cloudflare.com/";
            case 1: return "https://aistudio.google.com/apikey";
            case 2: return "https://platform.openai.com/api-keys";
            case 3: return "https://console.anthropic.com/settings/keys";
            case 4: return "https://console.groq.com/keys";
            case 5: return "https://openrouter.ai/keys";
            case 6: return "https://platform.deepseek.com/api_keys";
            case 7: return "https://console.mistral.ai/api-keys/";
            case 8: return "https://build.nvidia.com/";
            case 9: return "https://cloud.cerebras.ai/";
            case 10: return "https://console.x.ai/";
            case 11: return "https://huggingface.co/settings/tokens";
            default: return "https://m.facebook.com/";
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#0D0D14"));

        TextView banner = new TextView(this);
        banner.setText("Asistente web: inicia sesion en un proveedor o cualquier pagina.");
        banner.setTextColor(Color.WHITE);
        banner.setBackgroundColor(Color.parseColor("#2A1B3D"));
        banner.setPadding(24, 16, 24, 16);
        root.addView(banner);

        LinearLayout urlBar = new LinearLayout(this);
        urlBar.setOrientation(LinearLayout.HORIZONTAL);
        EditText urlBox = new EditText(this);
        urlBox.setHint("URL (ej: m.facebook.com)");
        urlBox.setSingleLine(true);
        urlBox.setTextColor(Color.WHITE);
        urlBox.setHintTextColor(Color.LTGRAY);
        urlBar.addView(urlBox, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        Button btnOpenUrl = new Button(this);
        btnOpenUrl.setText("Abrir");
        urlBar.addView(btnOpenUrl);
        root.addView(urlBar);

        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        Spinner sp = new Spinner(this);
        sp.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, AiProvider.NAMES));
        int initialProvider = getIntent().getIntExtra("provider", 8);
        sp.setSelection(Math.max(0, Math.min(initialProvider, AiProvider.NAMES.length - 1)));
        topBar.addView(sp, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        Button btnGo = new Button(this);
        btnGo.setText("Ir");
        topBar.addView(btnGo);
        root.addView(topBar);

        web = new WebView(this);
        WebSettings ws = web.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setDatabaseEnabled(true);
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);
        web.setWebChromeClient(new WebChromeClient());
        web.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                CookieManager.getInstance().flush();
                if (url != null) urlBox.setText(url);
                String u = url == null ? "" : url.toLowerCase();
                if (u.contains("captcha") || u.contains("challenge") || u.contains("login") || u.contains("signin") || u.contains("auth") || u.contains("checkpoint")) {
                    banner.setText("AVISO: Se requiere login / captcha / 2FA. Completalo aqui.");
                    banner.setBackgroundColor(Color.parseColor("#7A1C3E"));
                    Toast.makeText(ProviderAuthActivity.this, "Completa el login o captcha aqui", Toast.LENGTH_SHORT).show();
                } else {
                    banner.setText("Sesion activa. Navega o guarda tu token abajo.");
                    banner.setBackgroundColor(Color.parseColor("#1B4332"));
                }
            }
        });
        root.addView(web, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.HORIZONTAL);
        bottom.setPadding(12, 8, 12, 8);

        EditText tokenBox = new EditText(this);
        tokenBox.setHint("Pega token (opcional)");
        tokenBox.setSingleLine(true);
        tokenBox.setTextColor(Color.WHITE);
        tokenBox.setHintTextColor(Color.LTGRAY);
        bottom.addView(tokenBox, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        Button btnSave = new Button(this);
        btnSave.setText("Guardar");
        bottom.addView(btnSave);
        root.addView(bottom);

        btnOpenUrl.setOnClickListener(v -> {
            String raw = urlBox.getText().toString().trim();
            if (raw.isEmpty()) return;
            if (!raw.startsWith("http://") && !raw.startsWith("https://")) raw = "https://" + raw;
            web.loadUrl(raw);
        });

        btnGo.setOnClickListener(v -> web.loadUrl(loginUrlFor(sp.getSelectedItemPosition())));

        btnSave.setOnClickListener(v -> {
            String tok = tokenBox.getText().toString().trim();
            if (tok.isEmpty()) {
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null && cm.hasPrimaryClip()) {
                    ClipData cd = cm.getPrimaryClip();
                    if (cd != null && cd.getItemCount() > 0 && cd.getItemAt(0).getText() != null) {
                        tok = cd.getItemAt(0).getText().toString().trim();
                    }
                }
            }
            if (tok.isEmpty()) {
                Toast.makeText(this, "Pega o copia primero un token valido", Toast.LENGTH_SHORT).show();
                return;
            }
            try {
                int idx = AiProvider.detect(tok) >= 0 ? AiProvider.detect(tok) : sp.getSelectedItemPosition();
                JSONArray profiles = Failover.loadProfiles(this);
                JSONObject obj = new JSONObject();
                obj.put("provider", idx);
                obj.put("account", "");
                obj.put("base", "");
                obj.put("token", tok);
                obj.put("model", "");
                profiles.put(obj);
                Failover.saveProfiles(this, profiles);
                Toast.makeText(this, "Guardado en Failover para " + AiProvider.NAMES[idx], Toast.LENGTH_LONG).show();
                finish();
            } catch (Exception e) {
                Toast.makeText(this, "Error guardando token: " + e.getMessage(), Toast.LENGTH_LONG).show();
            }
        });

        String startUrl = getIntent().getStringExtra("url");
        if (startUrl == null || startUrl.trim().isEmpty()) startUrl = loginUrlFor(sp.getSelectedItemPosition());
        urlBox.setText(startUrl);
        web.loadUrl(startUrl);
        setContentView(root);
    }

    @Override
    protected void onPause() {
        CookieManager.getInstance().flush();
        super.onPause();
    }

    @Override
    public void onBackPressed() {
        if (web != null && web.canGoBack()) web.goBack();
        else super.onBackPressed();
    }
}
