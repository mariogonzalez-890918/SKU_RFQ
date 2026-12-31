package com.grupomipan.gmperp;

import android.content.Context;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.database.Cursor;
import android.os.SystemClock;
import android.provider.MediaStore;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebView;
import android.widget.TextView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class MobileSmokeTest {
    private Context context() { return ApplicationProvider.getApplicationContext(); }
    private void noUpdatesDuringTest() {
        context().getSharedPreferences("gmp_updates", 0).edit().putLong("checked", System.currentTimeMillis()).commit();
    }

    @Test public void welcomeUsesTabletLandscapeAndPhoneRotation() throws Exception {
        noUpdatesDuringTest(); context().getSharedPreferences("gmp_mobile", 0).edit().clear().commit();
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            scenario.onActivity(activity -> {
                assertOrientationPolicy(activity);
                assertTrue(hasText(activity.getWindow().getDecorView(), "Conectar con GMP"));
                activity.showConnections();
            });
            screenshot("conexion");
        }
    }

    @Test public void connectsAndSavesExcelFromBlobWithoutChrome() throws Exception {
        noUpdatesDuringTest();
        try (FakeErp server = new FakeErp()) {
            context().getSharedPreferences("gmp_mobile", 0).edit().putBoolean("configured", true).putString("mode", "local")
                .putString("local", "http://127.0.0.1:" + server.port() + "/").commit();
            String filename = "GMP_PRUEBA_" + System.currentTimeMillis() + ".xlsx";
            try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
                waitFor(() -> evaluate(scenario, "document.title").equals("\"ERP de prueba\""), 15000);
                waitFor(() -> evaluate(scenario, "Boolean(window.__gmpDownloads)").equals("true"), 5000);
                evaluate(scenario, "(()=>{const u=URL.createObjectURL(new Blob(['reporte de prueba'],{type:'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet'}));const a=document.createElement('a');a.href=u;a.download='" + filename + "';document.body.append(a);a.click();URL.revokeObjectURL(u);return true})()");
                waitFor(() -> reportExists(filename), 15000);
                scenario.onActivity(MobileSmokeTest::assertOrientationPolicy);
                screenshot("descarga-excel");
            } finally {
                context().getContentResolver().delete(MediaStore.Downloads.EXTERNAL_CONTENT_URI, MediaStore.Downloads.DISPLAY_NAME + "=?", new String[]{filename});
            }
        }
    }

    private boolean reportExists(String filename) {
        try (Cursor cursor = context().getContentResolver().query(MediaStore.Downloads.EXTERNAL_CONTENT_URI, new String[]{MediaStore.Downloads._ID},
                MediaStore.Downloads.DISPLAY_NAME + "=? AND " + MediaStore.Downloads.IS_PENDING + "=0", new String[]{filename}, null)) {
            return cursor != null && cursor.moveToFirst();
        }
    }
    private static void assertOrientationPolicy(MainActivity activity) {
        boolean tablet = activity.getResources().getConfiguration().smallestScreenWidthDp >= 600;
        assertEquals(tablet ? ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE : ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, activity.getRequestedOrientation());
    }
    private void screenshot(String name) throws Exception {
        android.graphics.Bitmap bitmap = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().getUiAutomation().takeScreenshot();
        if (bitmap != null) try (java.io.FileOutputStream file = new java.io.FileOutputStream(new java.io.File(context().getExternalFilesDir(null), name + ".png"))) {
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, file);
        }
    }
    private static boolean hasText(View view, String value) {
        if (view instanceof TextView && ((TextView) view).getText().toString().equals(value)) return true;
        if (view instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) if (hasText(((ViewGroup) view).getChildAt(i), value)) return true;
        return false;
    }
    private static WebView findBrowser(View view) {
        if (view instanceof WebView) return (WebView) view;
        if (view instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) { WebView web = findBrowser(((ViewGroup) view).getChildAt(i)); if (web != null) return web; }
        return null;
    }
    private static String evaluate(ActivityScenario<MainActivity> scenario, String script) throws Exception {
        AtomicReference<String> value = new AtomicReference<>(""); CountDownLatch done = new CountDownLatch(1);
        scenario.onActivity(activity -> { WebView web = findBrowser(activity.getWindow().getDecorView());
            if (web == null) done.countDown(); else web.evaluateJavascript(script, result -> { value.set(result); done.countDown(); }); });
        done.await(3, TimeUnit.SECONDS); return value.get();
    }
    private interface Check { boolean run() throws Exception; }
    private static void waitFor(Check check, long timeout) throws Exception {
        long start = SystemClock.elapsedRealtime(); while (SystemClock.elapsedRealtime() - start < timeout) { if (check.run()) return; SystemClock.sleep(150); } fail("La aplicación no completó la operación a tiempo.");
    }
    private static final class FakeErp implements AutoCloseable {
        private final ServerSocket socket;
        private final Thread worker;
        FakeErp() throws Exception {
            socket = new ServerSocket(0);
            worker = new Thread(() -> {
                while (!socket.isClosed()) try (Socket client = socket.accept()) {
                    BufferedReader input = new BufferedReader(new InputStreamReader(client.getInputStream(), StandardCharsets.UTF_8));
                    String request = input.readLine(), line;
                    while ((line = input.readLine()) != null && !line.isEmpty()) { /* Headers. */ }
                    boolean version = request != null && request.contains("/api/version");
                    String data = version ? "{\"titulo\":\"GMP ERP\",\"version\":\"3.4.0\"}" : "<!doctype html><html lang='es'><meta name='viewport' content='width=device-width,initial-scale=1'><title>ERP de prueba</title><body><h1>Prueba GMP</h1></body></html>";
                    byte[] body = data.getBytes(StandardCharsets.UTF_8);
                    String headers = "HTTP/1.1 200 OK\r\nContent-Type: " + (version ? "application/json" : "text/html; charset=utf-8") + "\r\nContent-Length: " + body.length + "\r\nConnection: close\r\n\r\n";
                    client.getOutputStream().write(headers.getBytes(StandardCharsets.UTF_8)); client.getOutputStream().write(body); client.getOutputStream().flush();
                } catch (Exception ignored) { /* Closing test server. */ }
            }); worker.setDaemon(true); worker.start();
        }
        int port() { return socket.getLocalPort(); }
        @Override public void close() throws Exception { socket.close(); worker.join(2000); }
    }
}
