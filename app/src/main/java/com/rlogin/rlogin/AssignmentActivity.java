package com.rlogin.rlogin;

import android.content.Intent;
import android.content.res.Configuration;
import android.os.Bundle;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.snackbar.Snackbar;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class AssignmentActivity extends AppCompatActivity implements AssignmentAdapter.OnAssignmentActionListener {

    private static final int FILTER_PENDING = 1;
    private static final int FILTER_OVERDUE = 2;
    private static final int FILTER_COMPLETED = 3;

    private int currentFilter = FILTER_PENDING;

    private MaterialButtonToggleGroup filterToggleGroup;
    private Button btnFilterPending;
    private Button btnFilterOverdue;
    private Button btnFilterCompleted;

    private SwipeRefreshLayout swipeRefresh;
    private RecyclerView recyclerView;
    private AssignmentAdapter adapter;

    private LinearLayout layoutLoading;
    private ProgressBar progressBar;
    private TextView txtLoading;

    private LinearLayout layoutEmpty;
    private TextView txtEmptyTitle;
    private TextView txtEmptyDesc;

    private WebView hiddenWebView;
    private Db db;

    private String user;
    private String pass;
    private boolean isFetching = false;

    private final List<AssignmentItem> allAssignments = new ArrayList<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        ThemeManager.applyTheme(this);
        super.onCreate(savedInstanceState);

        boolean isDark = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        WindowInsetsControllerCompat controller = WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        if (controller != null) {
            controller.setAppearanceLightStatusBars(!isDark);
        }

        setContentView(ThemeManager.isBrutalist(this) ? R.layout.activity_assignment_brutalist : R.layout.activity_assignment);

        db = new Db(this);
        db.cleanupOldCompletedAssignments();
        String[] creds = db.getDecrypted("LMS");
        user = creds != null ? creds[0] : "";
        pass = creds != null ? creds[1] : "";

        initViews();
        loadCachedData();
        startFetch();
    }

    private void initViews() {
        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        }
        toolbar.setNavigationOnClickListener(v -> finish());

        filterToggleGroup = findViewById(R.id.filter_toggle_group);
        btnFilterPending = findViewById(R.id.btn_filter_pending);
        btnFilterOverdue = findViewById(R.id.btn_filter_overdue);
        btnFilterCompleted = findViewById(R.id.btn_filter_completed);

        filterToggleGroup.check(R.id.btn_filter_pending);
        filterToggleGroup.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (!isChecked) return;
            if (checkedId == R.id.btn_filter_pending) {
                currentFilter = FILTER_PENDING;
            } else if (checkedId == R.id.btn_filter_overdue) {
                currentFilter = FILTER_OVERDUE;
            } else if (checkedId == R.id.btn_filter_completed) {
                currentFilter = FILTER_COMPLETED;
            }
            applyFilter();
        });

        swipeRefresh = findViewById(R.id.swipe_refresh);
        swipeRefresh.setOnRefreshListener(this::startFetch);

        recyclerView = findViewById(R.id.recycler_view);
        recyclerView.setLayoutManager(new LinearLayoutManager(this));
        adapter = new AssignmentAdapter(new ArrayList<>(), this);
        recyclerView.setAdapter(adapter);

        layoutLoading = findViewById(R.id.layout_loading);
        progressBar = findViewById(R.id.progress_bar);
        txtLoading = findViewById(R.id.txt_loading);

        layoutEmpty = findViewById(R.id.layout_empty);
        txtEmptyTitle = findViewById(R.id.txt_empty_title);
        txtEmptyDesc = findViewById(R.id.txt_empty_desc);

        hiddenWebView = findViewById(R.id.hidden_web_view);
        if (hiddenWebView != null) {
            hiddenWebView.setVisibility(View.GONE);
        }
    }

    private void loadCachedData() {
        String cacheJson = db.getAssignmentCache();
        if (cacheJson != null && !cacheJson.isEmpty()) {
            parseAndPopulateList(cacheJson);
        }
    }

    private void startFetch() {
        if (user == null || pass == null || user.isEmpty() || pass.isEmpty()) {
            Toast.makeText(this, "LMS credentials not found", Toast.LENGTH_SHORT).show();
            if (swipeRefresh.isRefreshing()) swipeRefresh.setRefreshing(false);
            return;
        }
        if (isFetching) {
            return;
        }
        isFetching = true;

        if (allAssignments.isEmpty()) {
            layoutLoading.setVisibility(View.VISIBLE);
            txtLoading.setText("Connecting to LMS Moodle...");
            recyclerView.setVisibility(View.GONE);
            layoutEmpty.setVisibility(View.GONE);
        }

        java.util.concurrent.Executors.newSingleThreadExecutor().execute(() -> {
            try {
                String json = MoodleApiClient.fetchAssignmentsJson(
                        user, pass, msg -> runOnUiThread(() -> txtLoading.setText(msg)));
                runOnUiThread(() -> {
                    isFetching = false;
                    if (isFinishing() || isDestroyed()) return;
                    handleAssignmentsJson(json);
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    isFetching = false;
                    if (isFinishing() || isDestroyed()) return;
                    if (swipeRefresh.isRefreshing()) {
                        swipeRefresh.setRefreshing(false);
                    }
                    if (allAssignments.isEmpty()) {
                        layoutLoading.setVisibility(View.GONE);
                        String msg = e.getMessage() != null && !e.getMessage().isEmpty()
                                ? e.getMessage()
                                : "Please verify your LMS credentials and internet connection.";
                        showEmptyState("Unable to Load Assignments", msg);
                    } else {
                        Toast.makeText(this, "Sync failed: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                    }
                });
            }
        });
    }

    private void handleAssignmentsJson(String json) {
        if (swipeRefresh.isRefreshing()) {
            swipeRefresh.setRefreshing(false);
        }

        if (json == null || json.isEmpty()) {
            if (allAssignments.isEmpty()) {
                layoutLoading.setVisibility(View.GONE);
                showEmptyState("No response from Moodle", "Please verify your LMS credentials and try again.");
            }
            return;
        }

        db.saveAssignmentCache(json);
        parseAndPopulateList(json);
    }

    private void parseAndPopulateList(String json) {
        try {
            JSONArray arr = new JSONArray(json);
            Set<String> manuallyClosedIds = db.getClosedAssignmentIds();

            allAssignments.clear();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject obj = arr.getJSONObject(i);
                String id = obj.optString("id");
                String title = obj.optString("title");
                String course = obj.optString("courseName");
                long dueTimestamp = obj.optLong("dueTimestamp", 0);
                String formattedDate = obj.optString("formattedDueDate");
                String url = obj.optString("submissionUrl");
                String activityType = obj.optString("activityType", "assign");
                boolean isSubmitted = obj.optBoolean("isSubmitted", false);
                boolean isManuallyClosed = manuallyClosedIds.contains(id);

                if (isSubmitted) {
                    db.markAssignmentAutoClosed(id, title, course, dueTimestamp);
                } else if (!isManuallyClosed) {
                    db.removeIfAutoClosed(id);
                }

                allAssignments.add(new AssignmentItem(
                        id, title, course, dueTimestamp, formattedDate, url, activityType, isSubmitted, isManuallyClosed
                ));
            }

            // Sort: dated items soonest first, then undated tasks
            Collections.sort(allAssignments, (a, b) -> {
                if (a.getDueTimestamp() > 0 && b.getDueTimestamp() > 0) {
                    return Long.compare(a.getDueTimestamp(), b.getDueTimestamp());
                } else if (a.getDueTimestamp() > 0) {
                    return -1;
                } else if (b.getDueTimestamp() > 0) {
                    return 1;
                } else {
                    return a.getTitle().compareToIgnoreCase(b.getTitle());
                }
            });

            layoutLoading.setVisibility(View.GONE);
            updateFilterCounts();
            applyFilter();

        } catch (Exception e) {
            if (allAssignments.isEmpty()) {
                layoutLoading.setVisibility(View.GONE);
                showEmptyState("Failed to parse assignments", e.getMessage());
            }
        }
    }

    private void updateFilterCounts() {
        int pending = 0;
        int overdue = 0;
        int completed = 0;

        long now = System.currentTimeMillis();
        long thirtyDaysMillis = 30L * 24L * 3600L * 1000L;

        for (AssignmentItem item : allAssignments) {
            if (item.isClosed()) {
                if (item.getDueTimestamp() <= 0 || (now - item.getDueTimestamp() * 1000L) <= thirtyDaysMillis || item.isManuallyClosed()) {
                    completed++;
                }
            } else if (item.getState() == AssignmentItem.STATE_OVERDUE) {
                overdue++;
            } else {
                pending++;
            }
        }

        btnFilterPending.setText("Pending (" + pending + ")");
        btnFilterOverdue.setText("Overdue (" + overdue + ")");
        btnFilterCompleted.setText("Completed (" + completed + ")");
    }

    private void applyFilter() {
        List<AssignmentItem> filtered = new ArrayList<>();
        long now = System.currentTimeMillis();
        long thirtyDaysMillis = 30L * 24L * 3600L * 1000L;

        for (AssignmentItem item : allAssignments) {
            if (currentFilter == FILTER_COMPLETED) {
                if (item.isClosed()) {
                    // Retain completed assignments within 30 days (always retain manually closed tasks)
                    if (item.getDueTimestamp() > 0 && (now - item.getDueTimestamp() * 1000L) > thirtyDaysMillis && !item.isManuallyClosed()) {
                        continue;
                    }
                    filtered.add(item);
                }
            } else if (currentFilter == FILTER_OVERDUE) {
                if (!item.isClosed() && item.getState() == AssignmentItem.STATE_OVERDUE) {
                    filtered.add(item);
                }
            } else { // FILTER_PENDING
                if (!item.isClosed() && item.getState() != AssignmentItem.STATE_OVERDUE) {
                    filtered.add(item);
                }
            }
        }

        if (currentFilter == FILTER_COMPLETED) {
            Collections.sort(filtered, (a, b) -> {
                if (a.getDueTimestamp() > 0 && b.getDueTimestamp() > 0) {
                    return Long.compare(b.getDueTimestamp(), a.getDueTimestamp());
                } else if (a.getDueTimestamp() > 0) {
                    return -1;
                } else if (b.getDueTimestamp() > 0) {
                    return 1;
                } else {
                    return a.getTitle().compareToIgnoreCase(b.getTitle());
                }
            });
        }

        if (filtered.isEmpty()) {
            recyclerView.setVisibility(View.GONE);
            if (currentFilter == FILTER_COMPLETED) {
                showEmptyState("No Completed Assignments", "Assignments you submit or mark as done will appear here.");
            } else if (currentFilter == FILTER_OVERDUE) {
                showEmptyState("No Overdue Assignments", "Great job! You have no missed deadlines.");
            } else {
                showEmptyState("All Caught Up!", "No pending assignments due at the moment.");
            }
        } else {
            layoutEmpty.setVisibility(View.GONE);
            recyclerView.setVisibility(View.VISIBLE);
            adapter.updateList(filtered);
        }
    }

    private void showEmptyState(String title, String desc) {
        layoutEmpty.setVisibility(View.VISIBLE);
        txtEmptyTitle.setText(title);
        txtEmptyDesc.setText(desc);
    }

    @Override
    public void onOpenAssignment(AssignmentItem item) {
        String targetUrl = item.getSubmissionUrl();
        if (targetUrl == null || targetUrl.isEmpty()) {
            targetUrl = "https://lms.rajagiri.edu/my/";
        }

        Intent intent = new Intent(this, WebActivity.class);
        intent.putExtra("site", "LMS: " + item.getTitle());
        intent.putExtra("cred_site", "LMS");
        intent.putExtra("url", targetUrl);
        startActivity(intent);
    }

    @Override
    public void onToggleDone(AssignmentItem item) {
        boolean willClose = !item.isClosed();
        if (willClose) {
            db.markAssignmentClosed(item.getId(), item.getTitle(), item.getCourseName(), "MANUAL_CLOSED", item.getDueTimestamp());
            item.setManuallyClosed(true);

            Snackbar.make(recyclerView, "Marked as completed", Snackbar.LENGTH_LONG)
                    .setAction("UNDO", v -> {
                        db.unmarkAssignmentClosed(item.getId());
                        item.setManuallyClosed(false);
                        updateFilterCounts();
                        applyFilter();
                    })
                    .show();
        } else {
            db.unmarkAssignmentClosed(item.getId());
            item.setManuallyClosed(false);
            item.setSubmitted(false);

            Snackbar.make(recyclerView, "Restored to Pending", Snackbar.LENGTH_SHORT).show();
        }

        updateFilterCounts();
        applyFilter();
    }
}
