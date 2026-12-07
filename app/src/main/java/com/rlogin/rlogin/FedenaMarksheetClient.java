package com.rlogin.rlogin;

import java.io.IOException;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Direct HTTP client for Fedena Mark Statements (Examination Groups & Subject Marks).
 * Mirrors the DIRECT_HTTP_DRILLDOWN recipe used in R-Login Official.
 */
public class FedenaMarksheetClient {

    public static final String LOGIN_URL = "https://fedena.rajagiri.edu/";
    public static final String INDEX_URL = "https://fedena.rajagiri.edu/student_academics/student_exam_groups";
    private static final String UNAUTH_INDICATOR = "user_username";
    private static final Pattern CSRF_PATTERN = Pattern.compile(
            "name=[\"']authenticity_token[\"'][^>]*value=[\"']([^\"']+)[\"']",
            Pattern.CASE_INSENSITIVE
    );

    public interface ProgressListener {
        void onProgress(String message);
    }

    public static class MarkStatementResult {
        public final Map<String, String> studentHeader;
        public final List<FedenaHtmlParser.TableColumn> columns;
        public final List<Map<String, String>> rows;
        public final String pdfUrl;

        public MarkStatementResult(
                Map<String, String> studentHeader,
                List<FedenaHtmlParser.TableColumn> columns,
                List<Map<String, String>> rows,
                String pdfUrl
        ) {
            this.studentHeader = studentHeader;
            this.columns = columns;
            this.rows = rows;
            this.pdfUrl = pdfUrl;
        }
    }

    private static String fetchAuthenticatedHtml(
            String targetUrl,
            String username,
            String password,
            ProgressListener progress
    ) throws IOException {
        // Fast Path A: Try warm session if cookies exist for fedena host
        String warmCookie = PortalHttpClient.getCookieHeader(targetUrl);
        if (!warmCookie.isEmpty()) {
            if (progress != null) progress.onProgress("Using active Fedena session...");
            try {
                PortalHttpClient.HttpResponse warmResp = PortalHttpClient.get(targetUrl, 12000);
                if (warmResp.status < 400 && warmResp.body != null
                        && !warmResp.body.contains(UNAUTH_INDICATOR)) {
                    return warmResp.body;
                }
            } catch (Exception ignored) {
                // Fall back to cold login handshake
            }
        }

        // Path B: Cold or expired session handshake
        performSessionLogin(username, password, progress);

        if (progress != null) progress.onProgress("Session authenticated. Loading reports...");
        PortalHttpClient.HttpResponse targetResp = PortalHttpClient.get(targetUrl, 20000);
        if (targetResp.status >= 400) {
            throw new IOException("Fedena portal returned HTTP " + targetResp.status);
        }
        if (targetResp.body == null || targetResp.body.contains(UNAUTH_INDICATOR)) {
            throw new IOException("Authentication rejected by Fedena. Please verify your credentials.");
        }
        return targetResp.body;
    }

    private static void performSessionLogin(
            String username, String password, ProgressListener progress) throws IOException {
        if (progress != null) progress.onProgress("Connecting to Fedena portal...");
        PortalHttpClient.HttpResponse hsResp = PortalHttpClient.get(LOGIN_URL, 15000);
        String csrfToken = extractCsrf(hsResp.body);

        if (csrfToken == null && hsResp.status < 400 && hsResp.body != null
                && !hsResp.body.trim().isEmpty() && !hsResp.body.contains(UNAUTH_INDICATOR)) {
            // Already authenticated
            return;
        }

        if (csrfToken == null) {
            hsResp = PortalHttpClient.get(LOGIN_URL, 15000);
            if (hsResp.status >= 400) {
                throw new IOException("Fedena handshake returned HTTP " + hsResp.status);
            }
            csrfToken = extractCsrf(hsResp.body);
        }

        if (csrfToken == null) {
            throw new IOException("Unable to extract Fedena security handshake token.");
        }

        if (progress != null) progress.onProgress("Authenticating with credentials...");
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("authenticity_token", csrfToken);
        fields.put("user[username]", username);
        fields.put("user[password]", password);
        fields.put("commit", "Login");

        PortalHttpClient.HttpResponse authResp = PortalHttpClient.postForm(
                LOGIN_URL, fields, LOGIN_URL, 15000);
        if (authResp.status >= 400) {
            throw new IOException("Authentication server returned HTTP " + authResp.status);
        }

        if (authResp.body != null && (authResp.body.contains("Invalid username or password")
                || authResp.body.contains("id=\"notice\""))) {
            throw new IOException("Invalid username or password. Please verify your Fedena credentials.");
        }
    }

    private static String extractCsrf(String html) {
        if (html == null) return null;
        Matcher m = CSRF_PATTERN.matcher(html);
        if (m.find() && m.groupCount() >= 1) {
            return m.group(1);
        }
        return null;
    }

    public static List<FedenaHtmlParser.ExamGroupItem> fetchExamGroups(
            String username, String password, ProgressListener progress) throws IOException {
        String html = fetchAuthenticatedHtml(INDEX_URL, username, password, progress);
        if (progress != null) progress.onProgress("Extracting available examinations...");

        List<FedenaHtmlParser.ExamGroupItem> items = FedenaHtmlParser.parseLinkList(
                html,
                INDEX_URL,
                "exam_report|student_academics",
                null,
                Collections.singletonList("Academics home")
        );
        if (items.isEmpty()) {
            throw new IOException("No examination groups or mark statements found on Fedena.");
        }
        return items;
    }

    public static MarkStatementResult fetchMarkStatement(
            String detailUrl, String username, String password, ProgressListener progress) throws IOException {
        String html = fetchAuthenticatedHtml(detailUrl, username, password, progress);
        if (progress != null) progress.onProgress("Parsing mark statement...");

        Map<String, String> headerPatterns = new LinkedHashMap<>();
        headerPatterns.put("name", "Name\\s*:\\s*([^\\n<]+)");
        headerPatterns.put("register_number", "Register Number\\s*:\\s*([^\\n<]+)");
        headerPatterns.put("programme", "Programme\\s*:\\s*([^\\n<]+)");
        Map<String, String> studentHeader = FedenaHtmlParser.extractKeyValuePatterns(html, headerPatterns);

        Map<String, String> headerKeywords = new LinkedHashMap<>();
        headerKeywords.put("code", "subject code");
        headerKeywords.put("subject", "subjects");
        headerKeywords.put("external_max", "external max");
        headerKeywords.put("external_awarded", "external awarded");
        headerKeywords.put("internal_max", "internal max");
        headerKeywords.put("internal_awarded", "internal awarded");
        headerKeywords.put("total_max", "total max");
        headerKeywords.put("total_awarded", "total awarded");

        FedenaHtmlParser.DynamicTableResult table = FedenaHtmlParser.parseDynamicTable(html, headerKeywords);
        if (table.rows.isEmpty()) {
            throw new IOException("No mark statement rows found for the selected examination.");
        }

        String pdfUrl = null;
        List<FedenaHtmlParser.ExamGroupItem> pdfLinks = FedenaHtmlParser.parseLinkList(
                html, detailUrl, "pdf_report|\\.pdf", null, null);
        if (!pdfLinks.isEmpty()) {
            pdfUrl = pdfLinks.get(0).url;
        }

        return new MarkStatementResult(studentHeader, table.columns, table.rows, pdfUrl);
    }
}
