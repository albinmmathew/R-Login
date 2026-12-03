package com.rlogin.rlogin;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Lightweight HTTP client with an in-memory per-host CookieJar and redirect support
 * for direct portal communication (Fedena Marksheets, Moodle Web Services & AJAX).
 */
public class PortalHttpClient {

    public static final String DEFAULT_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36";

    // host -> (cookieName -> cookieValue)
    private static final Map<String, Map<String, String>> COOKIE_JAR = new ConcurrentHashMap<>();

    public static class HttpResponse {
        public final int status;
        public final String body;
        public final String finalUrl;
        public final String contentType;

        public HttpResponse(int status, String body, String finalUrl, String contentType) {
            this.status = status;
            this.body = body;
            this.finalUrl = finalUrl;
            this.contentType = contentType;
        }
    }

    public static synchronized void clearCookiesForHost(String hostOrUrl) {
        if (hostOrUrl == null || hostOrUrl.trim().isEmpty()) {
            COOKIE_JAR.clear();
            return;
        }
        String host = extractHost(hostOrUrl);
        if (host != null) {
            COOKIE_JAR.remove(host.toLowerCase());
        } else {
            COOKIE_JAR.clear();
        }
    }

    public static synchronized void clearAllCookies() {
        COOKIE_JAR.clear();
    }

    public static synchronized String getCookieHeader(String urlStr) {
        String host = extractHost(urlStr);
        if (host == null) return "";
        Map<String, String> cookies = COOKIE_JAR.get(host.toLowerCase());
        if (cookies == null || cookies.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> e : cookies.entrySet()) {
            if (sb.length() > 0) sb.append("; ");
            sb.append(e.getKey()).append("=").append(e.getValue());
        }
        return sb.toString();
    }

    private static synchronized void storeSetCookies(String urlStr, List<String> setCookieHeaders) {
        if (setCookieHeaders == null || setCookieHeaders.isEmpty()) return;
        String host = extractHost(urlStr);
        if (host == null) return;
        Map<String, String> hostMap = COOKIE_JAR.computeIfAbsent(
                host.toLowerCase(), k -> new ConcurrentHashMap<>());
        for (String header : setCookieHeaders) {
            if (header == null) continue;
            int semi = header.indexOf(';');
            String pair = (semi >= 0 ? header.substring(0, semi) : header).trim();
            int eq = pair.indexOf('=');
            if (eq > 0) {
                String name = pair.substring(0, eq).trim();
                String value = pair.substring(eq + 1).trim();
                if (!name.isEmpty()) {
                    hostMap.put(name, value);
                }
            }
        }
    }

    private static String extractHost(String urlStr) {
        try {
            if (!urlStr.contains("://")) {
                return urlStr.split("/")[0].split(":")[0];
            }
            URI uri = URI.create(urlStr);
            return uri.getHost();
        } catch (Exception e) {
            return null;
        }
    }

    public static HttpResponse get(String urlStr, int timeoutMs) throws IOException {
        return request(urlStr, "GET", null, null, timeoutMs);
    }

    public static HttpResponse postForm(
            String urlStr, Map<String, String> fields, String referer, int timeoutMs) throws IOException {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> entry : fields.entrySet()) {
            if (sb.length() > 0) sb.append("&");
            sb.append(URLEncoder.encode(entry.getKey(), "UTF-8"));
            sb.append("=");
            sb.append(URLEncoder.encode(entry.getValue() != null ? entry.getValue() : "", "UTF-8"));
        }
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Content-Type", "application/x-www-form-urlencoded");
        if (referer != null && !referer.isEmpty()) {
            headers.put("Referer", referer);
        }
        return request(urlStr, "POST", headers, sb.toString(), timeoutMs);
    }

    public static HttpResponse postJson(String urlStr, String jsonBody, int timeoutMs) throws IOException {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Content-Type", "application/json");
        return request(urlStr, "POST", headers, jsonBody, timeoutMs);
    }

    public static HttpResponse request(
            String urlStr,
            String method,
            Map<String, String> extraHeaders,
            String body,
            int timeoutMs
    ) throws IOException {
        String currentUrl = urlStr;
        String currentMethod = method != null ? method : "GET";
        String currentBody = body;

        for (int redirectCount = 0; redirectCount < 6; redirectCount++) {
            HttpURLConnection conn = null;
            try {
                URL url = new URL(currentUrl);
                conn = (HttpURLConnection) url.openConnection();
                conn.setInstanceFollowRedirects(false);
                conn.setRequestMethod(currentMethod);
                conn.setConnectTimeout(timeoutMs);
                conn.setReadTimeout(timeoutMs);
                conn.setUseCaches(false);
                conn.setRequestProperty("User-Agent", DEFAULT_USER_AGENT);
                conn.setRequestProperty("Accept",
                        "text/html,application/xhtml+xml,application/xml;q=0.9,application/json,*/*;q=0.8");
                conn.setRequestProperty("Accept-Language", "en-US,en;q=0.9");

                String cookieHeader = getCookieHeader(currentUrl);
                if (!cookieHeader.isEmpty()) {
                    conn.setRequestProperty("Cookie", cookieHeader);
                }
                if (extraHeaders != null) {
                    for (Map.Entry<String, String> h : extraHeaders.entrySet()) {
                        conn.setRequestProperty(h.getKey(), h.getValue());
                    }
                }

                if ("POST".equalsIgnoreCase(currentMethod) && currentBody != null) {
                    conn.setDoOutput(true);
                    byte[] bytes = currentBody.getBytes(StandardCharsets.UTF_8);
                    try (OutputStream os = conn.getOutputStream()) {
                        os.write(bytes);
                        os.flush();
                    }
                }

                int status = conn.getResponseCode();
                captureResponseCookies(conn, currentUrl);

                if (status == HttpURLConnection.HTTP_MOVED_PERM
                        || status == HttpURLConnection.HTTP_MOVED_TEMP
                        || status == HttpURLConnection.HTTP_SEE_OTHER
                        || status == 307
                        || status == 308) {
                    String location = conn.getHeaderField("Location");
                    if (location == null || location.trim().isEmpty()) {
                        return new HttpResponse(status, "", currentUrl, conn.getContentType());
                    }
                    currentUrl = resolveUrl(location, currentUrl);
                    if (status != 307 && status != 308) {
                        currentMethod = "GET";
                        currentBody = null;
                    }
                    continue;
                }

                InputStream is = status >= 400 ? conn.getErrorStream() : conn.getInputStream();
                String text = readStreamAsUtf8(is);
                return new HttpResponse(status, text, currentUrl, conn.getContentType());
            } finally {
                if (conn != null) {
                    conn.disconnect();
                }
            }
        }
        throw new IOException("Too many redirects while connecting to portal.");
    }

    private static void captureResponseCookies(HttpURLConnection conn, String urlStr) {
        Map<String, List<String>> headerFields = conn.getHeaderFields();
        if (headerFields == null) return;
        List<String> cookies = new ArrayList<>();
        for (Map.Entry<String, List<String>> entry : headerFields.entrySet()) {
            if (entry.getKey() != null && entry.getKey().equalsIgnoreCase("Set-Cookie")
                    && entry.getValue() != null) {
                cookies.addAll(entry.getValue());
            }
        }
        storeSetCookies(urlStr, cookies);
    }

    public static String resolveUrl(String href, String baseUrl) {
        String trimmed = href != null ? href.trim() : "";
        if (trimmed.matches("(?i)^https?://.*")) {
            return trimmed;
        }
        try {
            URI base = URI.create(baseUrl);
            return base.resolve(trimmed).toString();
        } catch (Exception e) {
            return trimmed;
        }
    }

    public static String buildQueryUrl(String baseUrl, Map<String, String> params) {
        if (params == null || params.isEmpty()) return baseUrl;
        StringBuilder qs = new StringBuilder();
        for (Map.Entry<String, String> entry : params.entrySet()) {
            try {
                if (qs.length() > 0) qs.append("&");
                qs.append(URLEncoder.encode(entry.getKey(), "UTF-8"));
                qs.append("=");
                qs.append(URLEncoder.encode(entry.getValue() != null ? entry.getValue() : "", "UTF-8"));
            } catch (Exception ignored) {}
        }
        if (qs.length() == 0) return baseUrl;
        return baseUrl.contains("?") ? baseUrl + "&" + qs : baseUrl + "?" + qs;
    }

    private static String readStreamAsUtf8(InputStream is) throws IOException {
        if (is == null) return "";
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        byte[] chunk = new byte[4096];
        int read;
        while ((read = is.read(chunk)) != -1) {
            buffer.write(chunk, 0, read);
        }
        return new String(buffer.toByteArray(), StandardCharsets.UTF_8);
    }
}
