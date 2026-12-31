package com.grupomipan.gmperp;

import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import androidx.core.content.FileProvider;
import org.json.JSONObject;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Only installs newer APKs signed by the same persistent GMP release key. */
final class AppUpdater {
    private final MainActivity activity;
    private final SharedPreferences preferences;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private boolean checking;
    private File pending;
    private boolean waitingForPermission;

    AppUpdater(MainActivity activity) {
        this.activity = activity;
        preferences = activity.getSharedPreferences("gmp_updates", 0);
    }

    void check(boolean manual) {
        if (checking) { if (manual) activity.toast("La revisión de actualizaciones ya está en curso."); return; }
        if (!manual && System.currentTimeMillis() - preferences.getLong("checked", 0) < 15 * 60 * 1000L) return;
        checking = true;
        if (manual) activity.toast("Buscando actualización de GMP…");
        worker.execute(() -> {
            try {
                HttpURLConnection connection = https(NetworkPolicy.UPDATE);
                JSONObject info;
                try {
                    if (connection.getResponseCode() == 404) { main.post(() -> { if (manual) activity.toast("Aún no hay una actualización publicada."); }); return; }
                    if (connection.getResponseCode() != 200) throw new IllegalStateException("GitHub no está disponible.");
                    info = new JSONObject(new String(MainActivity.readLimited(connection.getInputStream(), 32768), StandardCharsets.UTF_8));
                } finally { connection.disconnect(); }
                preferences.edit().putLong("checked", System.currentTimeMillis()).apply();
                int code = info.getInt("versionCode");
                if (code <= BuildConfig.VERSION_CODE) {
                    if (manual) main.post(() -> activity.toast("Ya tienes la versión más reciente de la app.")); return;
                }
                if (!activity.getPackageName().equals(info.getString("packageName")) || !NetworkPolicy.updateUrl(info.getString("url"))
                    || !info.getString("sha256").matches("[a-fA-F0-9]{64}") || info.getLong("size") <= 0 || info.getLong("size") > 64 * 1024 * 1024)
                    throw new IllegalStateException("Información de actualización no válida.");
                if (!manual && preferences.getInt("offered", 0) >= code) return;
                File apk = download(info);
                verify(apk, code);
                main.post(() -> {
                    if (activity.isFinishing() || activity.isDestroyed()) return;
                    preferences.edit().putInt("offered", code).apply(); pending = apk;
                    new AlertDialog.Builder(activity).setTitle("GMP " + info.optString("versionName", "nueva versión"))
                        .setMessage("La actualización ya está descargada. Android te pedirá confirmar su instalación. Tus datos siguen guardados en el servidor.")
                        .setNegativeButton("Después", (d, w) -> pending = null)
                        .setPositiveButton("Instalar", (d, w) -> install()).show();
                });
            } catch (Exception error) {
                main.post(() -> { if (manual && !activity.isFinishing()) activity.toast("No se pudo comprobar la actualización. Revisa tu conexión a Internet."); });
            } finally { main.post(() -> checking = false); }
        });
    }

    private static HttpURLConnection https(String address) throws Exception {
        // Follow GitHub release redirects only through encrypted HTTPS. No ERP cookies or tokens.
        URL url = new URL(address);
        for (int i = 0; i < 6; i++) {
            if (!"https".equalsIgnoreCase(url.getProtocol()) || url.getUserInfo() != null) throw new IllegalArgumentException("Se requiere HTTPS.");
            HttpURLConnection connection = (HttpURLConnection) url.openConnection(); connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(15000); connection.setReadTimeout(60000);
            connection.setRequestProperty("User-Agent", "GMPAndroid/" + BuildConfig.VERSION_NAME);
            int code = connection.getResponseCode();
            if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                String location = connection.getHeaderField("Location"); connection.disconnect();
                if (location == null) throw new IllegalStateException("Redirección no válida."); url = new URL(url, location);
            } else return connection;
        }
        throw new IllegalStateException("Demasiadas redirecciones.");
    }

    private File download(JSONObject info) throws Exception {
        File folder = new File(activity.getCacheDir(), "updates");
        if (!folder.isDirectory() && !folder.mkdirs()) throw new IllegalStateException("No hay espacio disponible.");
        File target = new File(folder, "GMP-" + info.getInt("versionCode") + ".apk");
        File partial = new File(folder, "download.part");
        HttpURLConnection connection = https(info.getString("url"));
        MessageDigest sha = MessageDigest.getInstance("SHA-256"); long count = 0;
        try {
            if (connection.getResponseCode() != 200) throw new IllegalStateException("No se recibió la APK.");
            try (InputStream source = connection.getInputStream(); FileOutputStream output = new FileOutputStream(partial)) {
                byte[] buffer = new byte[32768]; int read;
                while ((read = source.read(buffer)) != -1) {
                    count += read; if (count > info.getLong("size")) throw new IllegalStateException("Tamaño no válido.");
                    output.write(buffer, 0, read); sha.update(buffer, 0, read);
                }
            }
            StringBuilder digest = new StringBuilder(); for (byte b : sha.digest()) digest.append(String.format(Locale.ROOT, "%02x", b & 255));
            if (count != info.getLong("size") || !digest.toString().equalsIgnoreCase(info.getString("sha256"))) throw new IllegalStateException("La descarga está incompleta.");
            if (target.exists() && !target.delete()) throw new IllegalStateException("No se pudo actualizar la descarga.");
            if (!partial.renameTo(target)) throw new IllegalStateException("No se pudo guardar la APK."); return target;
        } finally { connection.disconnect(); if (partial.exists()) partial.delete(); }
    }

    @SuppressWarnings("deprecation")
    private void verify(File apk, int code) throws Exception {
        PackageManager pm = activity.getPackageManager();
        PackageInfo update = pm.getPackageArchiveInfo(apk.getAbsolutePath(), PackageManager.GET_SIGNING_CERTIFICATES);
        PackageInfo installed = pm.getPackageInfo(activity.getPackageName(), PackageManager.GET_SIGNING_CERTIFICATES);
        if (update == null || !activity.getPackageName().equals(update.packageName) || update.getLongVersionCode() != code || update.signingInfo == null)
            throw new IllegalStateException("La APK no corresponde a GMP.");
        Signature[] expected = installed.signingInfo.getApkContentsSigners(), received = update.signingInfo.getApkContentsSigners();
        if (expected.length != received.length || expected.length == 0) throw new IllegalStateException("La firma no corresponde a GMP.");
        for (Signature signature : expected) if (!Arrays.asList(received).contains(signature)) throw new IllegalStateException("La firma no corresponde a GMP.");
    }

    private void install() {
        if (pending == null || !pending.isFile() || activity.isFinishing()) return;
        if (!activity.getPackageManager().canRequestPackageInstalls()) {
            waitingForPermission = true;
            new AlertDialog.Builder(activity).setTitle("Permitir actualizaciones de GMP")
                .setMessage("En la siguiente pantalla permite instalar aplicaciones desde GMP. Después vuelve aquí para confirmar la actualización.")
                .setNegativeButton("Después", (d, w) -> waitingForPermission = false)
                .setPositiveButton("Abrir ajustes", (d, w) -> activity.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + activity.getPackageName())))).show();
            return;
        }
        try {
            Uri file = FileProvider.getUriForFile(activity, activity.getPackageName() + ".files", pending);
            activity.startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(file, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)); pending = null;
        } catch (Exception error) { activity.toast("No se pudo abrir el instalador. Descarga la APK desde GitHub."); }
    }

    void resumeInstall() {
        if (waitingForPermission && pending != null && activity.getPackageManager().canRequestPackageInstalls()) { waitingForPermission = false; install(); }
    }
}
