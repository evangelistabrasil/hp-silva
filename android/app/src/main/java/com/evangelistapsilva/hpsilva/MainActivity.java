package com.evangelistapsilva.hpsilva;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.window.OnBackInvokedDispatcher;
import android.widget.Toast;

import java.lang.ref.WeakReference;

public class MainActivity extends Activity {
    private static final int FUNDO = 0xFF0A1117;
    private static WeakReference<MainActivity> current = new WeakReference<>(null);
    public static volatile boolean visible = false;

    private WebView web;
    private boolean pendingMini = false;

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        current = new WeakReference<>(this);
        getWindow().getDecorView().setBackgroundColor(FUNDO);

        web = new WebView(this);
        web.setBackgroundColor(FUNDO);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setAllowFileAccess(true);
        s.setTextZoom(100);
        web.addJavascriptInterface(new Bridge(), "HPAndroid");
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, String url) {
                if (url.startsWith("file:")) return false;
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
                } catch (Exception ignored) {
                }
                return true;
            }
        });
        web.setWebChromeClient(new WebChromeClient());
        web.setOverScrollMode(View.OVER_SCROLL_NEVER);
        setContentView(web);
        ajustarBordas();
        web.loadUrl("file:///android_asset/index.html");

        // Voltar não fecha o app: só manda para o fundo, e a contagem continua.
        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_DEFAULT, () -> moveTaskToBack(true));
        }

        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 1);
        }
        Timer.channels(this);
    }

    /** Android 15+ desenha o app por baixo das barras do sistema: afasta a página delas. */
    @SuppressWarnings("deprecation")
    private void ajustarBordas() {
        View conteudo = findViewById(android.R.id.content);
        conteudo.setOnApplyWindowInsetsListener((v, insets) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets b = insets.getInsets(WindowInsets.Type.systemBars()
                        | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                v.setPadding(b.left, b.top, b.right, b.bottom);
            } else {
                v.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                        insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            }
            return insets;
        });
        if (Build.VERSION.SDK_INT < 35) {
            getWindow().setStatusBarColor(FUNDO);
            getWindow().setNavigationBarColor(FUNDO);
        }
    }

    @SuppressWarnings("deprecation")
    @Override
    public void onBackPressed() {
        moveTaskToBack(true);
    }

    private boolean canOverlay() {
        return Settings.canDrawOverlays(this);
    }

    private void keepScreenOn(boolean on) {
        if (on) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    private void openMini() {
        if (canOverlay()) {
            Mini.show(this);
            moveTaskToBack(true);
            return;
        }
        pendingMini = true;
        Toast.makeText(this, "Ative \"Sobrepor a outros apps\" para o Cronômetro HPS e volte.", Toast.LENGTH_LONG).show();
        try {
            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())));
        } catch (ActivityNotFoundException e) {
            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION));
        }
    }

    /** Na primeira contagem, explica e abre "Alarmes e lembretes" para o alarme tocar na hora exata. */
    private void pedirPermissaoAlarme() {
        if (Build.VERSION.SDK_INT < 31 || !Timer.precisaPermissaoAlarme(this)) return;
        SharedPreferences sp = getSharedPreferences("config", MODE_PRIVATE);
        if (sp.getBoolean("perguntou_alarme", false)) return;
        sp.edit().putBoolean("perguntou_alarme", true).apply();
        new AlertDialog.Builder(this)
                .setTitle("Alarme na hora exata")
                .setMessage("Para o alarme tocar exatamente quando o tempo acabar, mesmo com o app fechado, "
                        + "permita \"Alarmes e lembretes\" para o Cronômetro HPS. Sem isso o alarme ainda toca, "
                        + "mas pode atrasar alguns minutos com o celular em repouso.")
                .setPositiveButton("Permitir", (d, w) -> {
                    try {
                        startActivity(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                                Uri.parse("package:" + getPackageName())));
                    } catch (Exception ignored) {
                    }
                })
                .setNegativeButton("Agora não", null)
                .show();
    }

    /** Manda o estado atual do cronômetro para a página (depois de mexer pela janelinha ou pelo alarme). */
    public static void pushState() {
        MainActivity a = current.get();
        if (a == null || a.web == null) return;
        a.runOnUiThread(() -> {
            if (a.web != null) {
                a.web.evaluateJavascript("window.__hpApply&&__hpApply(" + Timer.toJson() + ")", null);
            }
        });
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
    }

    @Override
    protected void onStart() {
        super.onStart();
        visible = true;
        Mini.hide();
        Timer.cancelAlarmNotif(this);
        if (web != null) {
            if (Timer.alarmFired) {
                web.evaluateJavascript("window.__hpQuiet=true", null);
                Timer.alarmFired = false;
            }
            pushState();
            web.resumeTimers();
        }
        Timer.resync(this); // reagenda o alarme caso a permissão tenha mudado
        if (pendingMini) {
            pendingMini = false;
            if (canOverlay()) openMini();
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        visible = false;
        if (web != null) web.pauseTimers();
    }

    @Override
    protected void onDestroy() {
        if (web != null) {
            web.destroy();
            web = null;
        }
        super.onDestroy();
    }

    /** Ponte chamada pelo JavaScript da página (window.HPAndroid). */
    private class Bridge {
        @JavascriptInterface
        public void state(String json) {
            runOnUiThread(() -> {
                Timer.fromJson(MainActivity.this, json);
                boolean rodando = "running".equals(Timer.state);
                keepScreenOn(rodando);
                if (rodando) pedirPermissaoAlarme();
            });
        }

        @JavascriptInterface
        public void openMini() {
            runOnUiThread(MainActivity.this::openMini);
        }
    }
}
