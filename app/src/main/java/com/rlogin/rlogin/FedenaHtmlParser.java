package com.rlogin.rlogin;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure string-based HTML parser for Fedena exam lists, student headers,
 * and multi-row colspan/rowspan mark statement tables.
 */
public class FedenaHtmlParser {

    public static class ExamGroupItem {
        public final String title;
        public final String url;

        public ExamGroupItem(String title, String url) {
            this.title = title;
            this.url = url;
        }
    }

    public static class TableColumn {
        public final String key;
        public final String label;

        public TableColumn(String key, String label) {
            this.key = key;
            this.label = label;
        }
    }

    public static class DynamicTableResult {
        public final List<TableColumn> columns;
        public final List<Map<String, String>> rows;

        public DynamicTableResult(List<TableColumn> columns, List<Map<String, String>> rows) {
            this.columns = columns;
            this.rows = rows;
        }
    }

    public static String cleanText(String raw) {
        if (raw == null) return "";
        return raw
                .replaceAll("<[^>]+>", "")
                .replaceAll("(?i)&nbsp;", " ")
                .replaceAll("(?i)&amp;", "&")
                .replaceAll("(?i)&quot;", "\"")
                .replaceAll("(?i)&#0?39;", "'")
                .replaceAll("(?i)&lt;", "<")
                .replaceAll("(?i)&gt;", ">")
                .replaceAll("[\r\n\t]+", " ")
                .replaceAll("\\s+", " ")
                .trim();
    }

    public static List<ExamGroupItem> parseLinkList(
            String html,
            String baseUrl,
            String linkPatternStr,
            String excludePatternStr,
            List<String> excludeTitles
    ) {
        List<ExamGroupItem> items = new ArrayList<>();
        if (html == null || html.isEmpty()) return items;

        Set<String> seenUrls = new HashSet<>();
        Pattern linkPattern = linkPatternStr != null && !linkPatternStr.isEmpty()
                ? Pattern.compile(linkPatternStr, Pattern.CASE_INSENSITIVE) : null;
        Pattern excludePattern = excludePatternStr != null && !excludePatternStr.isEmpty()
                ? Pattern.compile(excludePatternStr, Pattern.CASE_INSENSITIVE) : null;

        Set<String> excludedTitleSet = new HashSet<>();
        if (excludeTitles != null) {
            for (String t : excludeTitles) {
                if (t != null) excludedTitleSet.add(t.trim().toLowerCase(Locale.ROOT));
            }
        }

        Pattern aTagPattern = Pattern.compile(
                "<a\\b[^>]*href=[\"']([^\"']+)[\"'][^>]*>([\\s\\S]*?)</a>",
                Pattern.CASE_INSENSITIVE
        );
        Matcher m = aTagPattern.matcher(html);
        while (m.find()) {
            String rawHref = m.group(1) != null ? m.group(1).trim() : "";
            if (rawHref.isEmpty() || rawHref.startsWith("#")
                    || rawHref.toLowerCase(Locale.ROOT).startsWith("javascript:")) {
                continue;
            }
            if (linkPattern != null && !linkPattern.matcher(rawHref).find()) {
                continue;
            }
            if (excludePattern != null && excludePattern.matcher(rawHref).find()) {
                continue;
            }
            String title = cleanText(m.group(2));
            if (title.isEmpty() || excludedTitleSet.contains(title.toLowerCase(Locale.ROOT))) {
                continue;
            }
            String resolved = PortalHttpClient.resolveUrl(rawHref, baseUrl);
            if (seenUrls.add(resolved)) {
                items.add(new ExamGroupItem(title, resolved));
            }
        }
        return items;
    }

    public static Map<String, String> extractKeyValuePatterns(
            String html, Map<String, String> patterns) {
        Map<String, String> result = new LinkedHashMap<>();
        if (html == null || html.isEmpty() || patterns == null) return result;

        String plainLines = html
                .replaceAll("(?i)</(tr|p|div|li|h[1-6])>|<br\\s*/?>", "\n")
                .replaceAll("<[^>]+>", " ")
                .replaceAll("(?i)&nbsp;", " ")
                .replaceAll("(?i)&amp;", "&")
                .replaceAll("[ \\t]+", " ");

        for (Map.Entry<String, String> entry : patterns.entrySet()) {
            try {
                Pattern regex = Pattern.compile(entry.getValue(), Pattern.CASE_INSENSITIVE);
                Matcher mHtml = regex.matcher(html);
                String matched = null;
                if (mHtml.find() && mHtml.groupCount() >= 1) {
                    matched = mHtml.group(1);
                } else {
                    Matcher mPlain = regex.matcher(plainLines);
                    if (mPlain.find() && mPlain.groupCount() >= 1) {
                        matched = mPlain.group(1);
                    }
                }
                if (matched != null) {
                    String cleaned = cleanText(matched);
                    if (!cleaned.isEmpty()) {
                        result.put(entry.getKey(), cleaned);
                    }
                }
            } catch (Exception ignored) {}
        }
        return result;
    }

    public static DynamicTableResult parseDynamicTable(
            String html, Map<String, String> headerKeywords) {
        if (html == null || html.isEmpty()) {
            return new DynamicTableResult(new ArrayList<>(), new ArrayList<>());
        }

        List<String> tables = extractBalancedTables(html);
        List<Map.Entry<String, String>> keywordEntries = headerKeywords != null
                ? new ArrayList<>(headerKeywords.entrySet())
                : new ArrayList<>();

        for (String rawTable : tables) {
            String tableContent = stripNestedTables(rawTable);
            List<String> rows = splitTableRows(tableContent);
            if (rows.size() < 2) continue;

            int bestHeaderRowCount = 1;
            List<String> bestHeaders = new ArrayList<>();
            Map<String, Integer> bestMatchedIndices = new LinkedHashMap<>();
            int bestScore = -1;

            int maxCandidateRows = Math.min(rows.size() - 1, 4);
            for (int count = 1; count <= maxCandidateRows; count++) {
                List<String> candidateHeaders = extractTableHeaders(rows.subList(0, count));
                if (candidateHeaders.size() < 2) continue;

                Map<String, Integer> matchedIndices = new LinkedHashMap<>();
                int score = matchHeaderKeywords(candidateHeaders, keywordEntries, matchedIndices);
                if (score > bestScore) {
                    bestScore = score;
                    bestHeaderRowCount = count;
                    bestHeaders = candidateHeaders;
                    bestMatchedIndices = matchedIndices;
                }
            }

            if (!keywordEntries.isEmpty()
                    && bestMatchedIndices.size() < Math.min(2, keywordEntries.size())) {
                continue;
            }
            if (bestHeaders.size() < 2) continue;

            List<TableColumn> columns = new ArrayList<>();
            for (Map.Entry<String, Integer> entry : bestMatchedIndices.entrySet()) {
                int idx = entry.getValue();
                String label = (idx >= 0 && idx < bestHeaders.size() && !bestHeaders.get(idx).isEmpty())
                        ? bestHeaders.get(idx)
                        : entry.getKey();
                columns.add(new TableColumn(entry.getKey(), label));
            }

            List<Map<String, String>> parsedRows = new ArrayList<>();
            Pattern cellPattern = Pattern.compile("<t[hd][^>]*>([\\s\\S]*?)</t[hd]>", Pattern.CASE_INSENSITIVE);
            for (int r = bestHeaderRowCount; r < rows.size(); r++) {
                List<String> cells = new ArrayList<>();
                Matcher cellMatcher = cellPattern.matcher(rows.get(r));
                while (cellMatcher.find()) {
                    cells.add(cleanText(cellMatcher.group(1)));
                }
                if (cells.size() < 2) continue;

                Map<String, String> rowObj = new LinkedHashMap<>();
                boolean hasValue = false;
                for (TableColumn col : columns) {
                    Integer idx = bestMatchedIndices.get(col.key);
                    String val = (idx != null && idx >= 0 && idx < cells.size()) ? cells.get(idx) : "";
                    rowObj.put(col.key, val);
                    if (!val.isEmpty()) hasValue = true;
                }
                if (hasValue) {
                    parsedRows.add(rowObj);
                }
            }

            if (!parsedRows.isEmpty()) {
                return new DynamicTableResult(columns, parsedRows);
            }
        }

        return new DynamicTableResult(new ArrayList<>(), new ArrayList<>());
    }

    private static List<String> extractBalancedTables(String html) {
        List<String> tables = new ArrayList<>();
        Pattern tagPattern = Pattern.compile("</?table\\b[^>]*>", Pattern.CASE_INSENSITIVE);
        Matcher m = tagPattern.matcher(html);
        int depth = 0;
        int startContentIdx = -1;

        while (m.find()) {
            String tag = m.group(0).toLowerCase(Locale.ROOT);
            boolean isClosing = tag.startsWith("</");
            if (!isClosing) {
                if (depth == 0) {
                    startContentIdx = m.end();
                }
                depth++;
            } else if (depth > 0) {
                depth--;
                if (depth == 0 && startContentIdx != -1) {
                    String rest = html.substring(m.end());
                    int nextTrIdx = indexOfRegex(rest, "(?i)<tr\\b");
                    int nextTableIdx = indexOfRegex(rest, "(?i)<table\\b");
                    if (nextTrIdx != -1 && (nextTableIdx == -1 || nextTrIdx < nextTableIdx)) {
                        depth = 1;
                        continue;
                    }
                    tables.add(html.substring(startContentIdx, m.start()));
                    startContentIdx = -1;
                }
            }
        }
        if (depth > 0 && startContentIdx != -1) {
            tables.add(html.substring(startContentIdx));
        }
        return tables;
    }

    private static int indexOfRegex(String text, String regex) {
        Matcher m = Pattern.compile(regex).matcher(text);
        return m.find() ? m.start() : -1;
    }

    private static String stripNestedTables(String tableContent) {
        Pattern tagPattern = Pattern.compile("</?table\\b[^>]*>", Pattern.CASE_INSENSITIVE);
        Matcher m = tagPattern.matcher(tableContent);
        int depth = 0;
        int lastCopied = 0;
        StringBuilder result = new StringBuilder();

        while (m.find()) {
            boolean isClosing = m.group(0).toLowerCase(Locale.ROOT).startsWith("</");
            if (!isClosing) {
                if (depth == 0) {
                    result.append(tableContent, lastCopied, m.start());
                }
                depth++;
            } else if (depth > 0) {
                depth--;
                if (depth == 0) {
                    lastCopied = m.end();
                }
            }
        }
        result.append(tableContent.substring(lastCopied));
        return result.toString();
    }

    private static List<String> splitTableRows(String tableContent) {
        String[] parts = tableContent.split("(?i)<tr\\b[^>]*>");
        List<String> rows = new ArrayList<>();
        Pattern cellCheck = Pattern.compile("<t[hd]\\b", Pattern.CASE_INSENSITIVE);
        for (int i = 1; i < parts.length; i++) {
            String row = parts[i].replaceAll("(?is)</tr>[\\s\\S]*$", "");
            if (cellCheck.matcher(row).find()) {
                rows.add(row);
            }
        }
        return rows;
    }

    private static List<String> extractTableHeaders(List<String> headerRows) {
        List<Map<Integer, String>> grid = new ArrayList<>();
        for (int i = 0; i < headerRows.size(); i++) {
            grid.add(new HashMap<>());
        }

        Pattern cellPattern = Pattern.compile("<t[hd]([^>]*)>([\\s\\S]*?)</t[hd]>", Pattern.CASE_INSENSITIVE);
        Pattern colspanPattern = Pattern.compile("colspan=[\"']?(\\d+)[\"']?", Pattern.CASE_INSENSITIVE);
        Pattern rowspanPattern = Pattern.compile("rowspan=[\"']?(\\d+)[\"']?", Pattern.CASE_INSENSITIVE);

        int maxCols = 0;
        for (int r = 0; r < headerRows.size(); r++) {
            int colCursor = 0;
            Matcher m = cellPattern.matcher(headerRows.get(r));
            while (m.find()) {
                while (grid.get(r).containsKey(colCursor)) {
                    colCursor++;
                }
                String attrs = m.group(1) != null ? m.group(1) : "";
                String text = cleanText(m.group(2));

                int colspan = 1;
                Matcher cm = colspanPattern.matcher(attrs);
                if (cm.find()) {
                    try {
                        colspan = Math.max(1, Integer.parseInt(cm.group(1)));
                    } catch (Exception ignored) {}
                }

                int rowspan = 1;
                Matcher rm = rowspanPattern.matcher(attrs);
                if (rm.find()) {
                    try {
                        rowspan = Math.max(1, Integer.parseInt(rm.group(1)));
                    } catch (Exception ignored) {}
                }

                for (int dr = 0; dr < rowspan && (r + dr) < headerRows.size(); dr++) {
                    for (int dc = 0; dc < colspan; dc++) {
                        grid.get(r + dr).put(colCursor + dc, text);
                    }
                }
                colCursor += colspan;
                if (colCursor > maxCols) maxCols = colCursor;
            }
        }

        List<String> combined = new ArrayList<>();
        for (int c = 0; c < maxCols; c++) {
            List<String> parts = new ArrayList<>();
            for (int r = 0; r < grid.size(); r++) {
                String val = grid.get(r).get(c);
                if (val != null && !val.isEmpty()) {
                    if (parts.isEmpty() || !parts.get(parts.size() - 1).equals(val)) {
                        parts.add(val);
                    }
                }
            }
            combined.add(String.join(" ", parts).trim());
        }
        return combined;
    }

    private static int matchHeaderKeywords(
            List<String> rawHeaders,
            List<Map.Entry<String, String>> keywordEntries,
            Map<String, Integer> outMatchedIndices
    ) {
        if (keywordEntries.isEmpty()) {
            for (int i = 0; i < rawHeaders.size(); i++) {
                outMatchedIndices.put("col_" + i, i);
            }
            return rawHeaders.size();
        }

        int score = 0;
        List<String> lowerHeaders = new ArrayList<>(rawHeaders.size());
        for (String h : rawHeaders) {
            lowerHeaders.add(h.toLowerCase(Locale.ROOT));
        }

        for (Map.Entry<String, String> entry : keywordEntries) {
            String fieldKey = entry.getKey();
            String needle = entry.getValue().toLowerCase(Locale.ROOT);
            String[] keyTokens = fieldKey.toLowerCase(Locale.ROOT).split("_");

            List<Integer> matchingIndices = new ArrayList<>();
            for (int i = 0; i < lowerHeaders.size(); i++) {
                if (lowerHeaders.get(i).contains(needle)) {
                    matchingIndices.add(i);
                }
            }

            if (!matchingIndices.isEmpty()) {
                Integer exactIdx = null;
                for (Integer idx : matchingIndices) {
                    String h = lowerHeaders.get(idx);
                    boolean allMatch = true;
                    for (String tok : keyTokens) {
                        if (!tok.isEmpty() && !h.contains(tok)) {
                            allMatch = false;
                            break;
                        }
                    }
                    if (allMatch) {
                        exactIdx = idx;
                        break;
                    }
                }
                int bestIdx = exactIdx != null ? exactIdx : matchingIndices.get(0);
                outMatchedIndices.put(fieldKey, bestIdx);
                score += (exactIdx != null ? 2 : 1);
            }
        }
        return score;
    }
}
