package com.tatil.planlayici;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.webkit.*;
import java.io.InputStream;
import java.util.*;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.Context;
import android.content.res.Configuration;

public class MainActivity extends Activity {
    private WebView web;

    @Override
    protected void attachBaseContext(Context base) {
        Locale tr = new Locale("tr", "TR");
        Locale.setDefault(tr);
        Configuration c = new Configuration(base.getResources().getConfiguration());
        c.setLocale(tr);
        super.attachBaseContext(base.createConfigurationContext(c));
    }

    @JavascriptInterface
    public int progress(String version) { return Installer.progress(this, version); }

    @JavascriptInterface
    public void install() { runOnUiThread(() -> Installer.install(this)); }

    @JavascriptInterface
    public void valiz(String id, boolean started, String missing) {
        getSharedPreferences("valiz", 0).edit().putString(id, (started ? "1" : "0") + missing).apply();
    }

    @JavascriptInterface
    public String openRequest() {
        String id = getIntent().getStringExtra("valiz");
        getIntent().removeExtra("valiz");
        return id == null ? "" : id;
    }

    @JavascriptInterface
    public boolean autoOpenAllowed() { return android.provider.Settings.canDrawOverlays(this); }

    @JavascriptInterface
    public void autoOpenSettings() {
        runOnUiThread(() -> startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:" + getPackageName()))));
    }

    @JavascriptInterface
    public String answers() {
        android.content.SharedPreferences p = getSharedPreferences("cevap", 0);
        String o = new org.json.JSONObject(p.getAll()).toString();
        p.edit().clear().apply();
        return o;
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (web != null) web.evaluateJavascript("window.tara&&tara()", null);
    }

    @JavascriptInterface
    public void update(String url, String version) { runOnUiThread(() -> Installer.download(this, url, version)); }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
        web.evaluateJavascript("bak()", null);
        if (i.getBooleanExtra("kur", false)) Installer.install(this);
        if (i.getBooleanExtra("guncelle", false)) web.evaluateJavascript("denetle(true)", null);
    }

    @JavascriptInterface
    public void share(String text) {
        Intent i = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text);
        startActivity(Intent.createChooser(i, "Rotayı paylaş"));
    }

    @JavascriptInterface
    public String version() {
        try { return getPackageManager().getPackageInfo(getPackageName(), 0).versionName; }
        catch (Exception e) { return "?"; }
    }

    @JavascriptInterface
    public void sync(String id, String title, String start, String end) { Reminder.sync(this, id, title, start, end); }

    @JavascriptInterface
    public void remove(String id) { Reminder.remove(this, id); }

    @Override
    public void onRequestPermissionsResult(int code, String[] p, int[] r) {
        web.evaluateJavascript("syncAll()", null);
    }

    @JavascriptInterface
    public void pick(final int index, final String key, final String value) {
        if (!key.equals("arr") && !key.equals("dep")) return;
        runOnUiThread(() -> {
            Calendar c = Calendar.getInstance();
            try { c.setTime(new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm", Locale.US).parse(value)); }
            catch (Exception ignored) { }
            int now = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
            int theme = now >= 19 || now < 7 ? android.R.style.Theme_Material_Dialog_Alert
                    : android.R.style.Theme_Material_Light_Dialog_Alert;
            new DatePickerDialog(this, theme, (d, y, m, day) ->
                new TimePickerDialog(this, theme, (t, h, min) -> {
                    String v = String.format(Locale.US, "%04d-%02d-%02dT%02d:%02d", y, m + 1, day, h, min);
                    web.evaluateJavascript("picked(" + index + ",'" + key + "','" + v + "')", null);
                }, c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), true).show(),
                c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show();
        });
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        String cal = "android.permission.READ_CALENDAR", write = "android.permission.WRITE_CALENDAR";
        requestPermissions(android.os.Build.VERSION.SDK_INT >= 33
                ? new String[]{cal, write, "android.permission.POST_NOTIFICATIONS"} : new String[]{cal, write}, 1);
        try { UpdateJob.plan(this); } catch (Exception ignored) { }
        web = new WebView(this);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.addJavascriptInterface(this, "Android");
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onJsAlert(WebView v, String url, String msg, JsResult r) { return dialog(msg, r, false); }
            @Override
            public boolean onJsConfirm(WebView v, String url, String msg, JsResult r) { return dialog(msg, r, true); }
        });
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                open(r.getUrl());
                return true;
            }
        });
        getWindow().setStatusBarColor(0xFF1B2E44);
        getWindow().setNavigationBarColor(0xFF121A2C);
        setContentView(web);
        if (getIntent().getBooleanExtra("kur", false)) Installer.install(this);
        try (InputStream in = getAssets().open("index.html")) {
            String html = new Scanner(in, "UTF-8").useDelimiter("\\A").next();
            web.loadDataWithBaseURL("https://tatil.planlayici.app/", html, "text/html", "UTF-8", null);
        } catch (Exception e) {
            web.loadData("Sayfa yuklenemedi", "text/plain", "UTF-8");
        }
    }

    private boolean dialog(String msg, JsResult r, boolean ask) {
        int now = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        int theme = now >= 19 || now < 7 ? android.R.style.Theme_Material_Dialog_Alert
                : android.R.style.Theme_Material_Light_Dialog_Alert;
        android.app.AlertDialog.Builder b = new android.app.AlertDialog.Builder(this, theme)
                .setTitle("ROTA").setIcon(R.drawable.ic_launcher).setMessage(msg).setCancelable(false)
                .setPositiveButton("Tamam", (d, w) -> r.confirm());
        if (ask) b.setNegativeButton("Vazgeç", (d, w) -> r.cancel());
        b.show();
        return true;
    }

    private void open(Uri uri) {
        Intent i = new Intent(Intent.ACTION_VIEW, uri);
        try {
            if (uri.toString().contains("google.com/maps")) i.setPackage("com.google.android.apps.maps");
            startActivity(i);
        } catch (Exception e) {
            try { startActivity(new Intent(Intent.ACTION_VIEW, uri)); } catch (Exception ignored) { }
        }
    }

    @Override
    public void onBackPressed() {
        web.evaluateJavascript("back()", r -> { if (!"true".equals(r)) finish(); });
    }
}
