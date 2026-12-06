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

    private static final int MAX_RESPONSE_BYTES = 8 * 1024 * 1024; // 8 MB safety limit

    private static class CookieEntry {
        final String value;
        final boolean secure;

        CookieEntry(String value, boolean secure) {
            this.value = value;
            this.secure = secure;
        }
    }

    // host -> (cookieName -> CookieEntry)
    private static final Map<String, Map<String, CookieEntry>> COOKIE_JAR = new ConcurrentHashMap<>();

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
        boolean isHttps = urlStr != null && urlStr.trim().toLowerCase(java.util.Locale.ROOT).startsWith("https://");
        Map<String, CookieEntry> cookies = COOKIE_JAR.get(host.toLowerCase());
        if (cookies == null || cookies.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, CookieEntry> e : cookies.entrySet()) {
            CookieEntry entry = e.getValue();
            if (entry.secure && !isHttps) continue;
            if (sb.length() > 0) sb.append("; ");
            sb.append(e.getKey()).append("=").append(entry.value);
        }
        return sb.toString();
    }

    private static synchronized void storeSetCookies(String urlStr, List<String> setCookieHeaders) {
        if (setCookieHeaders == null || setCookieHeaders.isEmpty()) return;
        String host = extractHost(urlStr);
        if (host == null) return;
        Map<String, CookieEntry> hostMap = COOKIE_JAR.computeIfAbsent(
                host.toLowerCase(), k -> new ConcurrentHashMap<>());
        for (String header : setCookieHeaders) {
            if (header == null) continue;
            String[] segments = header.split(";");
            String pair = segments[0].trim();
            boolean secure = false;
            for (int i = 1; i < segments.length; i++) {
                if ("secure".equalsIgnoreCase(segments[i].trim())) {
                    secure = true;
                    break;
                }
            }
            int eq = pair.indexOf('=');
            if (eq > 0) {
                String name = pair.substring(0, eq).trim();
                String value = pair.substring(eq + 1).trim();
                if (!name.isEmpty()) {
                    hostMap.put(name, new CookieEntry(value, secure));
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

    /**
     * Checks that urlStr uses an HTTP or HTTPS scheme (rejects file://, content://, javascript:, etc.).
     */
    public static boolean isHttpOrHttpsUrl(String urlStr) {
        if (urlStr == null || urlStr.trim().isEmpty()) return false;
        try {
            URI uri = URI.create(urlStr.trim());
            String scheme = uri.getScheme();
            return "https".equalsIgnoreCase(scheme) || "http".equalsIgnoreCase(scheme);
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Verifies that urlStr uses HTTPS and matches the expected portal host for siteKey.
     */
    public static boolean isTrustedPortalUrl(String urlStr, String siteKey) {
        if (urlStr == null || urlStr.trim().isEmpty() || siteKey == null) return false;
        try {
            URI uri = URI.create(urlStr.trim());
            if (!"https".equalsIgnoreCase(uri.getScheme())) return false;
            String host = uri.getHost();
            if (host == null) return false;
            if ("FEDENA".equalsIgnoreCase(siteKey)) {
                return "fedena.rajagiri.edu".equalsIgnoreCase(host);
            }
            if ("LMS".equalsIgnoreCase(siteKey) || "MOODLE".equalsIgnoreCase(siteKey)) {
                return "lms.rajagiri.edu".equalsIgnoreCase(host);
            }
            return false;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Escapes a string safely for embedding inside a single-quoted JavaScript string literal.
     */
    public static String escapeJsString(String raw) {
        if (raw == null) return "";
        StringBuilder sb = new StringBuilder(raw.length() + 8);
        for (int i = 0; i < raw.length(); i++) {
            char ch = raw.charAt(i);
            switch (ch) {
                case '\\': sb.append("\\\\"); break;
                case '\'': sb.append("\\'"); break;
                case '"': sb.append("\\\""); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                case '<': sb.append("\\u003C"); break;
                case '>': sb.append("\\u003E"); break;
                case '\u2028': sb.append("\\u2028"); break;
                case '\u2029': sb.append("\\u2029"); break;
                default: sb.append(ch); break;
            }
        }
        return sb.toString();
    }

    /**
     * Builds the WebView auto-login JavaScript snippet with safely escaped credentials.
     */
    public static String buildPortalLoginJs(String username, String password, String onInvalidFedenaBridgeMethod) {
        String u = escapeJsString(username);
        String p = escapeJsString(password);
        String invalidCheck = (onInvalidFedenaBridgeMethod != null && !onInvalidFedenaBridgeMethod.isEmpty())
                ? "var body = document.body ? document.body.innerHTML : '';"
                + "if(body.indexOf('Invalid username or password') > -1){"
                + "  if(window.Bridge && window.Bridge." + onInvalidFedenaBridgeMethod + ") window.Bridge." + onInvalidFedenaBridgeMethod + "('Invalid Fedena username or password.');"
                + "  return;"
                + "}"
                : "";
        return "javascript:(function(){"
                + invalidCheck
                + "var u=document.querySelector('#user_username, input[name=\"user[username]\"], input[name=\"username\"], #username, input[type=\"text\"]');"
                + "var p=document.querySelector('#user_password, input[name=\"user[password]\"], input[name=\"password\"], #password, input[type=\"password\"]');"
                + "var s=document.querySelector('input[type=\"submit\"], button[type=\"submit\"], input[name=\"commit\"], #loginbtn');"
                + "if(u && p && s){"
                + "  u.value='" + u + "';"
                + "  p.value='" + p + "';"
                + "  s.click();"
                + "}"
                + "})();";
    }

    private static String readStreamAsUtf8(InputStream is) throws IOException {
        if (is == null) return "";
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        byte[] chunk = new byte[4096];
        int totalRead = 0;
        int read;
        while ((read = is.read(chunk)) != -1) {
            totalRead += read;
            if (totalRead > MAX_RESPONSE_BYTES) {
                throw new IOException("Portal response exceeded maximum size limit.");
            }
            buffer.write(chunk, 0, read);
        }
        return new String(buffer.toByteArray(), StandardCharsets.UTF_8);
    }
}
