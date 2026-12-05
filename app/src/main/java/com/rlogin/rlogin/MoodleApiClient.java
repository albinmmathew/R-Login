package com.rlogin.rlogin;

import org.json.JSONArray;
import org.json.JSONObject;
import java.io.IOException;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Direct HTTP & Web Service client for Moodle LMS (https://lms.rajagiri.edu),
 * using the exact Moodle APIs from R-Login Official:
 * - /login/token.php (service=moodle_mobile_app)
 * - core_webservice_get_site_info
 * - core_enrol_get_users_courses
 * - core_course_get_contents
 * - core_calendar_get_action_events_by_timesort
 * - mod_assign_get_submission_status
 */
public class MoodleApiClient {

    public static final String BASE_URL = "https://lms.rajagiri.edu";
    public static final String TOKEN_URL = BASE_URL + "/login/token.php";
    public static final String REST_URL = BASE_URL + "/webservice/rest/server.php";
    public static final String LOGIN_URL = BASE_URL + "/login/index.php";
    public static final String MY_URL = BASE_URL + "/my/";
    public static final String SERVICE_NAME = "moodle_mobile_app";

    private static final Set<String> SUPPORTED_MODULES = new HashSet<>(
            Arrays.asList("resource", "folder", "url", "page")
    );

    private static final Pattern LOGINTOKEN_PATTERN = Pattern.compile(
            "<input[^>]*name=[\"']logintoken[\"'][^>]*value=[\"']([^\"']+)[\"']|<input[^>]*value=[\"']([^\"']+)[\"'][^>]*name=[\"']logintoken[\"']",
            Pattern.CASE_INSENSITIVE
    );
    private static final Pattern SESSKEY_PATTERN = Pattern.compile(
            "\"sesskey\"\\s*:\\s*\"([a-zA-Z0-9]+)\""
    );

    public interface ProgressListener {
        void onProgress(String message);
    }

    public static class CourseSummary {
        public final long id;
        public final String title;
        public final String shortname;
        public final long startdate;
        public final long enddate;
        public final boolean hidden;

        public CourseSummary(long id, String title, String shortname, long startdate, long enddate, boolean hidden) {
            this.id = id;
            this.title = title;
            this.shortname = shortname;
            this.startdate = startdate;
            this.enddate = enddate;
            this.hidden = hidden;
        }
    }

    public static class CourseResourceItem {
        public final String id;
        public final String title;
        public final String modname;
        public final String filename;
        public final String fileurl;
        public final String mimetype;
        public final long filesize;
        public final long timemodified;
        public final String externalUrl;

        public CourseResourceItem(
                String id, String title, String modname,
                String filename, String fileurl, String mimetype,
                long filesize, long timemodified, String externalUrl
        ) {
            this.id = id;
            this.title = title;
            this.modname = modname;
            this.filename = filename;
            this.fileurl = fileurl;
            this.mimetype = mimetype;
            this.filesize = filesize;
            this.timemodified = timemodified;
            this.externalUrl = externalUrl;
        }
    }

    public static class CourseSection {
        public final long id;
        public final String name;
        public final String summary;
        public final List<CourseResourceItem> items;

        public CourseSection(long id, String name, String summary, List<CourseResourceItem> items) {
            this.id = id;
            this.name = name;
            this.summary = summary;
            this.items = items;
        }
    }

    public static class CourseSessionContext {
        public final String token;
        public final long userId;

        public CourseSessionContext(String token, long userId) {
            this.token = token;
            this.userId = userId;
        }
    }

    public static class CoursesResponse {
        public final List<CourseSummary> courses;
        public final CourseSessionContext session;
        public final String rawCoursesJson;

        public CoursesResponse(List<CourseSummary> courses, CourseSessionContext session, String rawCoursesJson) {
            this.courses = courses;
            this.session = session;
            this.rawCoursesJson = rawCoursesJson;
        }
    }

    public static class SectionsResponse {
        public final List<CourseSection> sections;
        public final String rawSectionsJson;

        public SectionsResponse(List<CourseSection> sections, String rawSectionsJson) {
            this.sections = sections;
            this.rawSectionsJson = rawSectionsJson;
        }
    }

    public static void clearSession() {
        PortalHttpClient.clearCookiesForHost("lms.rajagiri.edu");
    }

    public static String obtainWsToken(String username, String password) throws IOException {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("username", username);
        fields.put("password", password);
        fields.put("service", SERVICE_NAME);

        PortalHttpClient.HttpResponse resp = PortalHttpClient.postForm(TOKEN_URL, fields, null, 15000);
        if (resp.status >= 400) {
            throw new IOException("LMS authentication server returned HTTP " + resp.status);
        }

        try {
            JSONObject json = new JSONObject(resp.body);
            if (json.has("error") && !json.optString("error").isEmpty()) {
                throw new IOException(json.optString("error", "Invalid LMS login credentials."));
            }
            String token = json.optString("token", "");
            if (token.isEmpty()) {
                throw new IOException("LMS authentication failed: no access token returned.");
            }
            return token;
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("Unexpected response from LMS token endpoint.");
        }
    }

    public static CoursesResponse fetchEnrolledCourses(
            String username, String password, ProgressListener progress) throws IOException {
        if (progress != null) progress.onProgress("Authenticating with Moodle LMS...");
        String token = obtainWsToken(username, password);

        if (progress != null) progress.onProgress("Fetching user profile...");
        Map<String, String> siteParams = new LinkedHashMap<>();
        siteParams.put("wstoken", token);
        siteParams.put("wsfunction", "core_webservice_get_site_info");
        siteParams.put("moodlewsrestformat", "json");
        String siteUrl = PortalHttpClient.buildQueryUrl(REST_URL, siteParams);
        PortalHttpClient.HttpResponse siteResp = PortalHttpClient.get(siteUrl, 15000);
        if (siteResp.status >= 400) {
            throw new IOException("Failed to fetch LMS user info (HTTP " + siteResp.status + ").");
        }

        long userId;
        try {
            JSONObject siteJson = new JSONObject(siteResp.body);
            if (siteJson.has("exception")) {
                throw new IOException(siteJson.optString("message", "LMS web service error."));
            }
            userId = siteJson.optLong("userid", -1);
            if (userId <= 0) {
                throw new IOException("Unable to resolve Moodle user ID.");
            }
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("Invalid response from LMS site info endpoint.");
        }

        if (progress != null) progress.onProgress("Loading enrolled courses...");
        Map<String, String> courseParams = new LinkedHashMap<>();
        courseParams.put("wstoken", token);
        courseParams.put("wsfunction", "core_enrol_get_users_courses");
        courseParams.put("userid", String.valueOf(userId));
        courseParams.put("moodlewsrestformat", "json");
        String coursesUrl = PortalHttpClient.buildQueryUrl(REST_URL, courseParams);
        PortalHttpClient.HttpResponse coursesResp = PortalHttpClient.get(coursesUrl, 15000);
        if (coursesResp.status >= 400) {
            throw new IOException("Failed to fetch courses (HTTP " + coursesResp.status + ").");
        }

        List<CourseSummary> courses = parseCoursesJson(coursesResp.body);
        return new CoursesResponse(courses, new CourseSessionContext(token, userId), coursesResp.body);
    }

    public static List<CourseSummary> parseCoursesJson(String rawJson) throws IOException {
        List<CourseSummary> list = new ArrayList<>();
        if (rawJson == null || rawJson.trim().isEmpty()) return list;
        String trimmed = rawJson.trim();
        if (trimmed.startsWith("{")) {
            try {
                JSONObject errObj = new JSONObject(trimmed);
                if (errObj.has("exception")) {
                    throw new IOException(errObj.optString("message", "Failed to load courses."));
                }
            } catch (IOException e) {
                throw e;
            } catch (Exception ignored) {}
            return list;
        }
        try {
            JSONArray arr = new JSONArray(trimmed);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject c = arr.getJSONObject(i);
                long id = c.optLong("id", 0);
                String shortname = c.optString("shortname", "");
                String title = c.optString("fullname", "");
                if (title.isEmpty()) title = !shortname.isEmpty() ? shortname : ("Course " + id);
                long startdate = c.optLong("startdate", 0);
                long enddate = c.optLong("enddate", 0);
                boolean hidden = c.optBoolean("hidden", false);
                list.add(new CourseSummary(id, title, shortname, startdate, enddate, hidden));
            }
        } catch (Exception e) {
            throw new IOException("Unable to parse course list.");
        }
        return list;
    }

    public static SectionsResponse fetchCourseContents(
            long courseId, CourseSessionContext session, ProgressListener progress) throws IOException {
        if (session == null || session.token == null || session.token.isEmpty()) {
            throw new IOException("Moodle session token missing. Please refresh.");
        }
        if (progress != null) progress.onProgress("Loading course materials...");
        Map<String, String> params = new LinkedHashMap<>();
        params.put("wstoken", session.token);
        params.put("wsfunction", "core_course_get_contents");
        params.put("courseid", String.valueOf(courseId));
        params.put("moodlewsrestformat", "json");

        String url = PortalHttpClient.buildQueryUrl(REST_URL, params);
        PortalHttpClient.HttpResponse resp = PortalHttpClient.get(url, 20000);
        if (resp.status >= 400) {
            throw new IOException("Failed to load course contents (HTTP " + resp.status + ").");
        }

        List<CourseSection> sections = parseCourseSectionsJson(resp.body);
        return new SectionsResponse(sections, resp.body);
    }

    public static List<CourseSection> parseCourseSectionsJson(String rawJson) throws IOException {
        List<CourseSection> sections = new ArrayList<>();
        if (rawJson == null || rawJson.trim().isEmpty()) return sections;
        String trimmed = rawJson.trim();
        if (trimmed.startsWith("{")) {
            try {
                JSONObject errObj = new JSONObject(trimmed);
                if (errObj.has("exception")) {
                    throw new IOException(errObj.optString("message", "Unable to read course contents."));
                }
            } catch (IOException e) {
                throw e;
            } catch (Exception ignored) {}
            return sections;
        }
        try {
            JSONArray rawSections = new JSONArray(trimmed);
            for (int s = 0; s < rawSections.length(); s++) {
                JSONObject sec = rawSections.getJSONObject(s);
                JSONArray modules = sec.optJSONArray("modules");
                if (modules == null) continue;

                List<CourseResourceItem> items = new ArrayList<>();
                for (int m = 0; m < modules.length(); m++) {
                    JSONObject mod = modules.getJSONObject(m);
                    String modname = mod.optString("modname", "");
                    if (!SUPPORTED_MODULES.contains(modname)) continue;
                    if (mod.has("uservisible") && !mod.optBoolean("uservisible", true)) continue;

                    String modId = String.valueOf(mod.optLong("id", m));
                    String modName = mod.optString("name", "");
                    JSONArray contents = mod.optJSONArray("contents");

                    if ("url".equals(modname) && contents != null && contents.length() > 0) {
                        JSONObject first = contents.optJSONObject(0);
                        String extUrl = first != null ? first.optString("fileurl", "") : "";
                        if (!extUrl.isEmpty()) {
                            items.add(new CourseResourceItem(
                                    modId,
                                    !modName.isEmpty() ? modName : "External Link",
                                    modname,
                                    null, null, null, 0, 0,
                                    extUrl
                            ));
                            continue;
                        }
                    }

                    if (contents != null && contents.length() > 0) {
                        for (int idx = 0; idx < contents.length(); idx++) {
                            JSONObject file = contents.optJSONObject(idx);
                            if (file == null) continue;
                            String fileUrl = file.optString("fileurl", "");
                            if (fileUrl.isEmpty()) continue;

                            String filename = file.optString("filename", "");
                            String itemTitle;
                            if (contents.length() > 1) {
                                itemTitle = modName + " — " + (!filename.isEmpty() ? filename : "File");
                            } else {
                                itemTitle = !modName.isEmpty() ? modName : (!filename.isEmpty() ? filename : "Document");
                            }

                            items.add(new CourseResourceItem(
                                    modId + "-" + idx,
                                    itemTitle,
                                    modname,
                                    !filename.isEmpty() ? filename : null,
                                    fileUrl,
                                    file.has("mimetype") ? file.optString("mimetype", "") : null,
                                    file.optLong("filesize", 0),
                                    file.optLong("timemodified", 0),
                                    null
                            ));
                        }
                    } else if (!mod.optString("url", "").isEmpty()) {
                        items.add(new CourseResourceItem(
                                modId,
                                !modName.isEmpty() ? modName : "Resource",
                                modname,
                                null, null, null, 0, 0,
                                mod.optString("url")
                        ));
                    }
                }

                if (!items.isEmpty()) {
                    sections.add(new CourseSection(
                            sec.optLong("id", s),
                            sec.optString("name", "General"),
                            sec.optString("summary", ""),
                            items
                    ));
                }
            }
        } catch (Exception e) {
            throw new IOException("Unable to parse course materials.");
        }
        return sections;
    }

    public static String buildAuthenticatedFileUrl(String rawUrl, String token) {
        if (rawUrl == null || rawUrl.isEmpty() || token == null || token.isEmpty()) {
            return rawUrl;
        }
        try {
            String sep = rawUrl.contains("?") ? "&" : "?";
            return rawUrl + sep + "token=" + URLEncoder.encode(token, "UTF-8");
        } catch (Exception e) {
            return rawUrl;
        }
    }

    /**
     * Fetches Moodle assignments using the exact APIs from R-Login Official:
     * 1. Direct HTTP login + sesskey -> core_calendar_get_action_events_by_timesort
     * 2. Web Service token -> mod_assign_get_submission_status for past-due items
     *    and mod_assign_get_assignments (if enabled) for complete coverage.
     * Returns JSON array formatted for AssignmentActivity.
     */
    public static String fetchAssignmentsJson(
            String username, String password, ProgressListener progress) throws IOException {
        long nowSec = System.currentTimeMillis() / 1000L;
        long fromSec = nowSec - (30L * 24L * 3600L);

        JSONArray rawEvents = new JSONArray();
        Exception calendarError = null;

        try {
            if (progress != null) progress.onProgress("Connecting to Moodle LMS...");
            String sessKey = ensureMoodleSessionKey(username, password, progress);

            if (progress != null) progress.onProgress("Fetching assignments and deadlines...");
            JSONArray rpcPayload = new JSONArray();
            JSONObject args = new JSONObject();
            args.put("timesortfrom", fromSec);
            args.put("limitnum", 100);
            JSONObject call = new JSONObject();
            call.put("index", 0);
            call.put("methodname", "core_calendar_get_action_events_by_timesort");
            call.put("args", args);
            rpcPayload.put(call);

            String rpcUrl = BASE_URL + "/lib/ajax/service.php?sesskey="
                    + URLEncoder.encode(sessKey, "UTF-8")
                    + "&info=core_calendar_get_action_events_by_timesort";

            PortalHttpClient.HttpResponse rpcResp = PortalHttpClient.postJson(rpcUrl, rpcPayload.toString(), 20000);
            if (rpcResp.status >= 400) {
                throw new IOException("Moodle calendar endpoint returned HTTP " + rpcResp.status);
            }

            JSONArray rpcArr = new JSONArray(rpcResp.body);
            JSONObject first = rpcArr.optJSONObject(0);
            if (first != null && first.optBoolean("error", false)) {
                throw new IOException("Moodle session expired. Please retry.");
            }
            if (first != null && first.optJSONObject("data") != null) {
                JSONArray evs = first.getJSONObject("data").optJSONArray("events");
                if (evs != null) rawEvents = evs;
            }
        } catch (Exception e) {
            calendarError = e;
        }

        // Obtain Moodle Web Service token (works independently of HTML logintoken/sesskey)
        String wsToken = null;
        Exception wsError = null;
        try {
            if (progress != null && calendarError != null) {
                progress.onProgress("Syncing via Moodle Web Services...");
            }
            wsToken = obtainWsToken(username, password);
        } catch (Exception e) {
            wsError = e;
        }

        if (calendarError != null && wsToken == null) {
            if (wsError instanceof IOException) throw (IOException) wsError;
            if (calendarError instanceof IOException) throw (IOException) calendarError;
            throw new IOException("Unable to load assignments from Moodle.");
        }

        List<Long> assignIdsToCheck = new ArrayList<>();
        for (int i = 0; i < rawEvents.length(); i++) {
            JSONObject ev = rawEvents.optJSONObject(i);
            if (ev == null) continue;
            JSONObject action = ev.optJSONObject("action");
            long dueTs = ev.optLong("timesort", 0);
            String actionName = action != null ? action.optString("name", "") : "";
            boolean nonActionable = (action != null && !action.optBoolean("actionable", true))
                    || actionName.toLowerCase(Locale.ROOT).contains("view");
            if ("assign".equals(ev.optString("modulename", ""))
                    && ev.has("instance")
                    && dueTs > 0 && dueTs < nowSec
                    && nonActionable) {
                assignIdsToCheck.add(ev.optLong("instance"));
            }
        }

        Map<Long, Boolean> submissionStatusMap = new HashMap<>();
        if (wsToken != null && !assignIdsToCheck.isEmpty()) {
            if (progress != null) progress.onProgress("Verifying assignment submission status...");
            submissionStatusMap.putAll(fetchSubmissionStatusesBatch(wsToken, assignIdsToCheck));
        }

        JSONArray output = new JSONArray();
        Set<String> seenIds = new HashSet<>();

        for (int i = 0; i < rawEvents.length(); i++) {
            JSONObject ev = rawEvents.optJSONObject(i);
            if (ev == null) continue;
            JSONObject action = ev.optJSONObject("action");
            long dueTs = ev.optLong("timesort", 0);
            String actionName = action != null ? action.optString("name", "") : "";
            boolean isCompleted = (action != null && !action.optBoolean("actionable", true))
                    || actionName.toLowerCase(Locale.ROOT).contains("view");

            String modname = ev.optString("modulename", "assign");
            long instanceId = ev.optLong("instance", -1);
            if ("assign".equals(modname) && instanceId >= 0 && submissionStatusMap.containsKey(instanceId)) {
                isCompleted = Boolean.TRUE.equals(submissionStatusMap.get(instanceId));
            }

            String actionUrl = action != null ? action.optString("url", "") : "";
            if (actionUrl.isEmpty()) actionUrl = ev.optString("url", "");

            String itemId = instanceId > 0 ? String.valueOf(instanceId) : String.valueOf(ev.optLong("id", i));
            seenIds.add(itemId);

            String title = ev.optString("activityname", "");
            if (title.isEmpty()) title = ev.optString("name", "Assignment Task");

            JSONObject courseObj = ev.optJSONObject("course");
            String courseName = courseObj != null
                    ? courseObj.optString("fullname", courseObj.optString("shortname", "General Course"))
                    : ev.optString("course", "General Course");
            if (courseName.isEmpty()) courseName = "General Course";

            String formattedDate = cleanHtmlText(ev.optString("formattedtime", ""));
            if (formattedDate.isEmpty()) formattedDate = "No date set";

            try {
                JSONObject item = new JSONObject();
                item.put("id", itemId);
                item.put("title", title);
                item.put("courseName", courseName);
                item.put("dueTimestamp", dueTs);
                item.put("formattedDueDate", formattedDate);
                item.put("submissionUrl", actionUrl);
                item.put("activityType", modname.isEmpty() ? "assign" : modname);
                item.put("isSubmitted", isCompleted);
                output.put(item);
            } catch (Exception ignored) {}
        }

        // Also enrich with mod_assign_get_assignments (if supported by Moodle Mobile service)
        if (wsToken != null) {
            try {
                Map<String, String> aParams = new LinkedHashMap<>();
                aParams.put("wstoken", wsToken);
                aParams.put("wsfunction", "mod_assign_get_assignments");
                aParams.put("moodlewsrestformat", "json");
                PortalHttpClient.HttpResponse aResp = PortalHttpClient.get(
                        PortalHttpClient.buildQueryUrl(REST_URL, aParams), 12000);
                if (aResp.status < 400) {
                    JSONObject aJson = new JSONObject(aResp.body);
                    JSONArray coursesArr = aJson.optJSONArray("courses");
                    if (coursesArr != null) {
                        for (int c = 0; c < coursesArr.length(); c++) {
                            JSONObject courseObj = coursesArr.optJSONObject(c);
                            if (courseObj == null) continue;
                            String courseName = courseObj.optString("fullname",
                                    courseObj.optString("shortname", "General Course"));
                            JSONArray assigns = courseObj.optJSONArray("assignments");
                            if (assigns == null) continue;
                            List<JSONObject> pendingWsItems = new ArrayList<>();
                            List<Long> pendingWsIds = new ArrayList<>();
                            for (int j = 0; j < assigns.length(); j++) {
                                JSONObject a = assigns.optJSONObject(j);
                                if (a == null) continue;
                                long rawId = a.optLong("id", 0);
                                String assignId = String.valueOf(rawId);
                                long cmid = a.optLong("cmid", 0);
                                long dueDate = a.optLong("duedate", 0);
                                if (dueDate > 0 && dueDate < fromSec) continue; // skip very old past assignments
                                if (seenIds.contains(assignId) || (cmid > 0 && seenIds.contains(String.valueOf(cmid)))) {
                                    continue;
                                }
                                seenIds.add(assignId);
                                JSONObject item = new JSONObject();
                                item.put("id", assignId);
                                item.put("rawAssignId", rawId);
                                item.put("title", a.optString("name", "Assignment"));
                                item.put("courseName", courseName);
                                item.put("dueTimestamp", dueDate);
                                item.put("formattedDueDate", dueDate > 0
                                        ? android.text.format.DateFormat.format("EEE, d MMM yyyy, h:mm a", dueDate * 1000L).toString()
                                        : "No Set Deadline");
                                item.put("submissionUrl", cmid > 0
                                        ? (BASE_URL + "/mod/assign/view.php?id=" + cmid)
                                        : (BASE_URL + "/my/"));
                                item.put("activityType", "assign");
                                item.put("isSubmitted", false);
                                pendingWsItems.add(item);
                                if (rawId > 0) pendingWsIds.add(rawId);
                            }
                            if (!pendingWsItems.isEmpty()) {
                                Map<Long, Boolean> wsStatusMap = fetchSubmissionStatusesBatch(wsToken, pendingWsIds);
                                for (JSONObject item : pendingWsItems) {
                                    long rawId = item.optLong("rawAssignId", 0);
                                    item.remove("rawAssignId");
                                    if (Boolean.TRUE.equals(wsStatusMap.get(rawId))) {
                                        item.put("isSubmitted", true);
                                    }
                                    output.put(item);
                                }
                            }
                        }
                    }
                }
            } catch (Exception ignored) {}
        }

        return output.toString();
    }

    private static Map<Long, Boolean> fetchSubmissionStatusesBatch(String wsToken, List<Long> assignIds) {
        Map<Long, Boolean> results = new ConcurrentHashMap<>();
        if (wsToken == null || assignIds == null || assignIds.isEmpty()) return results;

        int poolSize = Math.min(4, assignIds.size());
        ExecutorService pool = Executors.newFixedThreadPool(poolSize);
        for (Long assignId : assignIds) {
            if (assignId == null || assignId <= 0) continue;
            pool.execute(() -> {
                Boolean sub = fetchSubmissionStatus(wsToken, assignId);
                if (sub != null) {
                    results.put(assignId, sub);
                }
            });
        }
        pool.shutdown();
        try {
            pool.awaitTermination(15, TimeUnit.SECONDS);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
        return results;
    }

    private static Boolean fetchSubmissionStatus(String wsToken, long assignId) {
        if (wsToken == null || assignId <= 0) return null;
        try {
            Map<String, String> p = new LinkedHashMap<>();
            p.put("wstoken", wsToken);
            p.put("wsfunction", "mod_assign_get_submission_status");
            p.put("assignid", String.valueOf(assignId));
            p.put("moodlewsrestformat", "json");
            PortalHttpClient.HttpResponse stResp = PortalHttpClient.get(
                    PortalHttpClient.buildQueryUrl(REST_URL, p), 10000);
            if (stResp.status < 400) {
                JSONObject stJson = new JSONObject(stResp.body);
                JSONObject lastAttempt = stJson.optJSONObject("lastattempt");
                JSONObject submission = lastAttempt != null ? lastAttempt.optJSONObject("submission") : null;
                String status = submission != null ? submission.optString("status", "") : "";
                if (!status.isEmpty()) {
                    return "submitted".equalsIgnoreCase(status);
                }
            }
        } catch (Exception ignored) {}
        return null;
    }

    private static String ensureMoodleSessionKey(
            String username, String password, ProgressListener progress) throws IOException {
        // Fast path A: warm cookie session
        if (!PortalHttpClient.getCookieHeader(MY_URL).isEmpty()) {
            try {
                String warmKey = extractSessKeyFromMy();
                if (!warmKey.isEmpty()) return warmKey;
            } catch (Exception ignored) {}
        }

        // Cold login handshake
        if (progress != null) progress.onProgress("Authenticating with Moodle...");
        PortalHttpClient.HttpResponse hsResp = PortalHttpClient.get(LOGIN_URL, 15000);
        Matcher m = LOGINTOKEN_PATTERN.matcher(hsResp.body != null ? hsResp.body : "");
        if (!m.find()) {
            String fallbackKey = extractSessKeyFromMy();
            if (!fallbackKey.isEmpty()) return fallbackKey;
            PortalHttpClient.clearCookiesForHost("lms.rajagiri.edu");
            throw new IOException("Unable to extract Moodle login token.");
        }
        String loginToken = m.group(1) != null ? m.group(1) : m.group(2);

        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("logintoken", loginToken);
        fields.put("username", username);
        fields.put("password", password);

        PortalHttpClient.HttpResponse authResp = PortalHttpClient.postForm(
                LOGIN_URL, fields, LOGIN_URL, 15000);
        if (authResp.status >= 400) {
            throw new IOException("Moodle login returned HTTP " + authResp.status);
        }
        if (authResp.body != null && (authResp.body.contains("Invalid login")
                || authResp.body.contains("loginerrors"))) {
            throw new IOException("Invalid LMS login credentials.");
        }

        String sessKey = extractSessKeyFromMy();
        if (sessKey.isEmpty()) {
            throw new IOException("Unable to establish Moodle session key.");
        }
        return sessKey;
    }

    private static String extractSessKeyFromMy() throws IOException {
        PortalHttpClient.HttpResponse resp = PortalHttpClient.get(MY_URL, 15000);
        if (resp.body == null) return "";
        Matcher m = SESSKEY_PATTERN.matcher(resp.body);
        return m.find() ? m.group(1) : "";
    }

    private static String cleanHtmlText(String raw) {
        if (raw == null) return "";
        return raw
                .replaceAll("<[^>]*>", "")
                .replaceAll("(?i)&amp;", "&")
                .replaceAll("(?i)&lt;", "<")
                .replaceAll("(?i)&gt;", ">")
                .replaceAll("(?i)&quot;", "\"")
                .replaceAll("(?i)&#0?39;", "'")
                .replaceAll("(?i)&nbsp;", " ")
                .replaceAll("\\s+", " ")
                .trim();
    }
}
