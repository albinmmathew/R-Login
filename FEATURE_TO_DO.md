# Features & Fixes To Do

This document tracks prioritized security vulnerabilities, functional bugs, upcoming enhancements, and completed features for **R-Login**. All audit items below are ordered by severity/priority with exact locations, root causes, and concrete fixes.

---

## Priority 1 — High-Severity Security Vulnerabilities

### 1.1 Remove Plaintext & Raw-Ciphertext Fallbacks in Crypto Layer
- **Where:** `app/src/main/java/com/rlogin/rlogin/Crypt.java` (`enc()` lines 29–41, `dec()` lines 43–57); callers in `Db.java` (`getDecrypted()` lines 95–102), `EditActivity.java`, `MainActivity.java`, `QuickLoginTileService.java`, `QuickLoginWidgetProvider.java`, `WifiAutoConnectManager.java`
- **Bug / Vulnerability:** On any Android KeyStore or Cipher exception, `Crypt.enc(plain)` returns **`plain` unencrypted** (`return plain; // fallback`), and `Crypt.dec(encStr)` returns the raw `iv:ciphertext` Base64 string (`return encStr; // fallback`). Passwords can silently be stored in plaintext on SQLite (`app.db`), or raw Base64 ciphertext can be submitted as passwords to campus portals.
- **Fix:** Fail closed—throw a checked/custom crypto exception or return `null` from `Crypt.enc` / `Crypt.dec` on failure. In `EditActivity.handleSave()`, abort saving and alert the user if encryption fails; in callers, treat `null` decryption as missing/invalidated key and prompt re-authentication/re-entry.

### 1.2 Disable Cloud / ADB Backup of Credential Vault & SQLite Caches
- **Where:** `app/src/main/AndroidManifest.xml` (lines 13–15), `app/src/main/res/xml/backup_rules.xml`, `app/src/main/res/xml/data_extraction_rules.xml`
- **Bug / Vulnerability:** `android:allowBackup="true"` is enabled with template backup rule files whose `<include>`/`<exclude>` rules are commented out. This backs up `app.db` (usernames, KeyStore-bound ciphertext, Moodle course/assignment caches) and `rlogin_settings` via Google Auto Backup and ADB backup. On device restore, `"app_key"` in Android KeyStore does not transfer, breaking decryption.
- **Fix:** Set `android:allowBackup="false"` in `AndroidManifest.xml`, and explicitly `<exclude domain="database" path="app.db"/>` and `<exclude domain="sharedpref" path="rlogin_settings.xml"/>` inside both `backup_rules.xml` and `data_extraction_rules.xml`.

### 1.3 Restrict Cleartext HTTP Strictly to Campus Wi-Fi Gateway
- **Where:** `app/src/main/AndroidManifest.xml` (line 21)
- **Bug / Vulnerability:** `android:usesCleartextTraffic="true"` permits unencrypted HTTP across the entire app, including `WebView`s and external links, even though only the Campus Wi-Fi captive portal (`http://172.16.0.20:8090/login.xml`) uses HTTP.
- **Fix:** Add `res/xml/network_security_config.xml` with `cleartextTrafficPermitted="false"` by default and `<domain-config cleartextTrafficPermitted="true"><domain includeSubdomains="false">172.16.0.20</domain></domain-config>`, then reference it via `android:networkSecurityConfig` and remove `android:usesCleartextTraffic="true"`.

### 1.4 Harden WebView Credential Injection, Host Checks & File Access
- **Where:** `app/src/main/java/com/rlogin/rlogin/WebActivity.java` (lines 59–104), `app/src/main/java/com/rlogin/rlogin/ReportActivity.java` (lines 79–101, 160), `app/src/main/java/com/rlogin/rlogin/AbsenteeTimetableActivity.java` (lines 176–179, 211–224, 321)
- **Bug / Vulnerability:**
  1. `u` and `p` only escape `'` and `"`, omitting `\`, `\n`, `\r`, `\u2028`, `\u2029`. A password containing `\` or crafted escape sequences can break out of JS strings inside `evaluateJavascript(...)`.
  2. `loginJs` executes based on substring checks (`loadedUrl.contains("login")`, `endsWith("rajagiri.edu/")`, or first page load in `WebActivity`) without verifying HTTPS + exact host (`fedena.rajagiri.edu` or `lms.rajagiri.edu`).
  3. `WebSettings` does not disable `setAllowFileAccess(false)` and `setAllowContentAccess(false)`.
- **Fix:** Encode credentials with `org.json.JSONObject.quote(...)` when injecting into JS, verify `Uri.parse(loadedUrl)` has `"https"` scheme and expected host (`fedena.rajagiri.edu` / `lms.rajagiri.edu`) before running `loginJs`, and explicitly set `ws.setAllowFileAccess(false)` and `ws.setAllowContentAccess(false)` on every `WebView`.

---

## Priority 2 — Medium-Severity Security Issues

### 2.1 Avoid Exposing Moodle `wstoken` in URLs & External Browser Handoffs
- **Where:** `app/src/main/java/com/rlogin/rlogin/MoodleApiClient.java` (lines 188–280, 387–397, 545–550, 640–646), `app/src/main/java/com/rlogin/rlogin/CourseNotesActivity.java` (lines 393–416, 509–515)
- **Bug / Vulnerability:** `wstoken` is appended to GET URL query parameters across REST calls and in `buildAuthenticatedFileUrl()`. When `CourseNotesActivity` opens HTML resources or viewer fallbacks in `WebActivity`, `authUrl` contains `?token=<wstoken>`, which can appear in history/server URL logs or be sent to an external browser via `Open in Browser` (`WebActivity` line 128).
- **Fix:** Send REST parameters via `PortalHttpClient.postForm()` body instead of GET query URLs; when handing off a Moodle HTML resource to `WebActivity`, pass the clean un-tokenized page URL (letting `WebActivity` auto-login via `cred_site = "LMS"`) rather than `?token=`.

### 2.2 Prevent Unlocked Credentials in Recents / Screenshots (`FLAG_SECURE`)
- **Where:** `app/src/main/java/com/rlogin/rlogin/EditActivity.java` (lines 35–46, 125–138)
- **Bug / Vulnerability:** Decrypted passwords in `pBox` (especially when unmasked via `btn_toggle_password`) are not protected from screenshots or Android's Recent Apps overview snapshot.
- **Fix:** Call `getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE)` inside `EditActivity.onCreate()` (or when `cardForm` is unlocked).

### 2.3 Harden GitHub Self-Updater Trust, Status Check & HTML Escaping
- **Where:** `app/src/main/java/com/rlogin/rlogin/GitHubUpdater.java` (`checkForUpdates` lines 137–158, `formatMarkdown` lines 356–388, `startApkDownload` lines 445–487)
- **Bug / Vulnerability:**
  1. `apkDownloadUrl` from API JSON is passed directly to `DownloadManager` without verifying `https://` and trusted GitHub hosts (`github.com` / `objects.githubusercontent.com`).
  2. `onComplete` receiver calls `installApk()` without checking `DownloadManager.COLUMN_STATUS == DownloadManager.STATUS_SUCCESSFUL` (meaning failed/cancelled downloads still trigger installer launch), and registers on `Activity` context (leaking if cancelled).
  3. `formatMarkdown()` passes unescaped GitHub body strings into `Html.fromHtml()`, allowing raw HTML markup injection in changelog text.
- **Fix:** Validate APK URL origin (`https://github.com/albinmmathew/R-Login/` or trusted GitHub release CDN), query `DownloadManager.Cursor` for `STATUS_SUCCESSFUL` inside `onComplete` before calling `installApk()`, register on `getApplicationContext()` (and unregister cleanly), and call `TextUtils.htmlEncode()` before applying Markdown formatting.

### 2.4 Lock Down Exported Widget Action, Narrow `file_paths.xml` & Enable R8
- **Where:** `app/src/main/AndroidManifest.xml` (lines 55–65), `app/src/main/java/com/rlogin/rlogin/QuickLoginWidgetProvider.java` (lines 25–32, 97–106), `app/src/main/res/xml/file_paths.xml` (line 4), `app/build.gradle.kts` (lines 26–30)
- **Bug / Vulnerability:**
  1. `QuickLoginWidgetProvider` is `android:exported="true"` (needed for `APPWIDGET_UPDATE`), exposing `com.rlogin.rlogin.ACTION_WIDGET_LOGIN` to any third-party app that broadcasts that action.
  2. `file_paths.xml` includes `<external-path name="external_files" path="." />` unnecessarily alongside `<external-files-path>`.
  3. Release build sets `optimization { enable = false }`, shipping un-shrunk/un-obfuscated bytecode.
- **Fix:** Verify a per-app random SharedPreferences nonce extra on `ACTION_WIDGET_LOGIN` `PendingIntent`s (or route clicks through a non-exported receiver), remove unused root paths in `file_paths.xml`, and enable R8 (`isMinifyEnabled = true`) with proper `@JavascriptInterface` keep rules in `rules.keep`.

---

## Priority 3 — Functional Bugs, Lifecycle Leaks & Reliability Fixes

### 3.1 Fix `ReportActivity` Infinite Loading & Zero-Attendance Bunker Display
- **Where:** `app/src/main/java/com/rlogin/rlogin/ReportActivity.java` (`scrapeJs` lines 129–134, 150–153, `WebViewClient` lines 155–176); `app/src/main/java/com/rlogin/rlogin/ReportAdapter.java` (lines 89–92)
- **Bug:** If Fedena returns 0 attendance rows (`data.length === 0`), rejects credentials after `autoLoggedIn = true`, or hits a network error, `Bridge.onData()` is never called, leaving `progressBar` spinning indefinitely (`onReceivedError` and timeout handler are also missing). Additionally, if a subject has `attended == 0` and `pct == 0`, `totalHeld` evaluates to `0`, hiding the bunker pill instead of showing an alert.
- **Fix:** Always invoke `Bridge.onData(JSON.stringify(data))` even when empty, detect `"Invalid username or password"` in `loginJs`, add `onReceivedError` + 25s `Handler` timeout matching `AbsenteeTimetableActivity`, and show an appropriate warning when `attended == 0 && pct == 0`.

### 3.2 Guard Async UI Callbacks Against Destroyed Activities (`BadTokenException`)
- **Where:** `app/src/main/java/com/rlogin/rlogin/GitHubUpdater.java` (lines 150–158, 190–242), `app/src/main/java/com/rlogin/rlogin/CourseNotesActivity.java` (lines 412–443), `app/src/main/java/com/rlogin/rlogin/MarksheetActivity.java` (lines 377–406)
- **Bug:** Silent update checks or background file downloads can finish after the user closes or rotates the `Activity`. Showing an `AlertDialog` or mutating Views without checking `((Activity) ctx).isFinishing() || ((Activity) ctx).isDestroyed()` throws `WindowManager$BadTokenException` or leaks stale dialogs.
- **Fix:** Add `if (isFinishing() || isDestroyed()) return;` (and `Activity` lifecycle checks in `GitHubUpdater`) at the start of every `runOnUiThread` UI callback.

### 3.3 Prevent Overlapping Download State Corruption in `CourseNotesActivity`
- **Where:** `app/src/main/java/com/rlogin/rlogin/CourseNotesActivity.java` (lines 384–447), `app/src/main/java/com/rlogin/rlogin/CourseSectionAdapter.java` (lines 30, 45–48, 115)
- **Bug:** `CourseSectionAdapter` tracks only one scalar `downloadingItemId`, while `CourseNotesActivity.onOpenOrDownload()` does not reject or queue taps on another item. Tapping a second resource replaces `downloadingItemId`, hiding the progress bar on the first item while it is still downloading.
- **Fix:** Change `downloadingItemId` to a `Set<String> downloadingIds` in `CourseSectionAdapter` (or guard duplicate download clicks for the same item cleanly while showing individual spinners per active item).

### 3.4 Validate URI Schemes Before Launching External `ACTION_VIEW` Intents
- **Where:** `app/src/main/java/com/rlogin/rlogin/CourseNotesActivity.java` (lines 367–372), `app/src/main/java/com/rlogin/rlogin/WebActivity.java` (lines 127–134)
- **Bug:** Unvalidated `item.externalUrl` and `wv.getUrl()` strings are passed directly to `new Intent(Intent.ACTION_VIEW, Uri.parse(...))`, allowing non-HTTP(S) schemes (`intent://`, `file://`, `tel:`) or `ActivityNotFoundException` crashes in `WebActivity`.
- **Fix:** Parse via `Uri`, verify scheme is `"http"` or `"https"` (case-insensitive), wrap `startActivity` in `try/catch (ActivityNotFoundException)`, and show a clean Toast on unsupported links.

### 3.5 Scope `SessionFlush` Cookies Cleanly & Fix Executor / DB Connection Leaks
- **Where:** `app/src/main/java/com/rlogin/rlogin/SessionFlush.java` (lines 54, 80, 155–177), `Net.java` (line 40), `MarksheetActivity.java` (lines 144, 272, 352), `CourseNotesActivity.java` (lines 216, 307, 385), `AssignmentActivity.java` (line 171), `Db.java`
- **Bug:**
  1. `SessionFlush.clearWebViewSession()` calls `removeAllCookies()` + `deleteAllData()`, logging out **all** portals even when editing only one provider (e.g., editing `FEDENA` also wipes Moodle WebView cookies).
  2. Every call spawns a new `Executors.newSingleThreadExecutor()` and never calls `shutdown()`, leaking worker threads.
  3. Classes instantiate `new Db(context)` repeatedly instead of sharing an application-scoped singleton `SQLiteOpenHelper`.
- **Fix:** Use a shared bounded `ExecutorService` utility (`AppExecutors`), add a thread-safe `Db.getInstance(context)` singleton, and expire WebView cookies per-domain (`CookieManager.setCookie(url, cookie + "; Max-Age=0")`) when flushing a single provider.

### 3.6 Fix `Net.reportNetworkConnectivity(null, true)` & Unchecked HTTP Status
- **Where:** `app/src/main/java/com/rlogin/rlogin/Net.java` (lines 61–95)
- **Bug:** When `wifiNetwork == null` (non-cellular active network), line 88 calls `cm.reportNetworkConnectivity(null, true)`, and line 79 reads `getInputStream()` without inspecting `conn.getResponseCode()`.
- **Fix:** Guard `if (wifiNetwork != null) cm.reportNetworkConnectivity(wifiNetwork, true);` and check HTTP response status cleanly before reading response XML.

### 3.7 Fix `MoodleApiClient` Module ID Collision, Timeout Cleanup & Stale Session Retry
- **Where:** `app/src/main/java/com/rlogin/rlogin/MoodleApiClient.java` (lines 513, 572, 613–635), `app/src/main/java/com/rlogin/rlogin/CourseNotesActivity.java` (lines 308–345)
- **Bug:** `seenIds` in `fetchAssignmentsJson()` mixes `instance` IDs from non-assignment modules (`quiz`, etc.) with `assignId` values, risking accidental deduplication collisions; `fetchSubmissionStatusesBatch()` omits `pool.shutdownNow()` on timeout; `CourseNotesActivity.loadCourseContents()` does not refresh `wsSession` and retry once if Moodle returns `invalidtoken`.
- **Fix:** Key `seenIds` by `modname + ":" + instanceId`, call `pool.shutdownNow()` when `awaitTermination` returns `false`, and retry `obtainWsToken()` once if `fetchCourseContents()` reports an invalid/expired token.

### 3.8 Improve `PortalHttpClient` Cookie Attributes, Response Cap & WebView Disposal
- **Where:** `app/src/main/java/com/rlogin/rlogin/PortalHttpClient.java` (lines 74–93, 252–261), `ReportActivity.java`, `AbsenteeTimetableActivity.java`, `WebActivity.java`, `AssignmentActivity.java` (lines 140–143)
- **Bug:** `COOKIE_JAR` ignores `Path`, `Domain`, `Expires`, and `Secure` attributes (could send HTTPS cookies over HTTP if same host serves HTTP); `readStreamAsUtf8()` has no maximum byte limit (OOM risk on unexpected large binary payloads); `WebActivity`, `ReportActivity`, and `AbsenteeTimetableActivity` do not destroy WebViews in `onDestroy()`; `AssignmentActivity` keeps a dead unused `hidden_web_view` reference.
- **Fix:** Track `secure` flag per cookie, enforce a reasonable response size limit (e.g. 5–10 MB) in `readStreamAsUtf8()`, remove `hidden_web_view` from `AssignmentActivity`, and clean up WebViews (`stopLoading(); destroy();`) in `onDestroy()`.

---

## Priority 4 — Release Preparation (`v3.1.0`) & Modernization Backlog

- [x] **Bump Version Metadata (`app/build.gradle.kts`):** Incremented `versionCode` from `4` to `5` and `versionName` from `"3.0.0"` to `"3.1.0"` so `v3.0.0` installs detect the upcoming `v3.1.0` GitHub release cleanly.
- [ ] **Modernization & Jetpack Upgrades (Long-Term):**
  - Migrate `Db.java` (`app.db` v5) to **Android Room** for compile-time SQL verification.
  - Replace `findViewById` across activities and adapters with **ViewBinding**.
  - Move periodic background portal syncs into **WorkManager** workers.

---

## Completed Features

### Feature: Fedena Absentee Timetable (Day Strip & Matrix Views)
- **Implemented in:** Upcoming Release (`v3.1.0` / `v3-dev`)
- **Summary:** Built `AbsenteeTimetableActivity`, `AbsenteeTimetableParser`, and `AbsenteeDayAdapter` to authenticate with Fedena, locate `/student_attendance/student/<id>`, select `All courses` + `Overall` + `OK`, unwrap PrototypeJS stringified JSON `rows`, and render single-row Day Strip cards and Matrix grids (up to 8 hour slots edge-to-edge) with course filtering and tap-to-inspect details.

### Feature: Moodle Course Notes & Offline Material Sync
- **Implemented in:** Upcoming Release (`v3.1.0` / `v3-dev`)
- **Summary:** Added `CourseNotesActivity`, `CourseListAdapter`, `CourseSectionAdapter`, and Moodle Web Service APIs in `MoodleApiClient` (`core_enrol_get_users_courses`, `core_course_get_contents`) with live course search, collapsible sections, offline SQLite JSON caches, MIME/extension resolution, and local `Download` / `Open` / `Delete` management via `FileProvider`.

### Feature: Fedena Marksheet & Grade Viewer
- **Implemented in:** Upcoming Release (`v3.1.0` / `v3-dev`)
- **Summary:** Built `PortalHttpClient`, `FedenaMarksheetClient`, `FedenaHtmlParser`, `MarksheetActivity`, and `MarksheetAdapter` for direct HTTPS CSRF login, examination group picking via themed dialogs, `colspan`/`rowspan` mark table extraction, expandable subject breakdowns, and PDF download/viewing.

### Feature: 75% Attendance Bunker Calculator
- **Implemented in:** Upcoming Release (`v3.1.0` / `v3-dev`)
- **Summary:** Added `ReportAdapter.computeBunkerText` to display live safe-to-cut class margins or consecutive classes needed to reach 75% per subject across Regular and Duty Leave modes.

### Feature: Device Lockscreen Guard, SessionFlush & Intent Hardening
- **Implemented in:** Upcoming Release (`v3.1.0` / `v3-dev`)
- **Summary:** Integrated `DeviceAuth` (`BiometricPrompt` + PIN/pattern/password fallback) in `EditActivity` before revealing/editing/deleting saved credentials, added `SessionFlush` for server logout + cookie/cache cleanup on account switches/deletions, hardened inter-activity `Intent`s to pass only site keys (reading via `Db.getDecrypted`), and added setup redirects for missing credentials.

### Feature: Moodle Assignments Direct API Engine & 30-Day Retention
- **Implemented in:** Upcoming Release (`v3.1.0` / `v3-dev`)
- **Summary:** Replaced WebView assignment scraping with hybrid `MoodleApiClient` RPC (`core_calendar_get_action_events_by_timesort`) + `mod_assign_get_assignments` fallback and parallel 4-thread submission checks, added descending sort in the Completed tab, and tightened completed assignment retention to 30 days.

### Feature: Quick Settings Tile, 1×1 Home Screen Widget & Silent Error Feedback
- **Implemented in:** Version `3.0.0`
- **Summary:** Built `QuickLoginTileService`, `QuickLoginWidgetProvider`, `StatusNotifier` (silent channel + haptics), and `WifiAutoConnectManager` (`NetworkCallback`).

### Feature: Neo-Brutalist Theme & Dual-Layout Architecture
- **Implemented in:** Version `3.0.0`
- **Summary:** Added Neo-Brutalist theme designed by Shyam James (`@shyamjames`) with dynamic layout switching and inline password visibility toggle.

### Feature: Application Identity Migration & Release Notes Cache
- **Implemented in:** Version `3.0.0`
- **Summary:** Migrated package ID to `com.rlogin.rlogin` (`versionCode = 4`, `versionName = "3.0.0"`), added 2-slot `release_cache` promotion lifecycle, and added Markdown changelog formatting in `GitHubUpdater`.

### Feature: Settings Hub, Theming Engine & Updates Center
- **Implemented in:** Version `2.1.0`
- **Summary:** Added Settings Hub, theme/night-mode switcher, GitHub update check dialog, and About modal.

### Feature: Moodle LMS Pending Assignments Tracker
- **Implemented in:** Version `2.0.0`
- **Summary:** Built initial native assignments tracker with 6 urgency states, manual Done/Undo controls, and offline SQLite caching.
