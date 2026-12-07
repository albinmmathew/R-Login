package com.rlogin.rlogin;

import org.json.JSONArray;
import org.json.JSONObject;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parses and structures Fedena's /student_attendance/student/<id> absentee records
 * into chronological hour slots, grouped day cards, and matrix rows.
 */
public class AbsenteeTimetableParser {

    private static final Pattern TIME_START_PATTERN = Pattern.compile("(\\d{1,2})[:.](\\d{2})");

    public static class AbsentEntry {
        public final String date;
        public final String status;
        public final String course;
        public final String rawTiming;
        public final String normalizedTiming;
        public final String reason;

        public AbsentEntry(String date, String status, String course,
                           String rawTiming, String normalizedTiming, String reason) {
            this.date = date;
            this.status = status;
            this.course = course;
            this.rawTiming = rawTiming;
            this.normalizedTiming = normalizedTiming;
            this.reason = reason;
        }
    }

    public static class HourSlot {
        public final String label; // H1, H2, ...
        public final String timing; // 09:00-09:50
        public final int sortMinutes;

        public HourSlot(String label, String timing, int sortMinutes) {
            this.label = label;
            this.timing = timing;
            this.sortMinutes = sortMinutes;
        }
    }

    public static class DayGroup {
        public final String date;
        public final long dateMillis;
        public final Map<String, AbsentEntry> slotToEntry; // slot.timing -> entry
        public final List<AbsentEntry> entries;

        public DayGroup(String date, long dateMillis,
                        Map<String, AbsentEntry> slotToEntry, List<AbsentEntry> entries) {
            this.date = date;
            this.dateMillis = dateMillis;
            this.slotToEntry = slotToEntry;
            this.entries = entries;
        }
    }

    public static class TimetableSummary {
        public final String totalWorkingHours;
        public final String totalPresent;
        public final String percentage;
        public final String lastUpdated;

        public TimetableSummary(String totalWorkingHours, String totalPresent,
                                String percentage, String lastUpdated) {
            this.totalWorkingHours = totalWorkingHours;
            this.totalPresent = totalPresent;
            this.percentage = percentage;
            this.lastUpdated = lastUpdated;
        }
    }

    public static class TimetableData {
        public final TimetableSummary summary;
        public final List<HourSlot> hourSlots;
        public final List<DayGroup> dayGroups;
        public final List<String> courses;

        public TimetableData(TimetableSummary summary, List<HourSlot> hourSlots,
                             List<DayGroup> dayGroups, List<String> courses) {
            this.summary = summary;
            this.hourSlots = hourSlots;
            this.dayGroups = dayGroups;
            this.courses = courses;
        }
    }

    public static String normalizeTiming(String raw) {
        if (raw == null) return "";
        String s = raw.trim()
                .replace('.', ':')
                .replaceAll("\\s*-\\s*", "-")
                .replaceAll("\\s+", " ");
        return s;
    }

    /**
     * Converts a class timing string (e.g. "09:00-09:50" or "02.30-03.20")
     * into minutes from midnight, adjusting 12-hour afternoon college hours (< 7) to PM (+12h).
     */
    public static int timingStartMinutes(String timing) {
        if (timing == null) return Integer.MAX_VALUE;
        Matcher m = TIME_START_PATTERN.matcher(timing.trim());
        if (!m.find()) return Integer.MAX_VALUE;
        try {
            int hour = Integer.parseInt(m.group(1));
            int min = Integer.parseInt(m.group(2));
            String lower = timing.toLowerCase(Locale.ROOT);
            if (lower.contains("pm") && hour < 12) {
                hour += 12;
            } else if (!lower.contains("am") && hour >= 1 && hour < 7) {
                hour += 12;
            }
            return hour * 60 + min;
        } catch (Exception e) {
            return Integer.MAX_VALUE;
        }
    }

    public static long parseDateEpochMillis(String dateStr) {
        if (dateStr == null || dateStr.trim().isEmpty()) return 0L;
        String clean = dateStr.trim();
        String[] formats = {"dd-MM-yyyy", "dd/MM/yyyy", "yyyy-MM-dd", "dd MMM yyyy", "d-M-yyyy"};
        for (String fmt : formats) {
            try {
                SimpleDateFormat sdf = new SimpleDateFormat(fmt, Locale.US);
                sdf.setLenient(false);
                Date d = sdf.parse(clean);
                if (d != null) return d.getTime();
            } catch (Exception ignored) {}
        }
        return 0L;
    }

    public static TimetableData parseTimetableJson(String json) throws Exception {
        JSONObject root = new JSONObject(json);
        JSONObject sumObj = root.optJSONObject("summary");
        TimetableSummary summary = new TimetableSummary(
                sumObj != null ? sumObj.optString("totalWorkingHours", "-") : "-",
                sumObj != null ? sumObj.optString("totalPresent", "-") : "-",
                sumObj != null ? sumObj.optString("percentage", "-") : "-",
                sumObj != null ? sumObj.optString("lastUpdated", "") : ""
        );

        JSONArray arr = root.optJSONArray("rows");
        if (arr == null) {
            String rowsStr = root.optString("rows", "").trim();
            if (rowsStr.startsWith("[")) {
                arr = new JSONArray(rowsStr);
            }
        }
        List<AbsentEntry> allEntries = new ArrayList<>();
        if (arr != null) {
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                String date = o.optString("date", "").trim();
                String status = o.optString("status", "").trim();
                String course = o.optString("course", "").trim();
                String rawTiming = o.optString("classTiming", "").trim();
                String normTiming = normalizeTiming(rawTiming);
                String reason = o.optString("reason", "").trim();
                if (date.isEmpty() && course.isEmpty() && normTiming.isEmpty()) continue;
                allEntries.add(new AbsentEntry(date, status, course, rawTiming, normTiming, reason));
            }
        }

        return buildTimetableData(summary, allEntries);
    }

    public static TimetableData buildTimetableData(
            TimetableSummary summary, List<AbsentEntry> entries) {
        // 1. Collect unique normalized timings and sort chronologically
        Set<String> timingSet = new LinkedHashSet<>();
        Set<String> courseSet = new LinkedHashSet<>();
        for (AbsentEntry e : entries) {
            if (!e.normalizedTiming.isEmpty()) {
                timingSet.add(e.normalizedTiming);
            }
            if (!e.course.isEmpty()) {
                courseSet.add(e.course);
            }
        }

        List<String> sortedTimings = new ArrayList<>(timingSet);
        Collections.sort(sortedTimings, (a, b) -> {
            int ma = timingStartMinutes(a);
            int mb = timingStartMinutes(b);
            if (ma != mb) return Integer.compare(ma, mb);
            return a.compareToIgnoreCase(b);
        });

        List<HourSlot> hourSlots = new ArrayList<>();
        for (int i = 0; i < sortedTimings.size(); i++) {
            String t = sortedTimings.get(i);
            hourSlots.add(new HourSlot("H" + (i + 1), t, timingStartMinutes(t)));
        }

        // 2. Group by date
        Map<String, List<AbsentEntry>> byDate = new LinkedHashMap<>();
        for (AbsentEntry e : entries) {
            String key = !e.date.isEmpty() ? e.date : "Unknown Date";
            byDate.computeIfAbsent(key, k -> new ArrayList<>()).add(e);
        }

        List<DayGroup> dayGroups = new ArrayList<>();
        for (Map.Entry<String, List<AbsentEntry>> entry : byDate.entrySet()) {
            String date = entry.getKey();
            List<AbsentEntry> dayEntries = new ArrayList<>(entry.getValue());
            Collections.sort(dayEntries, (a, b) ->
                    Integer.compare(timingStartMinutes(a.normalizedTiming),
                            timingStartMinutes(b.normalizedTiming)));

            Map<String, AbsentEntry> slotMap = new LinkedHashMap<>();
            for (AbsentEntry de : dayEntries) {
                slotMap.put(de.normalizedTiming, de);
            }
            dayGroups.add(new DayGroup(date, parseDateEpochMillis(date), slotMap, dayEntries));
        }

        // Sort newest date first
        Collections.sort(dayGroups, (a, b) -> {
            if (a.dateMillis != b.dateMillis) {
                return Long.compare(b.dateMillis, a.dateMillis);
            }
            return b.date.compareToIgnoreCase(a.date);
        });

        List<String> sortedCourses = new ArrayList<>(courseSet);
        Collections.sort(sortedCourses, String::compareToIgnoreCase);

        return new TimetableData(summary, hourSlots, dayGroups, sortedCourses);
    }

    public static String abbreviateCourse(String course) {
        if (course == null || course.trim().isEmpty()) return "ABS";
        String c = course.trim();
        // If there's a course code like MCA401 or similar, extract it
        Matcher codeM = Pattern.compile("\\b([A-Z]{2,5}\\s*\\d{2,4})\\b").matcher(c.toUpperCase(Locale.ROOT));
        if (codeM.find()) {
            return codeM.group(1).replaceAll("\\s+", "");
        }
        String[] words = c.split("\\s+");
        if (words.length == 1) {
            return c.length() > 6 ? c.substring(0, 6).toUpperCase(Locale.ROOT) : c.toUpperCase(Locale.ROOT);
        }
        StringBuilder sb = new StringBuilder();
        for (String w : words) {
            if (!w.isEmpty() && Character.isLetterOrDigit(w.charAt(0))) {
                sb.append(Character.toUpperCase(w.charAt(0)));
                if (sb.length() >= 4) break;
            }
        }
        return sb.length() > 0 ? sb.toString() : "ABS";
    }
}
