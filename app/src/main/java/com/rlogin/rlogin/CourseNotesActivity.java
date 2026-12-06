package com.rlogin.rlogin;

import android.content.Intent;
import android.content.res.Configuration;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.webkit.MimeTypeMap;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;
import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class CourseNotesActivity extends AppCompatActivity implements CourseSectionAdapter.OnResourceActionListener {

    private static final Map<String, String> MIME_EXTENSION_MAP = new LinkedHashMap<>();
    static {
        MIME_EXTENSION_MAP.put("application/pdf", ".pdf");
        MIME_EXTENSION_MAP.put("wordprocessingml.document", ".docx");
        MIME_EXTENSION_MAP.put("application/msword", ".doc");
        MIME_EXTENSION_MAP.put("presentationml.presentation", ".pptx");
        MIME_EXTENSION_MAP.put("application/vnd.ms-powerpoint", ".ppt");
        MIME_EXTENSION_MAP.put("spreadsheetml.sheet", ".xlsx");
        MIME_EXTENSION_MAP.put("application/vnd.ms-excel", ".xls");
        MIME_EXTENSION_MAP.put("opendocument.text", ".odt");
        MIME_EXTENSION_MAP.put("opendocument.presentation", ".odp");
        MIME_EXTENSION_MAP.put("opendocument.spreadsheet", ".ods");
        MIME_EXTENSION_MAP.put("application/rtf", ".rtf");
        MIME_EXTENSION_MAP.put("text/rtf", ".rtf");
        MIME_EXTENSION_MAP.put("application/zip", ".zip");
        MIME_EXTENSION_MAP.put("application/x-zip-compressed", ".zip");
        MIME_EXTENSION_MAP.put("text/x-c++", ".cpp");
        MIME_EXTENSION_MAP.put("text/x-c", ".c");
        MIME_EXTENSION_MAP.put("text/x-python", ".py");
        MIME_EXTENSION_MAP.put("text/x-java", ".java");
        MIME_EXTENSION_MAP.put("text/html", ".html");
        MIME_EXTENSION_MAP.put("application/json", ".json");
        MIME_EXTENSION_MAP.put("text/xml", ".xml");
        MIME_EXTENSION_MAP.put("application/xml", ".xml");
        MIME_EXTENSION_MAP.put("text/plain", ".txt");
        MIME_EXTENSION_MAP.put("text/csv", ".csv");
        MIME_EXTENSION_MAP.put("image/png", ".png");
        MIME_EXTENSION_MAP.put("image/jpeg", ".jpg");
    }

    private String user;
    private String pass;
    private Db db;

    private MaterialToolbar toolbar;
    private TextView txtOfflineBanner;
    private View searchContainer;
    private EditText edtSearchCourses;
    private View layoutLoading;
    private TextView txtLoading;
    private View cardError;
    private TextView txtErrorTitle;
    private TextView txtErrorMessage;
    private TextView txtEmpty;
    private RecyclerView recyclerView;

    private CourseListAdapter courseAdapter;
    private CourseSectionAdapter sectionAdapter;

    private MoodleApiClient.CourseSessionContext wsSession = null;
    private final List<MoodleApiClient.CourseSummary> allCourses = new ArrayList<>();
    private MoodleApiClient.CourseSummary selectedCourse = null;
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
                ? R.layout.activity_course_notes_brutalist
                : R.layout.activity_course_notes);

        db = Db.getInstance(this);
        String[] creds = db.getDecrypted("LMS");
        user = creds != null ? creds[0] : "";
        pass = creds != null ? creds[1] : "";

        toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        }
        toolbar.setNavigationOnClickListener(v -> handleBackPress());

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                handleBackPress();
            }
        });

        txtOfflineBanner = findViewById(R.id.txt_offline_banner);
        searchContainer = findViewById(R.id.search_container);
        edtSearchCourses = findViewById(R.id.edt_search_courses);
        layoutLoading = findViewById(R.id.layout_loading);
        txtLoading = findViewById(R.id.txt_loading);
        cardError = findViewById(R.id.card_error);
        txtErrorTitle = findViewById(R.id.txt_error_title);
        txtErrorMessage = findViewById(R.id.txt_error_message);
        txtEmpty = findViewById(R.id.txt_empty);
        recyclerView = findViewById(R.id.recycler_view);
        recyclerView.setLayoutManager(new LinearLayoutManager(this));

        courseAdapter = new CourseListAdapter(this::selectCourse);
        sectionAdapter = new CourseSectionAdapter(this);

        Button btnRefresh = findViewById(R.id.btn_refresh);
        btnRefresh.setOnClickListener(v -> {
            if (selectedCourse != null) {
                loadCourseContents(selectedCourse);
            } else {
                fetchCourses();
            }
        });

        Button btnRetry = findViewById(R.id.btn_retry);
        btnRetry.setOnClickListener(v -> {
            if (selectedCourse != null) {
                loadCourseContents(selectedCourse);
            } else {
                fetchCourses();
            }
        });

        edtSearchCourses.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                filterCourses(s != null ? s.toString() : "");
            }
            @Override public void afterTextChanged(Editable s) {}
        });

        fetchCourses();
    }

    private void handleBackPress() {
        if (selectedCourse != null) {
            selectedCourse = null;
            updateToolbarTitle();
            txtEmpty.setVisibility(View.GONE);
            cardError.setVisibility(View.GONE);
            layoutLoading.setVisibility(View.GONE);
            searchContainer.setVisibility(View.VISIBLE);
            recyclerView.setAdapter(courseAdapter);
            recyclerView.setVisibility(View.VISIBLE);
            filterCourses(edtSearchCourses.getText() != null ? edtSearchCourses.getText().toString() : "");
        } else {
            finish();
        }
    }

    private void updateToolbarTitle() {
        boolean isBrutalist = ThemeManager.isBrutalist(this);
        String title = selectedCourse != null
                ? selectedCourse.title
                : (isBrutalist ? "COURSE NOTES" : "Course Notes");
        if (getSupportActionBar() != null) {
            getSupportActionBar().setTitle(title);
        } else {
            toolbar.setTitle(title);
        }
    }

    private void fetchCourses() {
        if (user == null || pass == null || user.isEmpty() || pass.isEmpty()) {
            showError("Credentials Required", "Please configure your LMS credentials first.");
            return;
        }
        if (isLoading) return;
        isLoading = true;

        selectedCourse = null;
        updateToolbarTitle();
        txtOfflineBanner.setVisibility(View.GONE);
        searchContainer.setVisibility(View.GONE);
        cardError.setVisibility(View.GONE);
        txtEmpty.setVisibility(View.GONE);
        recyclerView.setVisibility(View.GONE);
        layoutLoading.setVisibility(View.VISIBLE);
        txtLoading.setText("Connecting to Moodle LMS...");

        AppExecutors.networkIO().execute(() -> {
            try {
                MoodleApiClient.CoursesResponse resp = MoodleApiClient.fetchEnrolledCourses(
                        user, pass, msg -> runOnUiThread(() -> {
                            if (!isFinishing() && !isDestroyed()) txtLoading.setText(msg);
                        }));

                db.saveCourseListCache(resp.rawCoursesJson);

                runOnUiThread(() -> {
                    isLoading = false;
                    if (isFinishing() || isDestroyed()) return;
                    wsSession = resp.session;
                    allCourses.clear();
                    allCourses.addAll(resp.courses);
                    showCourseList(false);
                });
            } catch (Exception e) {
                // Offline cache fallback
                String cachedJson = db.getCourseListCache();
                if (cachedJson != null && !cachedJson.isEmpty()) {
                    try {
                        List<MoodleApiClient.CourseSummary> cached = MoodleApiClient.parseCoursesJson(cachedJson);
                        if (!cached.isEmpty()) {
                            runOnUiThread(() -> {
                                isLoading = false;
                                if (isFinishing() || isDestroyed()) return;
                                allCourses.clear();
                                allCourses.addAll(cached);
                                showCourseList(true);
                            });
                            return;
                        }
                    } catch (Exception ignored) {}
                }

                runOnUiThread(() -> {
                    isLoading = false;
                    if (isFinishing() || isDestroyed()) return;
                    showError("Unable to Load Courses", friendlyError(e, "Unable to load enrolled courses."));
                });
            }
        });
    }

    private void showCourseList(boolean offline) {
        layoutLoading.setVisibility(View.GONE);
        cardError.setVisibility(View.GONE);
        txtOfflineBanner.setVisibility(offline ? View.VISIBLE : View.GONE);
        searchContainer.setVisibility(View.VISIBLE);
        recyclerView.setAdapter(courseAdapter);
        filterCourses(edtSearchCourses.getText() != null ? edtSearchCourses.getText().toString() : "");
    }

    private void filterCourses(String query) {
        String q = query != null ? query.trim().toLowerCase(Locale.ROOT) : "";
        List<MoodleApiClient.CourseSummary> filtered = new ArrayList<>();
        for (MoodleApiClient.CourseSummary c : allCourses) {
            if (c.hidden) continue;
            if (q.isEmpty()
                    || c.title.toLowerCase(Locale.ROOT).contains(q)
                    || (c.shortname != null && c.shortname.toLowerCase(Locale.ROOT).contains(q))) {
                filtered.add(c);
            }
        }
        courseAdapter.updateList(filtered);
        if (filtered.isEmpty()) {
            recyclerView.setVisibility(View.GONE);
            txtEmpty.setVisibility(View.VISIBLE);
            txtEmpty.setText("No courses found.");
        } else {
            txtEmpty.setVisibility(View.GONE);
            recyclerView.setVisibility(View.VISIBLE);
        }
    }

    private void selectCourse(MoodleApiClient.CourseSummary course) {
        selectedCourse = course;
        updateToolbarTitle();
        loadCourseContents(course);
    }

    private void loadCourseContents(MoodleApiClient.CourseSummary course) {
        if (isLoading) return;
        isLoading = true;

        searchContainer.setVisibility(View.GONE);
        cardError.setVisibility(View.GONE);
        txtEmpty.setVisibility(View.GONE);
        recyclerView.setVisibility(View.GONE);
        layoutLoading.setVisibility(View.VISIBLE);
        txtLoading.setText("Loading " + course.title + "...");

        AppExecutors.networkIO().execute(() -> {
            try {
                if (wsSession == null) {
                    String token = MoodleApiClient.obtainWsToken(user, pass);
                    wsSession = new MoodleApiClient.CourseSessionContext(token, -1);
                }

                MoodleApiClient.SectionsResponse resp;
                try {
                    resp = MoodleApiClient.fetchCourseContents(
                            course.id, wsSession, msg -> runOnUiThread(() -> {
                                if (!isFinishing() && !isDestroyed()) txtLoading.setText(msg);
                            }));
                } catch (Exception firstErr) {
                    String msgLower = firstErr.getMessage() != null
                            ? firstErr.getMessage().toLowerCase(Locale.ROOT) : "";
                    if (msgLower.contains("token") || msgLower.contains("invalid")) {
                        String freshToken = MoodleApiClient.obtainWsToken(user, pass);
                        wsSession = new MoodleApiClient.CourseSessionContext(freshToken, wsSession.userId);
                        resp = MoodleApiClient.fetchCourseContents(
                                course.id, wsSession, msg -> runOnUiThread(() -> {
                                    if (!isFinishing() && !isDestroyed()) txtLoading.setText(msg);
                                }));
                    } else {
                        throw firstErr;
                    }
                }

                db.saveCourseSectionsCache(String.valueOf(course.id), resp.rawSectionsJson);
                final MoodleApiClient.SectionsResponse finalResp = resp;

                runOnUiThread(() -> {
                    isLoading = false;
                    if (isFinishing() || isDestroyed()) return;
                    showSections(finalResp.sections, false);
                });
            } catch (Exception e) {
                String cachedJson = db.getCourseSectionsCache(String.valueOf(course.id));
                if (cachedJson != null && !cachedJson.isEmpty()) {
                    try {
                        List<MoodleApiClient.CourseSection> cached =
                                MoodleApiClient.parseCourseSectionsJson(cachedJson);
                        runOnUiThread(() -> {
                            isLoading = false;
                            if (isFinishing() || isDestroyed()) return;
                            showSections(cached, true);
                        });
                        return;
                    } catch (Exception ignored) {}
                }

                runOnUiThread(() -> {
                    isLoading = false;
                    if (isFinishing() || isDestroyed()) return;
                    showError("Unable to Load Materials", friendlyError(e, "Unable to load course materials."));
                });
            }
        });
    }

    private void showSections(List<MoodleApiClient.CourseSection> sections, boolean offline) {
        layoutLoading.setVisibility(View.GONE);
        cardError.setVisibility(View.GONE);
        txtOfflineBanner.setVisibility(offline ? View.VISIBLE : View.GONE);
        recyclerView.setAdapter(sectionAdapter);
        sectionAdapter.updateSections(sections);

        if (sections.isEmpty()) {
            recyclerView.setVisibility(View.GONE);
            txtEmpty.setVisibility(View.VISIBLE);
            txtEmpty.setText("No notes or documents uploaded in this course yet.");
        } else {
            txtEmpty.setVisibility(View.GONE);
            recyclerView.setVisibility(View.VISIBLE);
        }
    }

    @Override
    public void onOpenOrDownload(MoodleApiClient.CourseResourceItem item) {
        if (item.externalUrl != null && !item.externalUrl.isEmpty()) {
            WebActivity.openExternalBrowser(this, item.externalUrl);
            return;
        }

        if (item.fileurl == null || item.fileurl.isEmpty()) return;

        File localFile = resolveLocalFile(item);
        if (localFile.exists() && localFile.length() > 0) {
            openLocalFileOrFallback(item, localFile);
            return;
        }

        if (sectionAdapter.isItemDownloading(item.id)) {
            return;
        }
        sectionAdapter.setItemDownloading(item.id, true);
        AppExecutors.networkIO().execute(() -> {
            HttpURLConnection conn = null;
            try {
                if (wsSession == null || wsSession.token == null || wsSession.token.isEmpty()) {
                    String token = MoodleApiClient.obtainWsToken(user, pass);
                    wsSession = new MoodleApiClient.CourseSessionContext(token, -1);
                }

                String authUrl = MoodleApiClient.buildAuthenticatedFileUrl(item.fileurl, wsSession.token);
                File parent = localFile.getParentFile();
                if (parent != null && !parent.exists()) parent.mkdirs();

                URL url = new URL(authUrl);
                conn = (HttpURLConnection) url.openConnection();
                conn.setConnectTimeout(15000);
                conn.setReadTimeout(30000);
                conn.setInstanceFollowRedirects(true);
                conn.setRequestProperty("User-Agent", PortalHttpClient.DEFAULT_USER_AGENT);

                int status = conn.getResponseCode();
                if (status >= 400) {
                    throw new Exception("Server returned HTTP " + status + " while downloading file.");
                }

                String contentType = conn.getContentType();
                if (contentType != null && contentType.toLowerCase(Locale.ROOT).contains("text/html")) {
                    if (localFile.exists()) localFile.delete();
                    runOnUiThread(() -> {
                        if (isFinishing() || isDestroyed()) return;
                        sectionAdapter.setItemDownloading(item.id, false);
                        openInWebActivity(item, toCleanWebUrl(item.fileurl));
                    });
                    return;
                }

                try (InputStream is = conn.getInputStream();
                     FileOutputStream fos = new FileOutputStream(localFile)) {
                    byte[] buf = new byte[8192];
                    int read;
                    while ((read = is.read(buf)) != -1) {
                        fos.write(buf, 0, read);
                    }
                    fos.flush();
                }

                if (!localFile.exists() || localFile.length() == 0) {
                    if (localFile.exists()) localFile.delete();
                    throw new Exception("Couldn't download this file. Please try again.");
                }

                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    sectionAdapter.setItemDownloading(item.id, false);
                    openLocalFileOrFallback(item, localFile);
                });
            } catch (Exception e) {
                if (localFile.exists()) localFile.delete();
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    sectionAdapter.setItemDownloading(item.id, false);
                    Toast.makeText(this, friendlyError(e, "Unable to download document."), Toast.LENGTH_LONG).show();
                });
            } finally {
                if (conn != null) conn.disconnect();
            }
        });
    }

    @Override
    public void onDeleteDownload(MoodleApiClient.CourseResourceItem item) {
        File localFile = resolveLocalFile(item);
        if (localFile.exists()) {
            if (localFile.delete()) {
                Toast.makeText(this, "Removed downloaded file.", Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(this, "Unable to delete cached file.", Toast.LENGTH_SHORT).show();
            }
        }
        sectionAdapter.notifyDataSetChanged();
    }

    @Override
    public File resolveLocalFile(MoodleApiClient.CourseResourceItem item) {
        File dir = new File(getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "course_notes");
        String rawBase = (item.filename != null && !item.filename.isEmpty())
                ? item.filename
                : ((item.title != null && !item.title.isEmpty()) ? item.title : "file_" + item.id);
        boolean hasExt = rawBase.matches(".*\\.[a-zA-Z0-9]{1,6}$");
        String inferredExt = hasExt ? "" : inferExtension(item);
        String safeName = (rawBase + inferredExt).replaceAll("[^a-zA-Z0-9._-]", "_");
        String safeId = (item.id != null ? item.id : "0").replaceAll("[^a-zA-Z0-9._-]", "_");
        String fileName = "notes_" + safeId + "_" + item.timemodified + "_" + safeName;
        return new File(dir, fileName);
    }

    private static String inferExtension(MoodleApiClient.CourseResourceItem item) {
        String mime = item.mimetype != null ? item.mimetype.toLowerCase(Locale.ROOT) : "";
        for (Map.Entry<String, String> e : MIME_EXTENSION_MAP.entrySet()) {
            if (mime.contains(e.getKey())) {
                return e.getValue();
            }
        }
        if (item.fileurl != null) {
            String cleanUrl = item.fileurl.split("\\?")[0];
            int slash = cleanUrl.lastIndexOf('/');
            String lastSeg = slash >= 0 ? cleanUrl.substring(slash + 1) : cleanUrl;
            int dot = lastSeg.lastIndexOf('.');
            if (dot > 0 && dot < lastSeg.length() - 1) {
                String ext = lastSeg.substring(dot).toLowerCase(Locale.ROOT);
                if (ext.matches("^\\.[a-z0-9]{1,6}$")) {
                    return ext;
                }
            }
        }
        return "";
    }

    private void openLocalFileOrFallback(
            MoodleApiClient.CourseResourceItem item, File file) {
        try {
            Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", file);
            String mimeType = resolveMimeType(item, file);
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(uri, mimeType);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(intent, item.filename != null ? item.filename : item.title));
        } catch (Exception e) {
            if (item.fileurl != null && !item.fileurl.isEmpty()) {
                openInWebActivity(item, toCleanWebUrl(item.fileurl));
            } else {
                Toast.makeText(this, "No app found to open this file.", Toast.LENGTH_LONG).show();
            }
        }
    }

    private static String toCleanWebUrl(String fileUrl) {
        if (fileUrl == null) return null;
        return fileUrl.replace("/webservice/pluginfile.php/", "/pluginfile.php/");
    }

    private String resolveMimeType(MoodleApiClient.CourseResourceItem item, File file) {
        if (item.mimetype != null && !item.mimetype.isEmpty() && item.mimetype.contains("/")) {
            return item.mimetype;
        }
        String name = file.getName();
        int dot = name.lastIndexOf('.');
        if (dot >= 0 && dot < name.length() - 1) {
            String ext = name.substring(dot + 1).toLowerCase(Locale.ROOT);
            String guessed = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
            if (guessed != null && !guessed.isEmpty()) return guessed;
        }
        return "*/*";
    }

    private void openInWebActivity(MoodleApiClient.CourseResourceItem item, String targetUrl) {
        Intent i = new Intent(this, WebActivity.class);
        i.putExtra("site", item.filename != null ? item.filename : item.title);
        i.putExtra("cred_site", "LMS");
        i.putExtra("url", targetUrl);
        startActivity(i);
    }

    private void showError(String title, String message) {
        layoutLoading.setVisibility(View.GONE);
        recyclerView.setVisibility(View.GONE);
        txtEmpty.setVisibility(View.GONE);
        cardError.setVisibility(View.VISIBLE);
        txtErrorTitle.setText(title);
        txtErrorMessage.setText(message);
    }

    private static String friendlyError(Exception e, String fallback) {
        String raw = e.getMessage() != null ? e.getMessage() : "";
        String lower = raw.toLowerCase(Locale.ROOT);
        if (lower.contains("invalid login") || lower.contains("invalidlogin")
                || lower.contains("wrong password") || lower.contains("authentication failed")) {
            return "Incorrect Moodle username or password. Please update your LMS credentials.";
        }
        if (lower.contains("timeout") || lower.contains("connect") || lower.contains("unknownhost")) {
            return "No internet connection or Moodle portal unreachable. Check your connection and retry.";
        }
        return raw.isEmpty() ? fallback : raw;
    }
}
