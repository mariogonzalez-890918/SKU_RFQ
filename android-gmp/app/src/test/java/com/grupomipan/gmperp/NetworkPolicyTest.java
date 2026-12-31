package com.grupomipan.gmperp;
import org.junit.Test;
import static org.junit.Assert.*;

public class NetworkPolicyTest {
    @Test public void confirmedAddressesArePreserved() {
        assertEquals(NetworkPolicy.LOCAL, NetworkPolicy.normalize("192.178.0.220:8080"));
        assertEquals(NetworkPolicy.ZERO_TIER, NetworkPolicy.normalize("10.82.173.226:8080"));
    }
    @Test public void cookiesNeverCrossOrigins() {
        assertTrue(NetworkPolicy.sameOrigin(NetworkPolicy.LOCAL, NetworkPolicy.LOCAL + "api/requisiciones/1"));
        assertFalse(NetworkPolicy.sameOrigin(NetworkPolicy.LOCAL, NetworkPolicy.ZERO_TIER));
        assertFalse(NetworkPolicy.sameOrigin(NetworkPolicy.LOCAL, "http://192.178.0.220:8081/"));
        assertFalse(NetworkPolicy.sameOrigin(NetworkPolicy.LOCAL, "https://192.178.0.220:8080/"));
        assertFalse(NetworkPolicy.sameOrigin(NetworkPolicy.LOCAL, "http://192.178.0.220:8080@evil.example/"));
    }
    @Test public void unsafeServerAddressesAreRejected() {
        for (String address : new String[]{"file:///etc/passwd", "javascript:alert(1)", "http://user:pass@example.test/", "http://localhost:0/", "http://localhost/?token=1"}) {
            try { NetworkPolicy.normalize(address); fail(address); } catch (IllegalArgumentException expected) {}
        }
    }
    @Test public void onlyTheOwnedReleaseCanSupplyAnUpdate() {
        assertTrue(NetworkPolicy.updateUrl("https://github.com/mariogonzalez-890918/SKU_RFQ/releases/download/android-v3.4.0-b340001/GMP_ERP_Android.apk"));
        assertFalse(NetworkPolicy.updateUrl("http://github.com/mariogonzalez-890918/SKU_RFQ/releases/download/android-v1/x.apk"));
        assertFalse(NetworkPolicy.updateUrl("https://evil.example/app.apk"));
        assertFalse(NetworkPolicy.updateUrl("https://github.com/other/repo/releases/download/android-v1/x.apk"));
    }
    @Test public void exportedNamesStayFilesAndNotPrograms() {
        assertEquals("_.._reporte.pdf", NetworkPolicy.fileName("../../reporte.pdf", "application/pdf"));
        assertEquals("Reporte GMP.xlsx", NetworkPolicy.fileName("", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"));
        try { NetworkPolicy.fileName("actualizador.apk", "application/vnd.android.package-archive"); fail(); } catch (IllegalArgumentException expected) {}
    }
}
