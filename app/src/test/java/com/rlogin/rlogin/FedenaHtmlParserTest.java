package com.rlogin.rlogin;

import org.junit.Test;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.*;

public class FedenaHtmlParserTest {

    @Test
    public void parseLinkList_extractsExamReportsAndExcludesHome() {
        String html = "<div>"
                + "<a href='/student_academics'>Academics home</a>"
                + "<a href='/student_academics/exam_report/101'>Semester 1 Exam</a>"
                + "<a href='https://fedena.rajagiri.edu/student_academics/exam_report/102'>Semester 2 Exam</a>"
                + "<a href='/dashboard'>Dashboard</a>"
                + "</div>";

        List<FedenaHtmlParser.ExamGroupItem> items = FedenaHtmlParser.parseLinkList(
                html,
                "https://fedena.rajagiri.edu/student_academics/student_exam_groups",
                "exam_report|student_academics",
                null,
                Collections.singletonList("Academics home")
        );

        assertEquals(2, items.size());
        assertEquals("Semester 1 Exam", items.get(0).title);
        assertEquals("https://fedena.rajagiri.edu/student_academics/exam_report/101", items.get(0).url);
        assertEquals("Semester 2 Exam", items.get(1).title);
    }

    @Test
    public void parseDynamicTable_handlesColspanRowspanMarksTable() {
        String html = "<div class='student-info'>Name : Alice Student<br/>Register Number : 23MCA001<br/>Programme : MCA</div>"
                + "<table>"
                + "<tr>"
                + "  <th rowspan='2'>Subject Code</th>"
                + "  <th rowspan='2'>Subjects</th>"
                + "  <th colspan='2'>Internal</th>"
                + "  <th colspan='2'>External</th>"
                + "  <th colspan='2'>Total</th>"
                + "</tr>"
                + "<tr>"
                + "  <th>Max</th><th>Awarded</th>"
                + "  <th>Max</th><th>Awarded</th>"
                + "  <th>Max</th><th>Awarded</th>"
                + "</tr>"
                + "<tr>"
                + "  <td>MCA301</td><td>Cloud Computing</td>"
                + "  <td>40</td><td>36</td>"
                + "  <td>60</td><td>52</td>"
                + "  <td>100</td><td>88</td>"
                + "</tr>"
                + "</table>";

        Map<String, String> headerPatterns = new LinkedHashMap<>();
        headerPatterns.put("name", "Name\\s*:\\s*([^\\n<]+)");
        headerPatterns.put("register_number", "Register Number\\s*:\\s*([^\\n<]+)");
        headerPatterns.put("programme", "Programme\\s*:\\s*([^\\n<]+)");
        Map<String, String> studentHeader = FedenaHtmlParser.extractKeyValuePatterns(html, headerPatterns);

        assertEquals("Alice Student", studentHeader.get("name"));
        assertEquals("23MCA001", studentHeader.get("register_number"));
        assertEquals("MCA", studentHeader.get("programme"));

        Map<String, String> keywords = new LinkedHashMap<>();
        keywords.put("code", "subject code");
        keywords.put("subject", "subjects");
        keywords.put("external_max", "external max");
        keywords.put("external_awarded", "external awarded");
        keywords.put("internal_max", "internal max");
        keywords.put("internal_awarded", "internal awarded");
        keywords.put("total_max", "total max");
        keywords.put("total_awarded", "total awarded");

        FedenaHtmlParser.DynamicTableResult result = FedenaHtmlParser.parseDynamicTable(html, keywords);
        assertEquals(1, result.rows.size());
        Map<String, String> row = result.rows.get(0);
        assertEquals("MCA301", row.get("code"));
        assertEquals("Cloud Computing", row.get("subject"));
        assertEquals("36", row.get("internal_awarded"));
        assertEquals("40", row.get("internal_max"));
        assertEquals("52", row.get("external_awarded"));
        assertEquals("60", row.get("external_max"));
        assertEquals("88", row.get("total_awarded"));
        assertEquals("100", row.get("total_max"));
    }

    @Test
    public void portalHttpClient_buildsAuthenticatedUrlAndResolvesRelativePaths() {
        String resolved = PortalHttpClient.resolveUrl(
                "/student_academics/exam_report/5",
                "https://fedena.rajagiri.edu/student_academics/student_exam_groups"
        );
        assertEquals("https://fedena.rajagiri.edu/student_academics/exam_report/5", resolved);

        String authFile = MoodleApiClient.buildAuthenticatedFileUrl(
                "https://lms.rajagiri.edu/webservice/pluginfile.php/123/mod_resource/content/1/notes.pdf?forcedownload=1",
                "abc123"
        );
        assertEquals(
                "https://lms.rajagiri.edu/webservice/pluginfile.php/123/mod_resource/content/1/notes.pdf?forcedownload=1&token=abc123",
                authFile
        );
    }

    @Test
    public void reportAdapter_computeBunkerText_handlesAllThresholdCases() {
        assertEquals("", ReportAdapter.computeBunkerText(0, 0));
        assertEquals("Safe to cut 6 classes", ReportAdapter.computeBunkerText(26, 24));
        assertEquals("Safe to cut 1 class", ReportAdapter.computeBunkerText(100, 76));
        assertEquals("At 75% threshold — don't miss next class", ReportAdapter.computeBunkerText(20, 15));
        assertEquals("Attend next 4 classes for 75%", ReportAdapter.computeBunkerText(20, 14));
        assertEquals("Attend next 1 class for 75%", ReportAdapter.computeBunkerText(5, 3.5));
    }

    @Test
    public void absenteeTimetableParser_normalizesAndSortsSlotsChronologically() {
        assertEquals("02:30-03:20", AbsenteeTimetableParser.normalizeTiming("02.30 - 03.20"));
        assertTrue(AbsenteeTimetableParser.timingStartMinutes("09:00-09:50")
                < AbsenteeTimetableParser.timingStartMinutes("02.30-03.20"));
        assertTrue(AbsenteeTimetableParser.timingStartMinutes("02.30-03.20")
                < AbsenteeTimetableParser.timingStartMinutes("03.40-04.30"));

        java.util.List<AbsenteeTimetableParser.AbsentEntry> entries = new java.util.ArrayList<>();
        entries.add(new AbsenteeTimetableParser.AbsentEntry(
                "16-11-2026", "Absent", "MCA401 Parallel Computing", "02.30-03.20",
                AbsenteeTimetableParser.normalizeTiming("02.30-03.20"), ""));
        entries.add(new AbsenteeTimetableParser.AbsentEntry(
                "16-11-2026", "Absent", "Cloud Computing", "09:00-09:50",
                AbsenteeTimetableParser.normalizeTiming("09:00-09:50"), ""));
        entries.add(new AbsenteeTimetableParser.AbsentEntry(
                "25-11-2026", "Duty Leave", "Struts Hibernate", "03.40-04.30",
                AbsenteeTimetableParser.normalizeTiming("03.40-04.30"), "Placement"));

        AbsenteeTimetableParser.TimetableData data = AbsenteeTimetableParser.buildTimetableData(
                new AbsenteeTimetableParser.TimetableSummary("77", "69", "89.61%", ""),
                entries
        );

        assertEquals(3, data.hourSlots.size());
        assertEquals("H1", data.hourSlots.get(0).label);
        assertEquals("09:00-09:50", data.hourSlots.get(0).timing);
        assertEquals("H2", data.hourSlots.get(1).label);
        assertEquals("02:30-03:20", data.hourSlots.get(1).timing);
        assertEquals("H3", data.hourSlots.get(2).label);
        assertEquals("03:40-04:30", data.hourSlots.get(2).timing);

        // Newest date first
        assertEquals(2, data.dayGroups.size());
        assertEquals("25-11-2026", data.dayGroups.get(0).date);
        assertEquals("16-11-2026", data.dayGroups.get(1).date);
        assertEquals("MCA401", AbsenteeTimetableParser.abbreviateCourse("MCA401 Parallel Computing"));
    }

    @Test
    public void portalHttpClient_securityHelpersValidateHostsAndEscapeJs() {
        assertTrue(PortalHttpClient.isTrustedPortalUrl("https://fedena.rajagiri.edu/user/login", "FEDENA"));
        assertTrue(PortalHttpClient.isTrustedPortalUrl("https://lms.rajagiri.edu/login/index.php", "LMS"));
        assertFalse(PortalHttpClient.isTrustedPortalUrl("http://fedena.rajagiri.edu/user/login", "FEDENA"));
        assertFalse(PortalHttpClient.isTrustedPortalUrl("https://evil.example/login?next=fedena.rajagiri.edu", "FEDENA"));
        assertFalse(PortalHttpClient.isTrustedPortalUrl("https://fedena.rajagiri.edu.evil.com/", "FEDENA"));
        assertFalse(PortalHttpClient.isTrustedPortalUrl("https://fedena.rajagiri.edu/", "LMS"));

        assertTrue(PortalHttpClient.isHttpOrHttpsUrl("https://fedena.rajagiri.edu/"));
        assertTrue(PortalHttpClient.isHttpOrHttpsUrl("http://172.16.0.20:8090/login.xml"));
        assertFalse(PortalHttpClient.isHttpOrHttpsUrl("file:///etc/passwd"));
        assertFalse(PortalHttpClient.isHttpOrHttpsUrl("javascript:alert(1)"));

        String dangerous = "p@ss\\';alert(1);//\n</script>";
        String escaped = PortalHttpClient.escapeJsString(dangerous);
        assertEquals("p@ss\\\\\\';alert(1);//\\n\\u003C/script\\u003E", escaped);

        String fedenaJs = PortalHttpClient.buildPortalLoginJs("u1", dangerous, "onError");
        assertTrue(fedenaJs.contains("window.Bridge.onError"));
        assertTrue(fedenaJs.contains(escaped));

        String plainJs = PortalHttpClient.buildPortalLoginJs("u1", "pw", null);
        assertFalse(plainJs.contains("Invalid username or password"));
    }

    @Test
    public void gitHubUpdater_validatesReleaseAssetOriginsStrictly() {
        assertTrue(GitHubUpdater.isTrustedReleaseApkUrl(
                "https://github.com/albinmmathew/R-Login/releases/download/v3.1.0/rlogin-v3.1.0.apk"));
        assertTrue(GitHubUpdater.isTrustedReleaseApkUrl(
                "https://objects.githubusercontent.com/github-production-release-asset-2e65be/rlogin-v3.1.0.apk"));
        assertTrue(GitHubUpdater.isTrustedReleaseApkUrl(
                "https://release-assets.githubusercontent.com/assets/rlogin-v3.1.0.apk"));

        assertFalse(GitHubUpdater.isTrustedReleaseApkUrl(null));
        assertFalse(GitHubUpdater.isTrustedReleaseApkUrl(
                "http://github.com/albinmmathew/R-Login/releases/download/v3.1.0/app.apk"));
        assertFalse(GitHubUpdater.isTrustedReleaseApkUrl(
                "https://github.com/attacker/R-Login/releases/download/v3.1.0/evil.apk"));
        assertFalse(GitHubUpdater.isTrustedReleaseApkUrl(
                "https://evil.example.com/rlogin-v3.1.0.apk"));
    }

    @Test
    public void appIconManager_mapsVariantsAndDefaultsCleanly() {
        assertEquals(AppIconManager.ICON_CLASSIC_LIGHT, AppIconManager.normalizeIconKey(null));
        assertEquals(AppIconManager.ICON_CLASSIC_LIGHT, AppIconManager.normalizeIconKey("auto"));
        assertEquals(AppIconManager.ICON_CLASSIC_LIGHT, AppIconManager.normalizeIconKey("unknown_key"));
        assertEquals(AppIconManager.ICON_NEO_DARK, AppIconManager.normalizeIconKey(AppIconManager.ICON_NEO_DARK));

        assertEquals(AppIconManager.ALIAS_CLASSIC_LIGHT, AppIconManager.getAliasClassName(null));
        assertEquals(AppIconManager.ALIAS_CLASSIC_LIGHT, AppIconManager.getAliasClassName(AppIconManager.ICON_CLASSIC_LIGHT));
        assertEquals(AppIconManager.ALIAS_CLASSIC_DARK, AppIconManager.getAliasClassName(AppIconManager.ICON_CLASSIC_DARK));
        assertEquals(AppIconManager.ALIAS_NEO_LIGHT, AppIconManager.getAliasClassName(AppIconManager.ICON_NEO_LIGHT));
        assertEquals(AppIconManager.ALIAS_NEO_DARK, AppIconManager.getAliasClassName(AppIconManager.ICON_NEO_DARK));
        assertEquals(4, AppIconManager.getAllAliasClassNames().size());

        assertEquals("Classic Light", AppIconManager.getVariantDisplayName(null));
        assertEquals("Neo-Brutalist Light", AppIconManager.getVariantDisplayName(AppIconManager.ICON_NEO_LIGHT));

        assertEquals(R.color.icon_classic_light_bg, AppIconManager.getNotificationAccentColorRes(AppIconManager.ICON_CLASSIC_LIGHT));
        assertEquals(R.color.icon_classic_dark_fg, AppIconManager.getNotificationAccentColorRes(AppIconManager.ICON_CLASSIC_DARK));
        assertEquals(R.color.icon_neo_bg, AppIconManager.getNotificationAccentColorRes(AppIconManager.ICON_NEO_LIGHT));
        assertEquals(R.color.icon_neo_ink, AppIconManager.getNotificationAccentColorRes(AppIconManager.ICON_NEO_DARK));
        assertEquals(4, AppIconManager.getOrderedSpecs().size());
        assertEquals("Classic Dark", AppIconManager.getSpec(AppIconManager.ICON_CLASSIC_DARK).shortTitle);
    }
}
