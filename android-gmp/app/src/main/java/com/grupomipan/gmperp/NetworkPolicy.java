package com.grupomipan.gmperp;

import java.net.URI;
import java.util.Locale;

final class NetworkPolicy {
    static final String LOCAL = "http://192.178.0.220:8080/";
    static final String ZERO_TIER = "http://10.82.173.226:8080/";
    static final String REPOSITORY = "mariogonzalez-890918/SKU_RFQ";
    static final String UPDATE = "https://github.com/" + REPOSITORY + "/releases/download/android-latest/update.json";

    static String normalize(String value) {
        try {
            String text = value.trim();
            if (!text.contains("://")) text = "http://" + text;
            URI uri = new URI(text);
            String scheme = uri.getScheme().toLowerCase(Locale.ROOT);
            if (!(scheme.equals("http") || scheme.equals("https")) || uri.getHost() == null || uri.getUserInfo() != null
                || uri.getQuery() != null || uri.getFragment() != null || uri.getPort() == 0 || uri.getPort() > 65535
                || !(uri.getPath() == null || uri.getPath().isEmpty() || uri.getPath().equals("/")))
                throw new IllegalArgumentException();
            return new URI(scheme, null, uri.getHost().toLowerCase(Locale.ROOT), uri.getPort(), "/", null, null).toString();
        } catch (Exception error) {
            throw new IllegalArgumentException("Escribe una dirección de servidor válida, por ejemplo 192.178.0.220:8080.");
        }
    }

    static boolean sameOrigin(String base, String candidate) {
        try {
            URI a = new URI(base), b = new URI(candidate);
            return b.getUserInfo() == null && a.getScheme().equalsIgnoreCase(b.getScheme())
                && a.getHost().equalsIgnoreCase(b.getHost()) && port(a) == port(b);
        } catch (Exception ignored) { return false; }
    }
    private static int port(URI uri) { return uri.getPort() != -1 ? uri.getPort() : "https".equalsIgnoreCase(uri.getScheme()) ? 443 : 80; }
    static boolean updateUrl(String value) {
        try {
            URI uri = new URI(value);
            return "https".equals(uri.getScheme()) && "github.com".equals(uri.getHost()) && uri.getUserInfo() == null
                && uri.getPath().startsWith("/" + REPOSITORY + "/releases/download/android-v")
                && uri.getPath().endsWith(".apk");
        } catch (Exception ignored) { return false; }
    }
    static String fileName(String supplied, String mime) {
        String name = supplied == null ? "" : supplied.replaceAll("[\\p{Cntrl}\\\\/:*?\"<>|]", "_").replaceAll("^[. ]+", "").trim();
        if (name.length() > 140) name = name.substring(0, 140);
        String lower = name.toLowerCase(Locale.ROOT);
        if (lower.matches(".*\\.(pdf|xlsx|xls|csv|xml|txt|zip)$")) return name;
        if (!name.isEmpty() && lower.matches(".*\\.[a-z0-9]{1,6}$")) throw new IllegalArgumentException("Este tipo de archivo no se descarga desde el ERP.");
        String extension = mime != null && mime.contains("pdf") ? ".pdf" : mime != null && mime.contains("spreadsheet") ? ".xlsx"
            : mime != null && mime.contains("csv") ? ".csv" : mime != null && mime.contains("xml") ? ".xml" : mime != null && mime.contains("zip") ? ".zip" : ".txt";
        return (name.isEmpty() ? "Reporte GMP" : name) + extension;
    }
    private NetworkPolicy() {}
}
