package com.rlogin.rlogin;

import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.google.android.material.appbar.MaterialToolbar;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;

public class MarksheetActivity extends AppCompatActivity {

    private String user;
    private String pass;

    private View selectorContainer;
    private Button btnSelectExam;
    private Button btnSync;
    private View layoutLoading;
    private TextView txtLoading;
    private View cardError;
    private TextView txtErrorMessage;
    private View scrollContent;
    private View cardStudentHeader;
    private LinearLayout containerStudentHeader;
    private Button btnDownloadPdf;
    private RecyclerView recyclerView;

    private final List<FedenaHtmlParser.ExamGroupItem> examGroups = new ArrayList<>();
    private FedenaHtmlParser.ExamGroupItem selectedExam = null;
    private String currentPdfUrl = null;
    private boolean isLoading = false;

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
                ? R.layout.activity_marksheet_brutalist
                : R.layout.activity_marksheet);

        user = getIntent().getStringExtra("user");
        pass = getIntent().getStringExtra("pass");

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        }
        toolbar.setNavigationOnClickListener(v -> finish());

        selectorContainer = findViewById(R.id.selector_container);
        btnSelectExam = findViewById(R.id.btn_select_exam);
        btnSync = findViewById(R.id.btn_sync);
        layoutLoading = findViewById(R.id.layout_loading);
        txtLoading = findViewById(R.id.txt_loading);
        cardError = findViewById(R.id.card_error);
        txtErrorMessage = findViewById(R.id.txt_error_message);
        scrollContent = findViewById(R.id.scroll_content);
        cardStudentHeader = findViewById(R.id.card_student_header);
        containerStudentHeader = findViewById(R.id.container_student_header);
        btnDownloadPdf = findViewById(R.id.btn_download_pdf);
        recyclerView = findViewById(R.id.recycler_view);
        recyclerView.setLayoutManager(new LinearLayoutManager(this));

        btnSelectExam.setOnClickListener(v -> showExamPickerDialog());
        btnSync.setOnClickListener(v -> startSync());

        Button btnRetry = findViewById(R.id.btn_retry);
        btnRetry.setOnClickListener(v -> {
            if (examGroups.isEmpty() || selectedExam == null) {
                startSync();
            } else {
                loadExamDetail(selectedExam);
            }
        });

        Button btnOpenPortal = findViewById(R.id.btn_open_portal);
        btnOpenPortal.setOnClickListener(v -> {
            Intent i = new Intent(this, WebActivity.class);
            i.putExtra("site", "FEDENA");
            i.putExtra("url", "https://fedena.rajagiri.edu/");
            i.putExtra("user", user);
            i.putExtra("pass", pass);
            startActivity(i);
        });

        btnDownloadPdf.setOnClickListener(v -> downloadAndOpenPdf());

        startSync();
    }

    private void startSync() {
        if (user == null || pass == null || user.isEmpty() || pass.isEmpty()) {
            showError("Fedena credentials are not configured.");
            return;
        }
        if (isLoading) return;
        isLoading = true;

        examGroups.clear();
        selectedExam = null;
        currentPdfUrl = null;
        selectorContainer.setVisibility(View.GONE);
        scrollContent.setVisibility(View.GONE);
        cardError.setVisibility(View.GONE);
        layoutLoading.setVisibility(View.VISIBLE);
        txtLoading.setText("Connecting to Fedena portal...");

        Executors.newSingleThreadExecutor().execute(() -> {
            try {
                List<FedenaHtmlParser.ExamGroupItem> items = FedenaMarksheetClient.fetchExamGroups(
                        user, pass, msg -> runOnUiThread(() -> txtLoading.setText(msg)));

                runOnUiThread(() -> {
                    isLoading = false;
                    if (isFinishing() || isDestroyed()) return;
                    examGroups.clear();
                    examGroups.addAll(items);
                    selectorContainer.setVisibility(View.VISIBLE);
                    layoutLoading.setVisibility(View.GONE);

                    // Auto-select first exam group or let user pick; selecting first gives immediate feedback
                    if (!examGroups.isEmpty()) {
                        selectedExam = examGroups.get(0);
                        btnSelectExam.setText(selectedExam.title + " ▾");
                        loadExamDetail(selectedExam);
                    }
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    isLoading = false;
                    if (isFinishing() || isDestroyed()) return;
                    showError(friendlyError(e));
                });
            }
        });
    }

    private void showExamPickerDialog() {
        if (examGroups.isEmpty() || isLoading) return;
        String[] titles = new String[examGroups.size()];
        int checked = -1;
        for (int i = 0; i < examGroups.size(); i++) {
            titles[i] = examGroups.get(i).title;
            if (selectedExam != null && selectedExam.url.equals(examGroups.get(i).url)) {
                checked = i;
            }
        }

        new AlertDialog.Builder(this)
                .setTitle("Select Examination")
                .setSingleChoiceItems(titles, checked, (dialog, which) -> {
                    dialog.dismiss();
                    FedenaHtmlParser.ExamGroupItem picked = examGroups.get(which);
                    selectedExam = picked;
                    btnSelectExam.setText(picked.title + " ▾");
                    loadExamDetail(picked);
                })
                .setNegativeButton("Close", null)
                .show();
    }

    private void loadExamDetail(FedenaHtmlParser.ExamGroupItem item) {
        if (isLoading) return;
        isLoading = true;
        currentPdfUrl = null;
        btnDownloadPdf.setVisibility(View.GONE);
        scrollContent.setVisibility(View.GONE);
        cardError.setVisibility(View.GONE);
        layoutLoading.setVisibility(View.VISIBLE);
        txtLoading.setText("Loading " + item.title + "...");

        Executors.newSingleThreadExecutor().execute(() -> {
            try {
                FedenaMarksheetClient.MarkStatementResult result =
                        FedenaMarksheetClient.fetchMarkStatement(
                                item.url, user, pass,
                                msg -> runOnUiThread(() -> txtLoading.setText(msg)));

                runOnUiThread(() -> {
                    isLoading = false;
                    if (isFinishing() || isDestroyed()) return;
                    displayMarkStatement(result);
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    isLoading = false;
                    if (isFinishing() || isDestroyed()) return;
                    showError(friendlyError(e));
                });
            }
        });
    }

    private void displayMarkStatement(FedenaMarksheetClient.MarkStatementResult result) {
        layoutLoading.setVisibility(View.GONE);
        cardError.setVisibility(View.GONE);
        scrollContent.setVisibility(View.VISIBLE);

        // Populate Student Header Card
        containerStudentHeader.removeAllViews();
        if (result.studentHeader != null && !result.studentHeader.isEmpty()) {
            cardStudentHeader.setVisibility(View.VISIBLE);
            boolean isBrutalist = ThemeManager.isBrutalist(this);
            for (Map.Entry<String, String> entry : result.studentHeader.entrySet()) {
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setPadding(0, 4, 0, 4);

                TextView lbl = new TextView(this);
                lbl.setText(formatFieldLabel(entry.getKey()));
                lbl.setTextSize(12f);
                lbl.setTextColor(isBrutalist
                        ? ContextCompat.getColor(this, R.color.neo_muted)
                        : 0xFF64748B);
                lbl.setLayoutParams(new LinearLayout.LayoutParams(
                        0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.42f));

                TextView val = new TextView(this);
                val.setText(entry.getValue());
                val.setTextSize(13f);
                val.setTypeface(Typeface.DEFAULT_BOLD);
                val.setTextColor(isBrutalist
                        ? ContextCompat.getColor(this, R.color.neo_ink)
                        : 0xFF0F172A);
                val.setGravity(android.view.Gravity.END);
                val.setLayoutParams(new LinearLayout.LayoutParams(
                        0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.58f));

                row.addView(lbl);
                row.addView(val);
                containerStudentHeader.addView(row);
            }
        } else {
            cardStudentHeader.setVisibility(View.GONE);
        }

        // PDF Report button if available
        currentPdfUrl = result.pdfUrl;
        btnDownloadPdf.setVisibility(currentPdfUrl != null && !currentPdfUrl.isEmpty()
                ? View.VISIBLE : View.GONE);

        // Subject cards
        MarksheetAdapter adapter = new MarksheetAdapter(result.columns, result.rows);
        recyclerView.setAdapter(adapter);
    }

    private void downloadAndOpenPdf() {
        if (currentPdfUrl == null || currentPdfUrl.isEmpty()) return;
        btnDownloadPdf.setEnabled(false);
        btnDownloadPdf.setText("Downloading PDF...");

        Executors.newSingleThreadExecutor().execute(() -> {
            HttpURLConnection conn = null;
            try {
                File dir = new File(getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "marksheets");
                if (!dir.exists()) dir.mkdirs();
                String safeTitle = (selectedExam != null ? selectedExam.title : "marksheet")
                        .replaceAll("[^a-zA-Z0-9._-]", "_");
                File outFile = new File(dir, safeTitle + ".pdf");

                URL url = new URL(currentPdfUrl);
                conn = (HttpURLConnection) url.openConnection();
                conn.setConnectTimeout(15000);
                conn.setReadTimeout(20000);
                conn.setRequestProperty("User-Agent", PortalHttpClient.DEFAULT_USER_AGENT);
                String cookie = PortalHttpClient.getCookieHeader(currentPdfUrl);
                if (!cookie.isEmpty()) {
                    conn.setRequestProperty("Cookie", cookie);
                }

                int status = conn.getResponseCode();
                if (status >= 400) {
                    throw new Exception("Server returned HTTP " + status);
                }
                String ct = conn.getContentType();
                if (ct != null && ct.toLowerCase().contains("text/html")) {
                    runOnUiThread(() -> {
                        resetPdfButton();
                        Intent i = new Intent(this, WebActivity.class);
                        i.putExtra("site", "FEDENA PDF");
                        i.putExtra("url", currentPdfUrl);
                        i.putExtra("user", user);
                        i.putExtra("pass", pass);
                        startActivity(i);
                    });
                    return;
                }

                try (InputStream is = conn.getInputStream();
                     FileOutputStream fos = new FileOutputStream(outFile)) {
                    byte[] buf = new byte[4096];
                    int read;
                    while ((read = is.read(buf)) != -1) {
                        fos.write(buf, 0, read);
                    }
                    fos.flush();
                }

                runOnUiThread(() -> {
                    resetPdfButton();
                    openPdfFile(outFile);
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    resetPdfButton();
                    Toast.makeText(this, "Could not download PDF: " + e.getMessage(), Toast.LENGTH_LONG).show();
                });
            } finally {
                if (conn != null) conn.disconnect();
            }
        });
    }

    private void resetPdfButton() {
        btnDownloadPdf.setEnabled(true);
        btnDownloadPdf.setText(ThemeManager.isBrutalist(this)
                ? "DOWNLOAD PDF REPORT ↓"
                : "Download PDF Report");
    }

    private void openPdfFile(File file) {
        try {
            Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", file);
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(uri, "application/pdf");
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(intent, "Open Marksheet PDF"));
        } catch (Exception e) {
            Toast.makeText(this, "No PDF viewer app found. Saved to " + file.getName(), Toast.LENGTH_LONG).show();
        }
    }

    private void showError(String msg) {
        layoutLoading.setVisibility(View.GONE);
        scrollContent.setVisibility(View.GONE);
        cardError.setVisibility(View.VISIBLE);
        txtErrorMessage.setText(msg);
    }

    private static String formatFieldLabel(String key) {
        if (key == null) return "";
        String[] parts = key.replace('_', ' ').split("\\s+");
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (p.isEmpty()) continue;
            if (sb.length() > 0) sb.append(" ");
            sb.append(Character.toUpperCase(p.charAt(0)));
            if (p.length() > 1) sb.append(p.substring(1).toLowerCase());
        }
        return sb.toString();
    }

    private static String friendlyError(Exception e) {
        String raw = e.getMessage() != null ? e.getMessage() : "";
        String lower = raw.toLowerCase();
        if (lower.contains("invalid") || lower.contains("rejected") || lower.contains("password")) {
            return "Incorrect Fedena username or password. Please update your credentials.";
        }
        if (lower.contains("timeout") || lower.contains("connect") || lower.contains("unknownhost")) {
            return "Unable to reach Fedena right now. Please check your internet connection and retry.";
        }
        return raw.isEmpty() ? "Unable to load mark statement." : raw;
    }
}
