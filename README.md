# R-Login — Campus Connectivity & Academic Portal Manager

R-Login is an Android application designed for **Rajagiri College of Social Sciences** students. It centralizes encrypted credential storage for campus services, automates **Campus Wi-Fi** captive portal logins, parses **Fedena** attendance, absence logs, and exam marksheets into native Material/Neo-Brutalist views, and syncs **Moodle LMS** assignments and course notes via direct APIs.

---

## Download App (APK)

If you are looking to install R-Login on your Android device:

1. Visit the [**Latest GitHub Release**](https://github.com/albinmmathew/R-Login/releases/latest).
2. Under the **Assets** section, download the latest release `.apk`.
3. Open the downloaded APK on your device to install.
   *(If prompted, enable "Install unknown apps" for your browser or file manager).*

> **Google Play Protect Notice:**  
> Because R-Login is distributed directly via GitHub Releases rather than the Google Play Store, Play Protect may display an "Unrecognized app" prompt upon first installation. See [PLAY_PROTECT_GUIDE.md](PLAY_PROTECT_GUIDE.md) for signing and whitelisting instructions. All student credentials stay encrypted locally on your device.

---

## Features

### 1. Campus Wi-Fi Quick Connect & Captive Portal Engine
- **Quick Settings Tile (Notification Shade):** Connect to campus Wi-Fi with 1 tap directly from the pulldown quick-settings tray (`QuickLoginTileService`).
- **Home Screen 1×1 Widget:** A compact desktop launcher widget (`QuickLoginWidgetProvider`) for instant one-tap Campus Wi-Fi login.
- **Silent Notifications & Haptic Feedback:** Status alerts via `StatusNotifier` on a dedicated silent channel (`rlogin_status_channel`, fixed ID `1001`) paired with tactile vibration feedback (1 crisp tick on success, double-buzz on failure).
- **Wi-Fi Handshake Auto-Connect:** Optional background auto-login toggle (`WifiAutoConnectManager`) using `ConnectivityManager.NetworkCallback` with 8-second debounce.
- **Direct Network Interface Binding:** Captive portal POST requests (`http://172.16.0.20:8090/login.xml`) bind directly to the active Wi-Fi/Ethernet `Network` object so authentication succeeds even while cellular data is active, then call `reportNetworkConnectivity(..., true)`.

### 2. Fedena Consolidated Attendance & 75% Bunker Calculator
- **Native Card View (`ReportActivity`, `ReportAdapter`):** Scrapes the Fedena consolidated attendance table in a background `WebView` into native cards.
- **Total Classes Held Calculation:** Computes classes conducted per subject via:
  $$\text{Total Classes Held} = \text{Round}\left(\frac{\text{Hours Attended}}{\text{Percentage}} \times 100\right)$$
- **Sticky OD Toggle:** Pinned `[ Without OD | With Duty Leave (OD) ]` toggle to switch between regular and duty-leave attendance percentages immediately.
- **75% Attendance Bunker (`ReportAdapter.computeBunkerText`):** Displays per-subject status pills showing how many classes you can safely skip (*"Safe to cut X classes"*) or how many consecutive classes you must attend (*"Attend next X classes for 75%"*).

### 3. Fedena Absence Log (Day Strip & Matrix)
- **Automated Report Fetch (`AbsenteeTimetableActivity`, `AbsenteeTimetableParser`):** Authenticates with Fedena, locates `/student_attendance/student/<id>` (with discovery fallbacks across dashboard and attendance reports), selects `All courses` + `Overall` + `OK`, and extracts summary metrics (Total Working Hours, Present Hours, Overall Percentage, Last Updated) alongside every absent/OD hour entry (handling PrototypeJS's stringified array JSON serialization).
- **Day Strip View (`AbsenteeDayAdapter`):** Chronological day cards (newest date first) with single-row edge-to-edge hour blocks (`H1..H8` auto-fit on screen; scrollable when `> 8` slots) color-coded for Absent vs. Duty Leave/OD vs. Present.
- **Matrix View:** Compact timetable grid plotting Date rows against chronologically ordered college hour columns (including 12-hour afternoon time normalization) with single-screen column fitting for up to 8 hours.
- **Course Filter & Details:** Filter absences by individual course via a themed picker modal and tap any missed slot to inspect full date, timing, status, and recorded reason.

### 4. Fedena Marksheet & Grade Viewer
- **Direct HTTP + CSRF Drilldown (`FedenaMarksheetClient`, `PortalHttpClient`):** Authenticates directly over HTTPS (`HttpURLConnection` with an in-memory per-host cookie jar) without rendering a hidden WebView.
- **Dynamic Colspan/Rowspan Parser (`FedenaHtmlParser`):** Extracts examination group links, student profile metadata (`Name`, `Register Number`, `Programme`), and multi-row nested-header subject tables (Internal, External, Total Max/Awarded).
- **Themed Exam Picker & Expandable Cards (`MarksheetActivity`, `MarksheetAdapter`):** Switch between available exam statements and tap subjects to expand internal/external/total score breakdowns.
- **Authenticated PDF Download:** Downloads linked Fedena PDF mark statements locally and opens them via `FileProvider`.

### 5. Moodle LMS Assignments Tracker & Course Notes
- **Hybrid Direct API + AJAX Sync (`MoodleApiClient`, `AssignmentActivity`):** Replaces fragile WebView scraping with direct Moodle authentication (`sesskey` + `core_calendar_get_action_events_by_timesort` RPC and `moodle_mobile_app` Web Service tokens), enriched by `mod_assign_get_assignments` and parallel 4-thread `mod_assign_get_submission_status` checks.
- **6-Tier Urgency Lifecycle & Filters:** Classifies items into **Overdue**, **Urgent** ($\le 24\text{h}$), **Due Soon** ($\le 7\text{ days}$), **Upcoming**, **No Set Deadline**, and **Completed** with descending completion/due-date sorting in the Completed tab, 30-day automatic cleanup of old completed tasks, manual "Mark Done" with Snackbar Undo, and offline SQLite caching.
- **Course Notes & Offline Materials (`CourseNotesActivity`, `CourseListAdapter`, `CourseSectionAdapter`):** Fetches enrolled courses via `core_enrol_get_users_courses`, supports live search filtering, loads course topic sections via `core_course_get_contents` (`resource`, `folder`, `url`, `page`), caches course/section JSON offline, infers MIME types/extensions, and manages local file downloads (`Download` / `Open` / `Delete`) via `FileProvider`.

### 6. Credential Security, Device Lock & Session Flushing
- **Hardware-Backed Encryption (`Crypt`, `Db`):** Passwords are encrypted using AES-GCM (`AES/GCM/NoPadding`) backed by Android KeyStore before persisting to local SQLite (`app.db`).
- **Device Lockscreen Gate (`DeviceAuth`, `EditActivity`):** Managing existing credentials prompts Android `BiometricPrompt` (biometrics or device PIN/pattern/password) before revealing or editing saved passwords, and includes a password visibility toggle and account deletion dialog.
- **Intent Credential Hardening:** Dashboard launchers pass only the service key (`"FEDENA"`, `"LMS"`) via `Intent` extras; destination activities call `Db.getDecrypted(site)` directly in process memory. Unconfigured services redirect cleanly to credential setup.
- **Session & Cache Isolation (`SessionFlush`):** Changing a username or deleting credentials sends best-effort portal logouts (`172.16.0.20:8090/logout.xml`, Fedena `/user/logout`, Moodle `/login/logout.php`), clears `PortalHttpClient` cookies and WebView cookies/storage, and purges stale Moodle caches.

### 7. Settings Hub, Dynamic Themes, Switchable Icons & Self-Updater
- **Dual Theme Engine (`ThemeManager`, `SettingsActivity`):** Switch dynamically between **Classic Navy** and **Neo-Brutalist** (Paros-inspired bold ink borders, hard shadows, and pastel surface tokens) across all activities, cards, and modals (`AppDialog`).
- **Switchable App Launcher Icons (`AppIconManager`, `AppIconPickerHelper`):** Choose independently via a horizontal preview carousel in Settings from **Classic Light** (default), **Classic Dark**, **Neo Light**, and **Neo Dark** Portal Gate `R.` adaptive icons without altering the in-app theme.
- **Night Mode Switcher:** System Default, Light Mode, and Dark Mode.
- **In-App Updates (`GitHubUpdater`):** Checks `albinmmathew/R-Login` GitHub Releases, caches `CURRENT` / `PENDING` release notes in a 2-slot SQLite `release_cache` table, renders Markdown changelogs, and downloads/launches APK updates via `DownloadManager` + `FileProvider`.

---

## Project Architecture

```text
com.rlogin.rlogin/
├── MainActivity.java              # Dashboard with credential status cards, quick triggers & auto-Wi-Fi toggle
├── SettingsActivity.java          # Theme switcher, App Icon picker, Night Mode, What's New & GitHub updater
├── ThemeManager.java              # Centralized theme (Classic / Neo-Brutalist) and night mode controller
├── AppIconManager.java            # PackageManager launcher alias switcher (4 Classic & Neo variants)
├── AppIconPickerHelper.java       # Settings horizontal App Icon preview carousel binder
├── AppDialog.java                 # Unified themed modal dialog helper for Markdown info/details
├── EditActivity.java              # Credential vault locked via DeviceAuth with eye toggle & delete confirmation
├── DeviceAuth.java                # BiometricPrompt / device credential authentication wrapper
├── SessionFlush.java              # Coordinated server logout, WebView/HTTP cookie wipe & cache cleanup
├── WebActivity.java               # Integrated WebView portal browser with auto-login & external browser launcher
├── Net.java                       # Wi-Fi interface-bound Campus Wi-Fi captive portal HTTP POST client
├── WifiAutoConnectManager.java    # ConnectivityManager.NetworkCallback Wi-Fi auto-login manager
├── QuickLoginTileService.java     # Android Quick Settings Tile for 1-tap shade Wi-Fi login
├── QuickLoginWidgetProvider.java  # 1x1 Home screen launcher widget for 1-tap Campus Wi-Fi connect
├── StatusNotifier.java            # Silent notification channel (ID 1001) & haptic vibration feedback
├── PortalHttpClient.java          # Shared HttpURLConnection client with per-host CookieJar & redirect handler
├── FedenaHtmlParser.java          # HTML link, metadata & multi-row colspan/rowspan table parser
├── FedenaMarksheetClient.java     # Fedena authenticated exam group & marksheet HTTP client
├── MarksheetActivity.java         # Marksheet viewer with themed exam picker & PDF report downloader
├── MarksheetAdapter.java          # Expandable subject grade breakdown RecyclerView adapter
├── ReportActivity.java            # Fedena consolidated attendance WebView scraper
├── ReportAdapter.java             # Subject attendance cards & 75% Bunker safe-cut/needed calculator
├── SubjectItem.java               # Data model for consolidated subject attendance metrics
├── AbsenteeTimetableActivity.java # Fedena absentee scraper, Day Strip & Matrix views & course filter
├── AbsenteeTimetableParser.java   # Normalizes times, chronological hour slots (H1..Hn) & date groups
├── AbsenteeDayAdapter.java        # Single-row responsive Day Strip slot card adapter
├── MoodleApiClient.java           # Moodle REST & AJAX RPC client for courses, notes & assignments
├── AssignmentActivity.java        # Moodle assignment tracker with Pending/Overdue/Completed filters & cache
├── AssignmentAdapter.java         # Assignment card adapter with urgency countdown badges
├── AssignmentItem.java            # Assignment model with 6 urgency states & countdown formatter
├── CourseNotesActivity.java       # Moodle course browser, search filter & offline resource downloader
├── CourseListAdapter.java         # Enrolled courses list RecyclerView adapter
├── CourseSectionAdapter.java      # Collapsible topic sections & resource open/download/delete adapter
├── GitHubUpdater.java             # GitHub Releases update checker, Markdown formatter & APK downloader
├── AppExecutors.java              # Shared application-wide bounded background executor pool
├── Db.java                        # Singleton SQLiteOpenHelper (app.db v5) for credentials, caches & release notes
└── Crypt.java                     # Android KeyStore AES/GCM/NoPadding fail-closed encryption & decryption helper
```

---

## Tech Stack & Dependencies

- **Language:** Java (`JavaVersion.VERSION_11`)
- **Build & SDK (`app/build.gradle.kts`):** `compileSdk = 37`, `targetSdk = 37`, `minSdk = 24`, `versionCode = 5`, `versionName = "3.1.0"`
- **UI & Jetpack:** AndroidX AppCompat (`1.8.0`), Material Components (`1.14.0`), Activity KTX (`1.13.0`), ConstraintLayout (`2.2.2`), SwipeRefreshLayout (`1.1.0`), Biometric (`1.1.0`)
- **Persistence:** SQLite (`SQLiteOpenHelper`, DB v5) + Android KeyStore (`AES/GCM/NoPadding`) + `SharedPreferences`
- **Networking & Integration:** `HttpURLConnection`, `ConnectivityManager` interface binding, `WebView` + `@JavascriptInterface`, `DownloadManager`, `FileProvider`, `TileService`, `AppWidgetProvider`
- **Testing:** JUnit 4 (`FedenaHtmlParserTest`), Espresso (`ExampleInstrumentedTest`)

---

## How to Build & Run (For Developers)

### Prerequisites
- Android Studio (with Android SDK API 37 & JBR / JDK 17+)
- Android SDK `minSdk` 24+ device or emulator

### Steps
1. Clone this repository:
   ```bash
   git clone https://github.com/albinmmathew/R-Login.git
   ```
2. Open the project in **Android Studio**, or build from PowerShell using Android Studio's JBR (recommended on Windows if your system `JAVA_HOME` lacks `jlink.exe`):
   ```powershell
   $env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
   .\gradlew.bat assembleDebug testDebugUnitTest
   ```
3. To install directly onto a running emulator or USB-debugged device:
   ```powershell
   $env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
   .\gradlew.bat installDebug
   ```

---

## Disclaimer & Copyright

Copyright (c) 2026 Albin M Mathew. All rights reserved.

This application is created for educational and academic purposes. All campus service names and portals (Campus Wi-Fi, Fedena, LMS Moodle) belong to their respective owners. All credentials are stored locally on the user's personal device and communicated only directly with the campus portals and GitHub Releases (for update checks).
