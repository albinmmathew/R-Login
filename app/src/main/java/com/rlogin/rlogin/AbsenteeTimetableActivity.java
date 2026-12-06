package com.rlogin.rlogin;

import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TableLayout;
import android.widget.TableRow;
import android.widget.TextView;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButtonToggleGroup;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class AbsenteeTimetableActivity extends AppCompatActivity implements AbsenteeDayAdapter.OnSlotClickListener {

    private String user;
    private String pass;

    private View controlsContainer;
    private MaterialButtonToggleGroup toggleViewMode;
    private Button btnFilterCourse;
    private View layoutLoading;
    private TextView txtLoading;
    private View cardError;
    private TextView txtErrorMessage;
    private View scrollContent;
    private TextView txtTotalHours;
    private TextView txtPresentHours;
    private TextView txtOverallPct;
    private TextView txtLastUpdated;
    private TextView txtEmpty;
    private RecyclerView recyclerDays;
    private View scrollMatrix;
    private TableLayout tableMatrix;
    private WebView hiddenWebView;

    private AbsenteeDayAdapter dayAdapter;
    private AbsenteeTimetableParser.TimetableData fullData = null;
    private String selectedCourseFilter = null; // null = All Courses
    private boolean isMatrixMode = false;

    private boolean autoLoggedIn = false;
    private int discoveryStep = 0;
    private boolean triggeredOk = false;
    private boolean scraped = false;
    private final Handler timeoutHandler = new Handler(Looper.getMainLooper());
    private Runnable timeoutRunnable;

    public class Bridge {
        @JavascriptInterface
        public void onTimetableData(String json) {
            runOnUiThread(() -> handleTimetableJson(json));
        }

        @JavascriptInterface
        public void onTimetableError(String error) {
            runOnUiThread(() -> showError(error));
        }

        @JavascriptInterface
        public void onTimetableNextDiscovery() {
            runOnUiThread(() -> advanceDiscovery());
        }
    }

    private void advanceDiscovery() {
        if (scraped || isFinishing() || isDestroyed()) return;
        discoveryStep++;
        if (discoveryStep == 1) {
            hiddenWebView.loadUrl("https://fedena.rajagiri.edu/student_attendance");
        } else if (discoveryStep == 2) {
            hiddenWebView.loadUrl("https://fedena.rajagiri.edu/attendance_reports/consolidated_attendance_report");
        } else {
            showError("Could not locate your student attendance report link in Fedena. Please open the portal manually.");
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        ThemeManager.applyTheme(this);
        super.onCreate(savedInstanceState);

        boolean isDark = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        WindowInsetsControllerCompat controller = WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        if (controller != null) {
            controller.setAppearanceLightStatusBars(!isDark);
        }

        setContentView(ThemeManager.isBrutalist(this)
                ? R.layout.activity_absentee_timetable_brutalist
                : R.layout.activity_absentee_timetable);

        String[] creds = new Db(this).getDecrypted("FEDENA");
        user = creds != null ? creds[0] : "";
        pass = creds != null ? creds[1] : "";

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        }
        toolbar.setNavigationOnClickListener(v -> finish());

        controlsContainer = findViewById(R.id.controls_container);
        toggleViewMode = findViewById(R.id.toggle_view_mode);
        btnFilterCourse = findViewById(R.id.btn_filter_course);
        layoutLoading = findViewById(R.id.layout_loading);
        txtLoading = findViewById(R.id.txt_loading);
        cardError = findViewById(R.id.card_error);
        txtErrorMessage = findViewById(R.id.txt_error_message);
        scrollContent = findViewById(R.id.scroll_content);
        txtTotalHours = findViewById(R.id.txt_total_hours);
        txtPresentHours = findViewById(R.id.txt_present_hours);
        txtOverallPct = findViewById(R.id.txt_overall_pct);
        txtLastUpdated = findViewById(R.id.txt_last_updated);
        txtEmpty = findViewById(R.id.txt_empty);
        recyclerDays = findViewById(R.id.recycler_days);
        recyclerDays.setLayoutManager(new LinearLayoutManager(this));
        dayAdapter = new AbsenteeDayAdapter(this);
        recyclerDays.setAdapter(dayAdapter);

        scrollMatrix = findViewById(R.id.scroll_matrix);
        tableMatrix = findViewById(R.id.table_matrix);

        Button btnSync = findViewById(R.id.btn_sync);
        btnSync.setOnClickListener(v -> startFetch());

        Button btnRetry = findViewById(R.id.btn_retry);
        btnRetry.setOnClickListener(v -> startFetch());

        Button btnOpenPortal = findViewById(R.id.btn_open_portal);
        btnOpenPortal.setOnClickListener(v -> {
            Intent i = new Intent(this, WebActivity.class);
            i.putExtra("site", "FEDENA");
            i.putExtra("cred_site", "FEDENA");
            i.putExtra("url", "https://fedena.rajagiri.edu/");
            startActivity(i);
        });

        toggleViewMode.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (!isChecked) return;
            isMatrixMode = (checkedId == R.id.btn_mode_matrix);
            renderCurrentView();
        });

        btnFilterCourse.setOnClickListener(v -> showCourseFilterDialog());

        hiddenWebView = findViewById(R.id.hidden_web_view);
        WebSettings ws = hiddenWebView.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        hiddenWebView.addJavascriptInterface(new Bridge(), "Bridge");

        startFetch();
    }

    private void startFetch() {
        if (user.isEmpty() || pass.isEmpty()) {
            showError("Fedena credentials are not configured.");
            return;
        }

        autoLoggedIn = false;
        discoveryStep = 0;
        triggeredOk = false;
        scraped = false;

        if (timeoutRunnable != null) {
            timeoutHandler.removeCallbacks(timeoutRunnable);
        }
        timeoutRunnable = () -> {
            if (!scraped && !isFinishing() && !isDestroyed()) {
                showError("Timed out while loading Fedena absentee timetable. Please check your connection or open the portal.");
            }
        };
        timeoutHandler.postDelayed(timeoutRunnable, 25000);

        controlsContainer.setVisibility(View.GONE);
        scrollContent.setVisibility(View.GONE);
        cardError.setVisibility(View.GONE);
        layoutLoading.setVisibility(View.VISIBLE);
        txtLoading.setText("Connecting to Fedena...");

        String u = user.replace("'", "\\'").replace("\"", "\\\"");
        String p = pass.replace("'", "\\'").replace("\"", "\\\"");

        String loginJs = "javascript:(function(){" +
                "var body = document.body ? document.body.innerHTML : '';" +
                "if(body.indexOf('Invalid username or password') > -1){" +
                "  if(window.Bridge) window.Bridge.onTimetableError('Invalid Fedena username or password.');" +
                "  return;" +
                "}" +
                "var u=document.querySelector('#user_username, input[name=\"user[username]\"], input[name=\"username\"], #username, input[type=\"text\"]');" +
                "var p=document.querySelector('#user_password, input[name=\"user[password]\"], input[name=\"password\"], #password, input[type=\"password\"]');" +
                "var s=document.querySelector('input[type=\"submit\"], button[type=\"submit\"], input[name=\"commit\"], #loginbtn');" +
                "if(u && p && s){ u.value='" + u + "'; p.value='" + p + "'; s.click(); }" +
                "})();";

        String discoverJs = "javascript:(function(){" +
                "var html = document.documentElement ? document.documentElement.innerHTML : '';" +
                "var mAtt = html.match(/student_attendance\\/student\\/(\\d+)/i);" +
                "if(mAtt){ window.location.href = 'https://fedena.rajagiri.edu/student_attendance/student/' + mAtt[1]; return; }" +
                "var mProf = html.match(/student\\/profile\\/(\\d+)/i);" +
                "if(mProf){ window.location.href = 'https://fedena.rajagiri.edu/student_attendance/student/' + mProf[1]; return; }" +
                "if(window.Bridge) window.Bridge.onTimetableNextDiscovery();" +
                "})();";

        String submitAndScrapeJs = "javascript:(function(){" +
                "function extract(){" +
                "  var bodyText = document.body ? document.body.innerText : '';" +
                "  var totalMatch = bodyText.match(/TOTAL WORKING HOURS\\s*:\\s*([0-9.]+)/i);" +
                "  var presMatch = bodyText.match(/TOTAL PRESENT\\s*:\\s*([0-9.]+)/i);" +
                "  var pctMatch = bodyText.match(/PERCENTAGE\\s*:\\s*([0-9.]+%?)/i);" +
                "  var updMatch = bodyText.match(/Last updated at\\s*:\\s*([^\\n\\r]+)/i);" +
                "  var rows = [];" +
                "  var tables = document.querySelectorAll('table');" +
                "  tables.forEach(function(t){" +
                "    var trs = t.querySelectorAll('tr');" +
                "    if(trs.length < 2) return;" +
                "    var hRowIdx = -1, dIdx=-1, sIdx=-1, cIdx=-1, tIdx=-1, rIdx=-1;" +
                "    var maxHdrScan = Math.min(trs.length, 5);" +
                "    for(var hr=0; hr<maxHdrScan; hr++){" +
                "      if(trs[hr].querySelector('table')) continue;" +
                "      var hdrs = [];" +
                "      trs[hr].querySelectorAll('th, td').forEach(function(c){ hdrs.push((c.textContent||'').trim().toLowerCase()); });" +
                "      var td=-1, ts=-1, tc=-1, tt=-1, tr=-1;" +
                "      for(var i=0;i<hdrs.length;i++){" +
                "        var h = hdrs[i];" +
                "        if(h.indexOf('date')>-1) td=i;" +
                "        else if(h.indexOf('status')>-1) ts=i;" +
                "        else if(h.indexOf('course')>-1 || h.indexOf('subject')>-1) tc=i;" +
                "        else if(h.indexOf('timing')>-1 || h.indexOf('hour')>-1 || h.indexOf('period')>-1) tt=i;" +
                "        else if(h.indexOf('reason')>-1) tr=i;" +
                "      }" +
                "      if(td !== -1 && (tc !== -1 || tt !== -1)){" +
                "        hRowIdx = hr; dIdx = td; sIdx = ts; cIdx = tc; tIdx = tt; rIdx = tr;" +
                "        break;" +
                "      }" +
                "    }" +
                "    if(hRowIdx === -1) return;" +
                "    for(var r=hRowIdx+1;r<trs.length;r++){" +
                "      if(trs[r].querySelector('table')) continue;" +
                "      var tds = trs[r].querySelectorAll('td');" +
                "      if(tds.length < 3) continue;" +
                "      rows.push({" +
                "        date: dIdx>=0 && tds[dIdx] ? tds[dIdx].textContent.trim() : ''," +
                "        status: sIdx>=0 && tds[sIdx] ? tds[sIdx].textContent.trim() : ''," +
                "        course: cIdx>=0 && tds[cIdx] ? tds[cIdx].textContent.trim() : ''," +
                "        classTiming: tIdx>=0 && tds[tIdx] ? tds[tIdx].textContent.trim() : ''," +
                "        reason: rIdx>=0 && tds[rIdx] ? tds[rIdx].textContent.trim() : ''" +
                "      });" +
                "    }" +
                "  });" +
                "  if(rows.length === 0){" +
                "    document.querySelectorAll('tr').forEach(function(tr){" +
                "      if(tr.querySelector('table')) return;" +
                "      var tds = tr.querySelectorAll('td');" +
                "      if(tds.length >= 4){" +
                "        var dTxt = (tds[0].textContent||'').trim();" +
                "        if(/^\\d{1,2}[-\\/]\\d{1,2}[-\\/]\\d{2,4}$/.test(dTxt)){" +
                "          rows.push({" +
                "            date: dTxt," +
                "            status: (tds[1].textContent||'').trim()," +
                "            course: (tds[2].textContent||'').trim()," +
                "            classTiming: (tds[3].textContent||'').trim()," +
                "            reason: tds[4] ? (tds[4].textContent||'').trim() : ''" +
                "          });" +
                "        }" +
                "      }" +
                "    });" +
                "  }" +
                "  return { hasSummary: !!(totalMatch || presMatch || pctMatch), rows: rows, summary: {" +
                "    totalWorkingHours: totalMatch ? totalMatch[1] : '-'," +
                "    totalPresent: presMatch ? presMatch[1] : '-'," +
                "    percentage: pctMatch ? (pctMatch[1].indexOf('%')>-1 ? pctMatch[1] : pctMatch[1]+'%') : '-'," +
                "    lastUpdated: updMatch ? updMatch[1].trim() : ''" +
                "  }};" +
                "}" +
                "var initial = extract();" +
                "if(initial.rows.length > 0){" +
                "  window.Bridge.onTimetableData(JSON.stringify(initial));" +
                "  return;" +
                "}" +
                "function selectOption(matchFn){" +
                "  var selects = document.querySelectorAll('select');" +
                "  selects.forEach(function(sel){" +
                "    for(var i=0;i<sel.options.length;i++){" +
                "      var txt = (sel.options[i].textContent||'').trim().toLowerCase();" +
                "      if(matchFn(txt)){" +
                "        if(sel.selectedIndex !== i){" +
                "          sel.selectedIndex = i;" +
                "          sel.dispatchEvent(new Event('change', {bubbles:true}));" +
                "        }" +
                "        break;" +
                "      }" +
                "    }" +
                "  });" +
                "}" +
                "function clickOk(){" +
                "  var btn = document.querySelector('input[type=\"submit\"], button[type=\"submit\"], input[name=\"commit\"]');" +
                "  if(!btn){" +
                "    var cands = document.querySelectorAll('button, input[type=\"button\"], input[type=\"image\"], a.submit_button, a');" +
                "    for(var i=0;i<cands.length;i++){" +
                "      var lbl = ((cands[i].textContent||cands[i].value||'').trim()).toLowerCase();" +
                "      if(lbl === 'ok' || lbl.indexOf('ok') > -1 && lbl.length <= 8){ btn = cands[i]; break; }" +
                "    }" +
                "  }" +
                "  if(btn){ btn.click(); }" +
                "}" +
                "selectOption(function(t){ return t === 'all courses' || t.indexOf('all course') === 0; });" +
                "selectOption(function(t){ return t === 'overall'; });" +
                "setTimeout(function(){" +
                "  clickOk();" +
                "  var attempts = 0;" +
                "  var timer = setInterval(function(){" +
                "    attempts++;" +
                "    var res = extract();" +
                "    if(res.rows.length > 0){" +
                "      clearInterval(timer);" +
                "      window.Bridge.onTimetableData(JSON.stringify(res));" +
                "      return;" +
                "    }" +
                "    if(attempts === 12){ clickOk(); }" +
                "    if(attempts >= 28){" +
                "      clearInterval(timer);" +
                "      window.Bridge.onTimetableData(JSON.stringify(res));" +
                "    }" +
                "  }, 350);" +
                "}, 450);" +
                "})();";

        hiddenWebView.setWebViewClient(new WebViewClient() {
            @Override
            public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                super.onReceivedError(view, request, error);
                if (request != null && request.isForMainFrame() && !scraped) {
                    showError("Network error while connecting to Fedena. Please check your internet connection.");
                }
            }

            @Override
            public void onPageFinished(WebView view, String loadedUrl) {
                super.onPageFinished(view, loadedUrl);
                if (loadedUrl == null || scraped) return;

                if (loadedUrl.contains("login") || loadedUrl.equals("https://fedena.rajagiri.edu/")) {
                    if (!autoLoggedIn) {
                        autoLoggedIn = true;
                        txtLoading.setText("Authenticating with Fedena...");
                        view.evaluateJavascript(loginJs, null);
                    } else {
                        view.evaluateJavascript(loginJs, null);
                    }
                    return;
                }

                if (loadedUrl.contains("student_attendance/student/")) {
                    txtLoading.setText("Loading overall absentee report...");
                    view.evaluateJavascript(submitAndScrapeJs, null);
                    return;
                }

                txtLoading.setText("Locating student attendance report...");
                view.evaluateJavascript(discoverJs, null);
            }
        });

        hiddenWebView.loadUrl("https://fedena.rajagiri.edu/user/dashboard");
    }

    private void handleTimetableJson(String json) {
        if (scraped) return;
        scraped = true;
        if (timeoutRunnable != null) timeoutHandler.removeCallbacks(timeoutRunnable);
        try {
            fullData = AbsenteeTimetableParser.parseTimetableJson(json);
            selectedCourseFilter = null;
            updateCourseFilterButton();

            layoutLoading.setVisibility(View.GONE);
            cardError.setVisibility(View.GONE);
            controlsContainer.setVisibility(View.VISIBLE);
            scrollContent.setVisibility(View.VISIBLE);

            txtTotalHours.setText(fullData.summary.totalWorkingHours);
            txtPresentHours.setText(fullData.summary.totalPresent);
            txtOverallPct.setText(fullData.summary.percentage);
            if (fullData.summary.lastUpdated != null && !fullData.summary.lastUpdated.isEmpty()) {
                txtLastUpdated.setVisibility(View.VISIBLE);
                txtLastUpdated.setText("Last updated: " + fullData.summary.lastUpdated);
            } else {
                txtLastUpdated.setVisibility(View.GONE);
            }

            renderCurrentView();
        } catch (Exception e) {
            showError("Failed to parse absentee timetable: " + e.getMessage());
        }
    }

    private void renderCurrentView() {
        if (fullData == null) return;

        List<AbsenteeTimetableParser.DayGroup> visibleDays = new ArrayList<>();
        for (AbsenteeTimetableParser.DayGroup dg : fullData.dayGroups) {
            if (selectedCourseFilter == null) {
                visibleDays.add(dg);
            } else {
                List<AbsenteeTimetableParser.AbsentEntry> matching = new ArrayList<>();
                for (AbsenteeTimetableParser.AbsentEntry e : dg.entries) {
                    if (selectedCourseFilter.equalsIgnoreCase(e.course)) {
                        matching.add(e);
                    }
                }
                if (!matching.isEmpty()) {
                    AbsenteeTimetableParser.TimetableData sub =
                            AbsenteeTimetableParser.buildTimetableData(fullData.summary, matching);
                    if (!sub.dayGroups.isEmpty()) {
                        visibleDays.add(sub.dayGroups.get(0));
                    }
                }
            }
        }

        if (visibleDays.isEmpty()) {
            txtEmpty.setVisibility(View.VISIBLE);
            recyclerDays.setVisibility(View.GONE);
            scrollMatrix.setVisibility(View.GONE);
            return;
        }
        txtEmpty.setVisibility(View.GONE);

        if (isMatrixMode) {
            recyclerDays.setVisibility(View.GONE);
            scrollMatrix.setVisibility(View.VISIBLE);
            populateMatrix(visibleDays, fullData.hourSlots);
        } else {
            scrollMatrix.setVisibility(View.GONE);
            recyclerDays.setVisibility(View.VISIBLE);
            dayAdapter.updateData(visibleDays, fullData.hourSlots);
        }
    }

    private void populateMatrix(
            List<AbsenteeTimetableParser.DayGroup> days,
            List<AbsenteeTimetableParser.HourSlot> slots
    ) {
        tableMatrix.removeAllViews();
        boolean isBrutalist = ThemeManager.isBrutalist(this);
        float density = getResources().getDisplayMetrics().density;
        boolean compactFit = slots.size() <= 8;
        tableMatrix.setShrinkAllColumns(compactFit);
        tableMatrix.setStretchAllColumns(true);

        int padH = (int) ((compactFit ? 3 : 8) * density);
        int padV = (int) (8 * density);

        // Header Row
        TableRow headerRow = new TableRow(this);
        headerRow.addView(makeMatrixCell("DATE", null, true, false, false, isBrutalist, compactFit, padH, padV, density));
        for (AbsenteeTimetableParser.HourSlot slot : slots) {
            int dash = slot.timing.indexOf('-');
            String start = dash > 0 ? slot.timing.substring(0, dash).trim() : slot.timing;
            headerRow.addView(makeMatrixCell(slot.label + "\n" + start, null, true, false, false,
                    isBrutalist, compactFit, padH, padV, density));
        }
        tableMatrix.addView(headerRow);

        // Data Rows
        for (AbsenteeTimetableParser.DayGroup dg : days) {
            TableRow row = new TableRow(this);
            String displayDate = compactFit ? compactDate(dg.date) : dg.date;
            row.addView(makeMatrixCell(displayDate, null, false, false, false,
                    isBrutalist, compactFit, padH, padV, density));

            for (AbsenteeTimetableParser.HourSlot slot : slots) {
                AbsenteeTimetableParser.AbsentEntry entry = dg.slotToEntry.get(slot.timing);
                boolean isMissed = entry != null;
                boolean isOd = isMissed && entry.status != null
                        && (entry.status.toLowerCase(Locale.ROOT).contains("duty")
                        || entry.status.toLowerCase(Locale.ROOT).contains("od")
                        || entry.status.toLowerCase(Locale.ROOT).contains("leave"));
                String label = isMissed ? AbsenteeTimetableParser.abbreviateCourse(entry.course) : "·";
                TextView cell = makeMatrixCell(label, entry, false, isMissed, isOd,
                        isBrutalist, compactFit, padH, padV, density);
                row.addView(cell);
            }
            tableMatrix.addView(row);
        }
    }

    private static String compactDate(String date) {
        if (date == null) return "";
        // Convert dd-MM-yyyy or dd/MM/yyyy -> dd-MM-yy to fit all hours in one row
        if (date.length() == 10 && (date.charAt(2) == '-' || date.charAt(2) == '/')
                && (date.charAt(5) == '-' || date.charAt(5) == '/')) {
            return date.substring(0, 6) + date.substring(8);
        }
        return date;
    }

    private TextView makeMatrixCell(
            String text,
            AbsenteeTimetableParser.AbsentEntry entry,
            boolean isHeader,
            boolean isMissed,
            boolean isOd,
            boolean isBrutalist,
            boolean compactFit,
            int padH,
            int padV,
            float density
    ) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(padH, padV, padH, padV);
        if (compactFit) {
            tv.setTextSize(isHeader ? 9f : 10f);
            if (!isHeader) {
                tv.setSingleLine(true);
            }
        } else {
            tv.setTextSize(isHeader ? 10.5f : 11.5f);
        }
        if (isHeader || isMissed) {
            tv.setTypeface(isBrutalist ? Typeface.MONOSPACE : Typeface.DEFAULT, Typeface.BOLD);
        }

        GradientDrawable bg = new GradientDrawable();
        bg.setStroke((int) (1 * density), isBrutalist ? 0xFF1A1616 : 0x22002868);
        if (isHeader) {
            bg.setColor(isBrutalist ? 0xFFEAD97F : 0xFFE8EEF5);
            tv.setTextColor(isBrutalist ? 0xFF1A1616 : 0xFF002868);
        } else if (isMissed) {
            if (isOd) {
                bg.setColor(isBrutalist ? 0xFFE9A86C : 0x22FF9800);
                tv.setTextColor(isBrutalist ? 0xFF1A1616 : 0xFFE65100);
            } else {
                bg.setColor(isBrutalist ? 0xFFFFE4E6 : 0x1AF44336);
                tv.setTextColor(isBrutalist ? 0xFFD52C36 : 0xFFC62828);
            }
            tv.setClickable(true);
            tv.setFocusable(true);
            tv.setOnClickListener(v -> onSlotClick(entry));
        } else {
            bg.setColor(isBrutalist ? 0xFFFFFDF0 : 0xFFFFFFFF);
            tv.setTextColor(isBrutalist
                    ? ContextCompat.getColor(this, R.color.neo_muted)
                    : 0xFF94A3B8);
        }
        tv.setBackground(bg);
        return tv;
    }

    private void showCourseFilterDialog() {
        if (fullData == null || fullData.courses.isEmpty()) return;

        boolean isBrutalist = ThemeManager.isBrutalist(this);
        int dialogLayout = isBrutalist ? R.layout.dialog_exam_picker_brutalist : R.layout.dialog_exam_picker;
        int optionLayout = isBrutalist ? R.layout.item_exam_option_brutalist : R.layout.item_exam_option;

        LayoutInflater inflater = LayoutInflater.from(this);
        View dialogView = inflater.inflate(dialogLayout, null);
        AlertDialog dialog = new AlertDialog.Builder(this).setView(dialogView).create();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }

        TextView txtCount = dialogView.findViewById(R.id.txt_exam_count);
        if (txtCount != null) {
            txtCount.setText(isBrutalist ? "FILTER BY COURSE" : "Filter absentee hours by course");
        }

        LinearLayout container = dialogView.findViewById(R.id.container_exam_options);
        ScrollView scroll = dialogView.findViewById(R.id.scroll_exam_list);

        List<String> options = new ArrayList<>();
        options.add(null); // All Courses
        options.addAll(fullData.courses);

        TypedValue primaryVal = new TypedValue();
        TypedValue containerVal = new TypedValue();
        getTheme().resolveAttribute(androidx.appcompat.R.attr.colorPrimary, primaryVal, true);
        getTheme().resolveAttribute(com.google.android.material.R.attr.colorPrimaryContainer, containerVal, true);

        for (String courseOpt : options) {
            View optView = inflater.inflate(optionLayout, container, false);
            TextView txtTitle = optView.findViewById(R.id.txt_option_title);
            TextView txtCheck = optView.findViewById(R.id.txt_option_check);
            boolean isSelected = (courseOpt == null && selectedCourseFilter == null)
                    || (courseOpt != null && courseOpt.equals(selectedCourseFilter));

            txtTitle.setText(courseOpt == null ? "All Courses" : courseOpt);
            txtCheck.setVisibility(isSelected ? View.VISIBLE : View.GONE);

            if (isBrutalist) {
                optView.setBackgroundResource(isSelected ? R.drawable.bg_neo_card_mint : R.drawable.bg_neo_input);
            } else if (optView instanceof com.google.android.material.card.MaterialCardView && isSelected) {
                com.google.android.material.card.MaterialCardView card =
                        (com.google.android.material.card.MaterialCardView) optView;
                card.setCardBackgroundColor(containerVal.data);
                card.setStrokeColor(primaryVal.data);
                card.setStrokeWidth((int) (2 * getResources().getDisplayMetrics().density));
                txtTitle.setTextColor(primaryVal.data);
                txtTitle.setTypeface(Typeface.DEFAULT_BOLD);
            }

            optView.setOnClickListener(v -> {
                dialog.dismiss();
                selectedCourseFilter = courseOpt;
                updateCourseFilterButton();
                renderCurrentView();
            });
            container.addView(optView);
        }

        Button btnClose = dialogView.findViewById(R.id.btn_close_picker);
        if (btnClose != null) btnClose.setOnClickListener(v -> dialog.dismiss());

        dialog.setOnShowListener(d -> {
            if (scroll != null) {
                int maxHeight = (int) (getResources().getDisplayMetrics().heightPixels * 0.50f);
                if (scroll.getHeight() > maxHeight) {
                    scroll.getLayoutParams().height = maxHeight;
                    scroll.requestLayout();
                }
            }
        });
        dialog.show();
    }

    private void updateCourseFilterButton() {
        boolean isBrutalist = ThemeManager.isBrutalist(this);
        if (selectedCourseFilter == null) {
            btnFilterCourse.setText(isBrutalist ? "ALL COURSES ▾" : "All Courses ▾");
        } else {
            btnFilterCourse.setText(AbsenteeTimetableParser.abbreviateCourse(selectedCourseFilter) + " ▾");
        }
    }

    @Override
    public void onSlotClick(AbsenteeTimetableParser.AbsentEntry entry) {
        StringBuilder details = new StringBuilder();
        details.append("**Date:** ").append(entry.date).append("\n\n");
        details.append("**Course:** ").append(entry.course.isEmpty() ? "-" : entry.course).append("\n\n");
        details.append("**Class Timing:** ").append(entry.rawTiming.isEmpty() ? "-" : entry.rawTiming).append("\n\n");
        details.append("**Status:** ").append(entry.status.isEmpty() ? "-" : entry.status).append("\n\n");
        details.append("**Reason:** ").append(entry.reason.isEmpty() ? "No reason recorded" : entry.reason);

        AppDialog.show(
                this,
                R.drawable.ic_school,
                ThemeManager.isBrutalist(this) ? "MISSED HOUR DETAILS" : "Missed Hour Details",
                entry.date,
                GitHubUpdater.formatMarkdown(details.toString()),
                null,
                null
        );
    }

    private void showError(String msg) {
        if (timeoutRunnable != null) timeoutHandler.removeCallbacks(timeoutRunnable);
        layoutLoading.setVisibility(View.GONE);
        scrollContent.setVisibility(View.GONE);
        controlsContainer.setVisibility(View.GONE);
        cardError.setVisibility(View.VISIBLE);
        txtErrorMessage.setText(msg);
    }

    @Override
    protected void onDestroy() {
        if (timeoutRunnable != null) timeoutHandler.removeCallbacks(timeoutRunnable);
        super.onDestroy();
    }
}
