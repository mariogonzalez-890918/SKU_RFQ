package com.grupomipan.gmperp;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.ContentValues;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.net.http.SslError;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.print.PrintManager;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.DownloadListener;
import android.webkit.JavascriptInterface;
import android.webkit.SslErrorHandler;
import android.webkit.URLUtil;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ProgressBar;
import android.widget.RadioGroup;
import android.widget.RadioButton;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import org.json.JSONObject;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Native connection controls around the existing, permission-aware ERP. */
public class MainActivity extends Activity {
    static final int RED = Color.rgb(167, 26, 46);
    private static final int FILE_REQUEST = 101;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newFixedThreadPool(3);
    private SharedPreferences preferences;
    private LinearLayout root, content;
    private TextView status;
    private ProgressBar progress;
    private WebView browser;
    private String origin = "";
    private int connectionAttempt;
    private boolean connecting;
    private ValueCallback<Uri[]> fileCallback;
    private AppUpdater updater;
    private final Map<String, BlobTicket> blobs = new HashMap<>();

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        if (getResources().getConfiguration().smallestScreenWidthDp >= 600)
            setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
        preferences = getSharedPreferences("gmp_mobile", MODE_PRIVATE);
        createShell();
        updater = new AppUpdater(this);
        if (!preferences.getBoolean("configured", false)) {
            showWelcome();
        } else connect();
        updater.check(false);
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
    private LinearLayout column() { LinearLayout v = new LinearLayout(this); v.setOrientation(LinearLayout.VERTICAL); return v; }
    private TextView text(String label, int size, int color) {
        TextView v = new TextView(this); v.setText(label); v.setTextSize(size); v.setTextColor(color); return v;
    }
    private Button button(String label, Runnable action) {
        Button v = new Button(this); v.setText(label); v.setAllCaps(false); v.setTextSize(15);
        v.setMinHeight(dp(48)); v.setOnClickListener(w -> action.run()); return v;
    }
    private void createShell() {
        root = column(); root.setBackgroundColor(Color.rgb(243, 244, 246));
        LinearLayout toolbar = new LinearLayout(this); toolbar.setGravity(Gravity.CENTER_VERTICAL);
        toolbar.setPadding(dp(10), dp(4), dp(8), dp(4)); toolbar.setBackgroundColor(RED);
        ImageView logo = new ImageView(this); logo.setImageResource(com.grupomipan.gmperp.R.drawable.gmp_logo);
        logo.setContentDescription("Grupo Mi Pan");
        toolbar.addView(logo, new LinearLayout.LayoutParams(dp(34), dp(34)));
        TextView title = text("  GMP ERP", 19, Color.WHITE); title.setTypeface(null, Typeface.BOLD);
        toolbar.addView(title, new LinearLayout.LayoutParams(0, dp(44), 1)); title.setGravity(Gravity.CENTER_VERTICAL);
        Button menu = button("Menú", () -> showMenu(toolbar)); menu.setContentDescription("Menú de la aplicación");
        toolbar.addView(menu, new LinearLayout.LayoutParams(dp(90), dp(48)));
        root.addView(toolbar);
        status = text("GMP Android · " + BuildConfig.VERSION_NAME, 12, Color.rgb(55, 65, 81));
        status.setPadding(dp(12), dp(6), dp(12), dp(6)); status.setOnClickListener(v -> showConnections()); root.addView(status);
        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100); root.addView(progress, new LinearLayout.LayoutParams(-1, dp(3)));
        content = column(); root.addView(content, new LinearLayout.LayoutParams(-1, 0, 1)); setContentView(root);
    }

    private void showMenu(View anchor) {
        PopupMenu menu = new PopupMenu(this, anchor);
        String[] labels = {"Inicio", "Conexión local / ZeroTier", "Volver a cargar", "Buscar actualización", "Acerca de GMP"};
        for (int i = 0; i < labels.length; i++) menu.getMenu().add(0, i, i, labels[i]);
        menu.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case 0: if (browser != null && !origin.isEmpty()) browser.loadUrl(origin); else connect(); break;
                case 1: showConnections(); break;
                case 2: if (browser != null) browser.reload(); else connect(); break;
                case 3: updater.check(true); break;
                case 4: new AlertDialog.Builder(this).setTitle("GMP ERP para Android")
                    .setMessage("Versión " + BuildConfig.VERSION_NAME + " (" + BuildConfig.VERSION_CODE + ")\nGrupo Mi Pan\n\nAcceso a tu ERP por red local o ZeroTier. Las mejoras del ERP se reciben desde el servidor. Las nuevas APK se consultan en GitHub.")
                    .setPositiveButton("Cerrar", null).show(); break;
                default: break;
            }
            return true;
        }); menu.show();
    }

    private void showWelcome() {
        content.removeAllViews(); progress.setVisibility(View.GONE);
        LinearLayout card = column(); card.setPadding(dp(24), dp(28), dp(24), dp(24));
        TextView title = text("Bienvenido a GMP", 26, RED); title.setTypeface(null, Typeface.BOLD); card.addView(title);
        TextView info = text("Requisiciones, autorizaciones y reportes desde tu tablet o celular.\n\nElige la conexión al servidor y entra con tu usuario habitual.", 17, Color.DKGRAY);
        info.setPadding(0, dp(18), 0, dp(24)); card.addView(info);
        card.addView(button("Conectar con GMP", this::showConnections)); content.addView(card);
    }

    void showConnections() {
        ScrollView scroll = new ScrollView(this); LinearLayout form = column(); form.setPadding(dp(22), dp(8), dp(22), dp(12)); scroll.addView(form);
        TextView guide = text("Automático busca primero la red local y después ZeroTier. Fuera de la empresa, activa ZeroTier en el dispositivo.", 15, Color.DKGRAY); form.addView(guide);
        RadioGroup mode = new RadioGroup(this); String selected = preferences.getString("mode", "auto");
        String[] names = {"Automático", "Solo red local", "Solo ZeroTier"}, values = {"auto", "local", "zero"};
        for (int i = 0; i < names.length; i++) { RadioButton r = new RadioButton(this); r.setId(View.generateViewId()); r.setText(names[i]); mode.addView(r); if (values[i].equals(selected)) mode.check(r.getId()); }
        form.addView(mode);
        form.addView(text("Servidor de red local", 14, Color.DKGRAY));
        EditText local = new EditText(this); local.setSingleLine(); local.setText(preferences.getString("local", NetworkPolicy.LOCAL)); local.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI); form.addView(local);
        form.addView(text("Servidor de ZeroTier", 14, Color.DKGRAY));
        EditText zero = new EditText(this); zero.setSingleLine(); zero.setText(preferences.getString("zero", NetworkPolicy.ZERO_TIER)); zero.setInputType(local.getInputType()); form.addView(zero);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Conexión a GMP").setView(scroll)
            .setNegativeButton("Cancelar", null).setPositiveButton("Guardar y conectar", null).create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            try {
                String a = NetworkPolicy.normalize(local.getText().toString()), b = NetworkPolicy.normalize(zero.getText().toString());
                int chosen = Math.max(0, mode.indexOfChild(mode.findViewById(mode.getCheckedRadioButtonId())));
                preferences.edit().putString("local", a).putString("zero", b).putString("mode", values[chosen]).putBoolean("configured", true).apply();
                dialog.dismiss(); connect();
            } catch (IllegalArgumentException error) { local.setError(error.getMessage()); }
        })); dialog.show();
    }

    private void connect() {
        int attempt = ++connectionAttempt; connecting = true;
        status.setText("Buscando servidor GMP…"); progress.setVisibility(View.VISIBLE); progress.setIndeterminate(true);
        io.execute(() -> {
            String mode = preferences.getString("mode", "auto"), found = "", version = "";
            String a = preferences.getString("local", NetworkPolicy.LOCAL), b = preferences.getString("zero", NetworkPolicy.ZERO_TIER);
            String[] candidates = mode.equals("local") ? new String[]{a} : mode.equals("zero") ? new String[]{b} : new String[]{a, b};
            for (String candidate : candidates) {
                try {
                    HttpURLConnection connection = (HttpURLConnection) new URL(candidate + "api/version").openConnection();
                    connection.setConnectTimeout(3500); connection.setReadTimeout(3500); connection.setInstanceFollowRedirects(false);
                    try {
                        if (connection.getResponseCode() == 200) {
                            JSONObject data = new JSONObject(new String(readLimited(connection.getInputStream(), 32768), StandardCharsets.UTF_8));
                            String name = data.optString("titulo", data.optString("name", data.optString("app", data.optString("title", ""))));
                            if (name.toUpperCase(java.util.Locale.ROOT).contains("GMP") && data.optString("version").matches("[0-9]+\\.[0-9]+\\.[0-9]+.*")) {
                                found = candidate; version = data.optString("version"); break;
                            }
                        }
                    } finally { connection.disconnect(); }
                } catch (Exception ignored) { /* Try the next explicitly configured server. */ }
            }
            final String target = found, serverVersion = version;
            main.post(() -> {
                if (isFinishing() || attempt != connectionAttempt) return;
                connecting = false; progress.setIndeterminate(false);
                if (target.isEmpty()) { offline(); return; }
                origin = target;
                status.setText((target.equals(a) ? "Local" : "ZeroTier") + " · " + Uri.parse(target).getAuthority() + " · ERP " + serverVersion);
                if (browser != null) { content.removeView(browser); browser.destroy(); }
                browser = createBrowser(false, null); content.removeAllViews(); content.addView(browser, new LinearLayout.LayoutParams(-1, -1)); browser.loadUrl(origin);
            });
        });
    }

    private void offline() {
        if (browser != null) { browser.stopLoading(); browser.destroy(); browser = null; }
        progress.setVisibility(View.GONE); status.setText("Sin conexión al servidor"); content.removeAllViews();
        LinearLayout card = column(); card.setPadding(dp(24), dp(28), dp(24), dp(24));
        card.addView(text("No encontramos el servidor GMP", 23, RED));
        TextView info = text("En la empresa, conecta el equipo al Wi-Fi local. Fuera de ella, activa ZeroTier. El ERP debe estar abierto en el servidor.\n\nPuedes cambiar las direcciones en Conexión.", 17, Color.DKGRAY);
        info.setPadding(0, dp(16), 0, dp(18)); card.addView(info);
        card.addView(button("Volver a intentar", this::connect)); card.addView(button("Conexión local / ZeroTier", this::showConnections)); content.addView(card);
    }

    @android.annotation.SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    private WebView createBrowser(boolean popup, Dialog owner) {
        WebView web = new WebView(this); web.setBackgroundColor(Color.WHITE);
        WebSettings settings = web.getSettings(); settings.setJavaScriptEnabled(true); settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(false); settings.setAllowContentAccess(false); settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setSupportMultipleWindows(true); settings.setJavaScriptCanOpenWindowsAutomatically(false);
        settings.setLoadWithOverviewMode(true); settings.setUseWideViewPort(true); settings.setBuiltInZoomControls(true); settings.setDisplayZoomControls(false);
        settings.setUserAgentString(settings.getUserAgentString() + " GMPAndroid/" + BuildConfig.VERSION_NAME);
        CookieManager.getInstance().setAcceptCookie(true); CookieManager.getInstance().setAcceptThirdPartyCookies(web, false);
        web.addJavascriptInterface(new Bridge(web), "GmpAndroid");
        web.setDownloadListener((url, agent, disposition, mime, length) -> download(web, url, disposition, mime));
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                String url = request.getUrl().toString();
                if (NetworkPolicy.sameOrigin(origin, url)) return false;
                if (request.isForMainFrame() && request.hasGesture() && (url.startsWith("https://") || url.startsWith("mailto:") || url.startsWith("tel:"))) {
                    try { startActivity(new Intent(Intent.ACTION_VIEW, request.getUrl())); } catch (Exception ignored) { toast("No hay una aplicación para abrir este enlace."); }
                }
                return true;
            }
            @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                String url = request.getUrl().toString();
                if (NetworkPolicy.sameOrigin(origin, url) || url.startsWith("data:") || url.startsWith("blob:")) return null;
                return new WebResourceResponse("text/plain", "UTF-8", 403, "Blocked", new HashMap<>(), new ByteArrayInputStream(new byte[0]));
            }
            @Override public void onReceivedSslError(WebView view, SslErrorHandler handler, SslError error) { handler.cancel(); toast("El certificado del servidor no es válido."); }
            @Override public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                if (request.isForMainFrame() && !popup && view == browser && !connecting) {
                    status.setText("Se interrumpió la conexión · Menú para reconectar");
                    toast("No se pudo abrir la página. Revisa la conexión en Menú.");
                }
            }
            @Override public void onPageFinished(WebView view, String url) {
                CookieManager.getInstance().flush();
                if (!trusted(view)) return;
                view.evaluateJavascript("window.print=function(){GmpAndroid.printDocument()};if(!window.__gmpDownloads){window.__gmpDownloads=true;document.addEventListener('click',function(e){const a=e.target.closest&&e.target.closest('a[download]');if(!a)return;const u=a.href,n=a.download;if(u.startsWith('blob:')){e.preventDefault();fetch(u).then(r=>r.blob()).then(b=>{if(b.size>33554432)throw Error();const copy=URL.createObjectURL(b);GmpAndroid.downloadFile(copy,n,b.type)}).catch(()=>alert('No se pudo guardar el reporte.'));}else if(u.startsWith(location.origin+'/')){e.preventDefault();GmpAndroid.downloadFile(u,n,'');}},true);}", null);
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public void onProgressChanged(WebView view, int value) {
                if (!popup) { progress.setVisibility(value < 100 ? View.VISIBLE : View.GONE); progress.setProgress(value); }
            }
            @Override public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback, FileChooserParams params) {
                if (!trusted(view)) return false;
                if (fileCallback != null) fileCallback.onReceiveValue(null); fileCallback = callback;
                try { startActivityForResult(params.createIntent(), FILE_REQUEST); return true; }
                catch (Exception error) { fileCallback = null; callback.onReceiveValue(null); toast("No se pudo abrir el selector de archivos."); return false; }
            }
            @Override public boolean onCreateWindow(WebView view, boolean isDialog, boolean isUserGesture, android.os.Message resultMsg) {
                if (!isUserGesture || !trusted(view)) return false;
                Dialog dialog = new Dialog(MainActivity.this, android.R.style.Theme_Material_Light_NoActionBar);
                LinearLayout layout = column(), bar = new LinearLayout(MainActivity.this); bar.setGravity(Gravity.CENTER_VERTICAL);
                WebView preview = createBrowser(true, dialog);
                bar.addView(button("Cerrar", dialog::dismiss), new LinearLayout.LayoutParams(0, dp(52), 1));
                bar.addView(button("Imprimir / PDF", () -> print(preview)), new LinearLayout.LayoutParams(0, dp(52), 1));
                layout.addView(bar); layout.addView(preview, new LinearLayout.LayoutParams(-1, 0, 1)); dialog.setContentView(layout);
                dialog.setOnDismissListener(d -> { preview.stopLoading(); preview.destroy(); }); dialog.show();
                if (dialog.getWindow() != null) dialog.getWindow().setLayout(-1, -1);
                ((WebView.WebViewTransport) resultMsg.obj).setWebView(preview); resultMsg.sendToTarget(); return true;
            }
            @Override public void onCloseWindow(WebView view) { if (owner != null) owner.dismiss(); }
        });
        return web;
    }

    private boolean trusted(WebView web) { return NetworkPolicy.sameOrigin(origin, web.getUrl() == null ? "" : web.getUrl()); }
    private void print(WebView web) {
        if (!trusted(web)) return;
        PrintManager manager = (PrintManager) getSystemService(PRINT_SERVICE);
        manager.print("GMP ERP", web.createPrintDocumentAdapter("GMP ERP"), null);
    }
    private final class Bridge {
        private final WebView web;
        Bridge(WebView web) { this.web = web; }
        @JavascriptInterface public void printDocument() { main.post(() -> print(web)); }
        @JavascriptInterface public void downloadFile(String url, String name, String mime) {
            main.post(() -> downloadNamed(web, url, name, mime));
        }
        @JavascriptInterface public void saveBlob(String nonce, String encoded) {
            main.post(() -> {
                BlobTicket ticket = blobs.remove(nonce);
                if (ticket == null || ticket.web != web || !trusted(web) || SystemClock.elapsedRealtime() - ticket.created > 60000) return;
                io.execute(() -> {
                    try {
                        if (encoded.length() > 45 * 1024 * 1024) throw new IllegalArgumentException("El reporte supera los 32 MB.");
                        byte[] data = android.util.Base64.decode(encoded, android.util.Base64.DEFAULT);
                        if (data.length > 32 * 1024 * 1024) throw new IllegalArgumentException("El reporte supera los 32 MB.");
                        saveReport(ticket.name, ticket.mime, data);
                    } catch (Exception error) { main.post(() -> toast("No se pudo guardar el reporte. Inténtalo de nuevo.")); }
                });
            });
        }
    }
    private static final class BlobTicket {
        final WebView web; final String name, mime; final long created = SystemClock.elapsedRealtime();
        BlobTicket(WebView web, String name, String mime) { this.web = web; this.name = name; this.mime = mime; }
    }
    private void download(WebView web, String url, String disposition, String mime) {
        downloadNamed(web, url, URLUtil.guessFileName(url, disposition, mime), mime);
    }
    private void downloadNamed(WebView web, String url, String supplied, String mime) {
        if (!trusted(web)) return;
        final String name;
        try { name = NetworkPolicy.fileName(supplied, mime); }
        catch (IllegalArgumentException error) { toast(error.getMessage()); return; }
        toast("Descargando " + name + "…");
        if (url.startsWith("blob:" + origin.substring(0, origin.length() - 1) + "/")) {
            blobs.entrySet().removeIf(e -> SystemClock.elapsedRealtime() - e.getValue().created > 60000);
            String nonce = UUID.randomUUID().toString(); blobs.put(nonce, new BlobTicket(web, name, mime));
            String script = "(async()=>{try{const u=" + JSONObject.quote(url) + ";const b=await(await fetch(u)).blob();URL.revokeObjectURL(u);if(b.size>33554432)throw Error();const r=new FileReader();r.onload=()=>GmpAndroid.saveBlob(" + JSONObject.quote(nonce) + ",String(r.result).split(',')[1]);r.readAsDataURL(b)}catch(e){console.error('No se pudo descargar el reporte')}})()";
            web.evaluateJavascript(script, null); return;
        }
        if (!NetworkPolicy.sameOrigin(origin, url)) { toast("La descarga debe pertenecer al servidor GMP."); return; }
        String cookie = CookieManager.getInstance().getCookie(url); String base = origin;
        io.execute(() -> {
            try {
                HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
                connection.setConnectTimeout(15000); connection.setReadTimeout(60000); connection.setInstanceFollowRedirects(false);
                if (cookie != null && NetworkPolicy.sameOrigin(base, url)) connection.setRequestProperty("Cookie", cookie);
                try {
                    if (connection.getResponseCode() != 200) throw new IllegalStateException("No se recibió el reporte.");
                    saveReport(name, mime, readLimited(connection.getInputStream(), 32 * 1024 * 1024));
                } finally { connection.disconnect(); }
            } catch (Exception error) { main.post(() -> toast("No se pudo descargar el reporte. Revisa tu sesión e inténtalo de nuevo.")); }
        });
    }
    private void saveReport(String name, String mime, byte[] data) throws Exception {
        String inferred = android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substring(name.lastIndexOf('.') + 1).toLowerCase(java.util.Locale.ROOT));
        final String contentType = mime == null || mime.isEmpty() || mime.equals("application/octet-stream") ? inferred == null ? "application/octet-stream" : inferred : mime;
        ContentValues values = new ContentValues(); values.put(MediaStore.Downloads.DISPLAY_NAME, name);
        values.put(MediaStore.Downloads.MIME_TYPE, contentType);
        values.put(MediaStore.Downloads.RELATIVE_PATH, "Download/GMP"); values.put(MediaStore.Downloads.IS_PENDING, 1);
        Uri uri = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
        if (uri == null) throw new IllegalStateException("No hay espacio disponible.");
        try {
            try (OutputStream output = getContentResolver().openOutputStream(uri)) { if (output == null) throw new IllegalStateException(); output.write(data); }
            ContentValues ready = new ContentValues(); ready.put(MediaStore.Downloads.IS_PENDING, 0); getContentResolver().update(uri, ready, null, null);
            main.post(() -> new AlertDialog.Builder(this).setTitle("Reporte guardado").setMessage(name + "\n\nDisponible en Descargas / GMP.")
                .setNegativeButton("Cerrar", null).setPositiveButton("Abrir", (d, w) -> {
                    try { startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(uri, contentType).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)); }
                    catch (Exception ignored) { toast("El archivo está en Descargas / GMP. Instala una aplicación para abrir este formato."); }
                }).show());
        } catch (Exception error) { getContentResolver().delete(uri, null, null); throw error; }
    }

    static byte[] readLimited(InputStream input, int limit) throws Exception {
        try (InputStream source = input; ByteArrayOutputStream data = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[16384]; int read;
            while ((read = source.read(buffer)) != -1) { if (data.size() + read > limit) throw new IllegalArgumentException("El archivo es demasiado grande."); data.write(buffer, 0, read); }
            return data.toByteArray();
        }
    }
    void toast(String message) { Toast.makeText(this, message, Toast.LENGTH_LONG).show(); }
    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == FILE_REQUEST && fileCallback != null) {
            fileCallback.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(resultCode, data)); fileCallback = null;
        }
    }
    @Override protected void onResume() { super.onResume(); if (updater != null) { updater.resumeInstall(); updater.check(false); } }
    @Override public void onBackPressed() { if (browser != null && browser.canGoBack()) browser.goBack(); else super.onBackPressed(); }
    @Override protected void onDestroy() {
        connectionAttempt++; if (fileCallback != null) fileCallback.onReceiveValue(null);
        if (browser != null) { browser.stopLoading(); browser.destroy(); }
        io.shutdownNow(); super.onDestroy();
    }
}
